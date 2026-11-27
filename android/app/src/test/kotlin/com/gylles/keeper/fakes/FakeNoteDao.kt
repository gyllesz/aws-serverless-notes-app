package com.gylles.keeper.fakes

import com.gylles.keeper.data.local.NoteDao
import com.gylles.keeper.data.local.NoteEntity
import com.gylles.keeper.data.local.SyncState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.yield

/**
 * In-memory stand-in for the Room DAO. It mirrors the SQL rules the repository relies on:
 * a unique remoteId (insert is ignored on a clash) and conditional updates that report how many rows changed.
 */
class FakeNoteDao : NoteDao {
    private val rows = MutableStateFlow<List<NoteEntity>>(emptyList())
    private var nextId = 1L

    val all: List<NoteEntity> get() = rows.value

    override fun observeVisible(): Flow<List<NoteEntity>> = rows.map { list ->
        list.filter { it.syncState != SyncState.PENDING_DELETE }
            .sortedWith(compareByDescending<NoteEntity> { it.createdAt }.thenByDescending { it.id })
    }

    override suspend fun insert(note: NoteEntity): Long {
        if (note.remoteId != null && rows.value.any { it.remoteId == note.remoteId }) return -1
        val id = nextId++
        rows.value = rows.value + note.copy(id = id)
        return id
    }

    private fun change(id: Long, only: (NoteEntity) -> Boolean, transform: (NoteEntity) -> NoteEntity): Int {
        val row = rows.value.firstOrNull { it.id == id } ?: return 0
        if (!only(row)) return 0
        rows.value = rows.value.map { if (it.id == id) transform(it) else it }
        return 1
    }

    override suspend fun updateContent(id: Long, title: String, content: String): Int =
        change(id, { it.syncState != SyncState.PENDING_DELETE }) {
            it.copy(
                title = title,
                content = content,
                locallyEdited = it.locallyEdited || it.syncState == SyncState.SYNCED,
            )
        }

    override suspend fun markSynced(id: Long, remoteId: String, sentTitle: String, sentContent: String): Int =
        change(id, { it.syncState == SyncState.PENDING_CREATE }) {
            it.copy(
                remoteId = remoteId,
                syncState = SyncState.SYNCED,
                locallyEdited = it.title != sentTitle || it.content != sentContent,
            )
        }

    override suspend fun markPendingDelete(id: Long): Int =
        change(id, { it.syncState == SyncState.SYNCED }) { it.copy(syncState = SyncState.PENDING_DELETE) }

    override suspend fun deleteLocalOnly(id: Long): Int {
        val row = rows.value.firstOrNull { it.id == id } ?: return 0
        if (row.syncState != SyncState.PENDING_CREATE && row.syncState != SyncState.REJECTED) return 0
        rows.value = rows.value.filterNot { it.id == id }
        return 1
    }

    override suspend fun setState(id: Long, state: SyncState): Int = change(id, { true }) { it.copy(syncState = state) }

    override suspend fun getById(id: Long): NoteEntity? = rows.value.firstOrNull { it.id == id }

    override suspend fun getByState(state: SyncState): List<NoteEntity> =
        rows.value.filter { it.syncState == state }.sortedBy { it.id }

    override suspend fun getAll(): List<NoteEntity> {
        val snapshot = rows.value
        // Room suspends here for real; yielding lets tests interleave two callers.
        yield()
        return snapshot
    }

    override suspend fun deleteById(id: Long) {
        rows.value = rows.value.filterNot { it.id == id }
    }
}
