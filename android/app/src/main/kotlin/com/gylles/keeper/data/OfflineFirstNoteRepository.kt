package com.gylles.keeper.data

import com.gylles.keeper.data.local.NoteDao
import com.gylles.keeper.data.local.NoteEntity
import com.gylles.keeper.data.local.SyncState
import com.gylles.keeper.data.remote.CreateNoteRequest
import com.gylles.keeper.data.remote.KeeperApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject

/**
 * Room is the source of truth. Every write goes to the database first and marks the row as
 * pending; [sync] later pushes pending rows and pulls the server list.
 */
class OfflineFirstNoteRepository @Inject constructor(
    private val dao: NoteDao,
    private val api: KeeperApi,
    private val scheduler: SyncScheduler,
    private val clock: () -> Long = System::currentTimeMillis,
) : NoteRepository {

    override val notes: Flow<List<Note>> = dao.observeVisible().map { rows ->
        rows.map { Note(it.id, it.title, it.content, isSynced = it.syncState == SyncState.SYNCED) }
    }

    override suspend fun add(title: String, content: String) {
        dao.insert(
            NoteEntity(
                remoteId = null,
                title = title,
                content = content,
                syncState = SyncState.PENDING_CREATE,
                createdAt = clock(),
            ),
        )
        scheduler.requestSync()
    }

    override suspend fun update(id: Long, title: String, content: String) {
        val row = dao.getById(id) ?: return
        dao.update(row.copy(title = title, content = content))
    }

    override suspend fun delete(id: Long) {
        val row = dao.getById(id) ?: return
        if (row.remoteId == null) {
            // Never reached the server, so there is nothing to delete there.
            dao.deleteById(id)
        } else {
            dao.update(row.copy(syncState = SyncState.PENDING_DELETE))
            scheduler.requestSync()
        }
    }

    // One sync at a time: the launch sync, the periodic worker and the refresh button can overlap.
    private val syncLock = Mutex()

    override suspend fun sync(): SyncResult = syncLock.withLock {
        try {
            pushDeletes()
            pushCreates()
            pull()
            SyncResult.Success
        } catch (_: IOException) {
            SyncResult.Retry
        } catch (_: HttpException) {
            SyncResult.Retry
        }
    }

    private suspend fun pushDeletes() {
        for (row in dao.getByState(SyncState.PENDING_DELETE)) {
            try {
                api.deleteNote(requireNotNull(row.remoteId))
            } catch (e: HttpException) {
                // Already gone on the server counts as deleted.
                if (e.code() != 404) throw e
            }
            dao.deleteById(row.id)
        }
    }

    private suspend fun pushCreates() {
        for (row in dao.getByState(SyncState.PENDING_CREATE)) {
            val created = api.createNote(CreateNoteRequest(row.title, row.content)).note
            // Re-read: the user may have edited or deleted the note while the request was in flight.
            val current = dao.getById(row.id)
            if (current == null) {
                api.deleteNote(created.noteId)
            } else {
                dao.update(current.copy(remoteId = created.noteId, syncState = SyncState.SYNCED))
            }
        }
    }

    private suspend fun pull() {
        val remote = api.listNotes()
        val remoteIds = remote.map { it.noteId }.toSet()
        val local = dao.getAll()
        val known = local.mapNotNull { it.remoteId }.toSet()

        // Server notes never change, so existing local rows (and local edits) are left alone.
        for (dto in remote) {
            if (dto.noteId !in known) {
                dao.insert(
                    NoteEntity(
                        remoteId = dto.noteId,
                        title = dto.title,
                        content = dto.content,
                        syncState = SyncState.SYNCED,
                        createdAt = clock(),
                    ),
                )
            }
        }
        // Deleted elsewhere (for example in the web app).
        for (row in local) {
            if (row.syncState == SyncState.SYNCED && row.remoteId !in remoteIds) {
                dao.deleteById(row.id)
            }
        }
    }
}
