package com.gylles.keeper.data

import com.gylles.keeper.data.local.NoteDao
import com.gylles.keeper.data.local.NoteEntity
import com.gylles.keeper.data.local.SyncState
import com.gylles.keeper.data.local.TransactionRunner
import com.gylles.keeper.data.remote.CreateNoteRequest
import com.gylles.keeper.data.remote.KeeperApi
import com.gylles.keeper.data.remote.NoteDto
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room is the source of truth. Every write goes to the database first and marks the row as
 * pending; [sync] later pushes pending rows and pulls the server list.
 *
 * Known limits (also in LEARNING.md): the API has no idempotency key, so a lost create response is
 * repaired by matching title and content against the next server list, not by an id.
 */
@Singleton
class OfflineFirstNoteRepository @Inject constructor(
    private val dao: NoteDao,
    private val api: KeeperApi,
    private val scheduler: SyncScheduler,
    private val transactions: TransactionRunner,
    private val clock: Clock,
) : NoteRepository {

    override val notes: Flow<List<Note>> = dao.observeVisible().map { rows ->
        rows.map { Note(it.id, it.title, it.content, it.status()) }
    }

    private fun NoteEntity.status() = when {
        syncState == SyncState.REJECTED -> NoteStatus.Rejected
        syncState == SyncState.PENDING_CREATE -> NoteStatus.Pending
        locallyEdited -> NoteStatus.LocalEdit
        else -> NoteStatus.Synced
    }

    override suspend fun add(title: String, content: String) {
        dao.insert(
            NoteEntity(
                remoteId = null,
                title = title,
                content = content,
                syncState = SyncState.PENDING_CREATE,
                createdAt = clock.now(),
            ),
        )
        scheduler.requestSync()
    }

    override suspend fun update(id: Long, title: String, content: String) {
        val wasPending = dao.getById(id)?.syncState == SyncState.PENDING_CREATE
        dao.updateContent(id, title, content)
        if (wasPending) scheduler.requestSync()
    }

    override suspend fun delete(id: Long) {
        // A row the server never saw can simply go. Otherwise hide it and let sync tell the server.
        if (dao.deleteLocalOnly(id) == 0 && dao.markPendingDelete(id) > 0) {
            scheduler.requestSync()
        }
    }

    // One sync at a time: the launch sync, the periodic worker and the refresh button can overlap.
    private val syncLock = Mutex()

    override suspend fun sync(): SyncResult = syncLock.withLock {
        try {
            pushDeletes()
            val remote = api.listNotes()
            adoptServerCopiesOfPendingNotes(remote)
            val pushedNow = pushCreates()
            reconcile(remote, pushedNow)
            SyncResult.Success
        } catch (_: IOException) {
            SyncResult.Retry
        } catch (e: HttpException) {
            if (e.isTransient()) SyncResult.Retry else SyncResult.Failed
        } catch (_: SerializationException) {
            SyncResult.Failed
        }
    }

    /** Server errors, throttling and timeouts are worth retrying. Other 4xx answers will not change. */
    private fun HttpException.isTransient() = code() >= 500 || code() == 429 || code() == 408

    private suspend fun pushDeletes() {
        for (row in dao.getByState(SyncState.PENDING_DELETE)) {
            try {
                api.deleteNote(requireNotNull(row.remoteId))
                dao.deleteById(row.id)
            } catch (e: HttpException) {
                when {
                    e.code() == 404 -> dao.deleteById(row.id) // already gone counts as deleted
                    e.isTransient() -> throw e
                    else -> dao.setState(row.id, SyncState.SYNCED) // refused: show the note again
                }
            }
        }
    }

    /**
     * A create whose answer was lost leaves a pending row and a note on the server. Before posting
     * again, adopt a server note with the same text that no local row owns yet.
     */
    private suspend fun adoptServerCopiesOfPendingNotes(remote: List<NoteDto>) {
        val claimed = dao.getAll().mapNotNull { it.remoteId }.toMutableSet()
        for (row in dao.getByState(SyncState.PENDING_CREATE)) {
            val match = remote.firstOrNull {
                it.noteId !in claimed && it.title == row.title && it.content == row.content
            } ?: continue
            if (dao.markSynced(row.id, match.noteId, row.title, row.content) > 0) claimed += match.noteId
        }
    }

    /** Returns the local ids pushed in this sync. */
    private suspend fun pushCreates(): Set<Long> {
        val pushed = mutableSetOf<Long>()
        for (row in dao.getByState(SyncState.PENDING_CREATE)) {
            val created = try {
                api.createNote(CreateNoteRequest(row.title, row.content)).note
            } catch (e: HttpException) {
                if (e.isTransient()) throw e
                dao.setState(row.id, SyncState.REJECTED)
                continue
            }
            // The server has the note now, so finish the local bookkeeping even if the worker is cancelled.
            withContext(NonCancellable) {
                if (dao.markSynced(row.id, created.noteId, row.title, row.content) > 0) {
                    pushed += row.id
                } else if (dao.getById(row.id) == null) {
                    // Deleted on the phone while the request was in flight: remove the server copy too.
                    try {
                        api.deleteNote(created.noteId)
                    } catch (_: IOException) {
                        // Left as a known limit: the note may come back on the next pull.
                    } catch (_: HttpException) {
                    }
                }
            }
        }
        return pushed
    }

    private suspend fun reconcile(remote: List<NoteDto>, pushedNow: Set<Long>) {
        val remoteIds = remote.map { it.noteId }.toSet()
        transactions.run {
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
                            createdAt = clock.now(),
                        ),
                    )
                }
            }
            // Deleted elsewhere (for example in the web app). A note pushed a moment ago may not be in a
            // lagging server list yet, so it is skipped this time.
            for (row in local) {
                if (row.syncState == SyncState.SYNCED && row.remoteId !in remoteIds && row.id !in pushedNow) {
                    dao.deleteById(row.id)
                }
            }
        }
    }
}
