package com.gylles.keeper.fakes

import com.gylles.keeper.data.local.NoteDao
import com.gylles.keeper.data.local.NoteEntity
import com.gylles.keeper.data.local.SyncState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.yield

/** In-memory stand-in for the Room DAO, so repository tests run without a database. */
class FakeNoteDao : NoteDao {
    private val rows = MutableStateFlow<List<NoteEntity>>(emptyList())
    private var nextId = 1L

    val all: List<NoteEntity> get() = rows.value

    override fun observeVisible(): Flow<List<NoteEntity>> = rows.map { list ->
        list.filter { it.syncState != SyncState.PENDING_DELETE }
            .sortedWith(compareByDescending<NoteEntity> { it.createdAt }.thenByDescending { it.id })
    }

    override suspend fun insert(note: NoteEntity): Long {
        val id = nextId++
        rows.value = rows.value + note.copy(id = id)
        return id
    }

    override suspend fun update(note: NoteEntity) {
        rows.value = rows.value.map { if (it.id == note.id) note else it }
    }

    override suspend fun getById(id: Long): NoteEntity? = rows.value.firstOrNull { it.id == id }

    override suspend fun getByState(state: SyncState): List<NoteEntity> =
        rows.value.filter { it.syncState == state }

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
