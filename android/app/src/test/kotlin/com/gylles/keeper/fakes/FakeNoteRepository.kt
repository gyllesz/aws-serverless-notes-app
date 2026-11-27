package com.gylles.keeper.fakes

import com.gylles.keeper.data.Note
import com.gylles.keeper.data.NoteRepository
import com.gylles.keeper.data.SyncResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeNoteRepository : NoteRepository {
    val state = MutableStateFlow<List<Note>>(emptyList())
    override val notes: Flow<List<Note>> = state

    var syncResult = SyncResult.Success
    var syncFailure: Throwable? = null
    var syncGate: CompletableDeferred<Unit>? = null
    var syncCalls = 0
    val added = mutableListOf<Pair<String, String>>()
    val updated = mutableListOf<Triple<Long, String, String>>()
    val deleted = mutableListOf<Long>()

    override suspend fun add(title: String, content: String) {
        added += title to content
    }

    override suspend fun update(id: Long, title: String, content: String) {
        updated += Triple(id, title, content)
    }

    override suspend fun delete(id: Long) {
        deleted += id
    }

    override suspend fun sync(): SyncResult {
        syncCalls++
        syncGate?.await()
        syncFailure?.let { throw it }
        return syncResult
    }
}
