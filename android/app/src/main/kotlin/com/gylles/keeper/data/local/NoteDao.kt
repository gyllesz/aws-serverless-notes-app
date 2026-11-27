package com.gylles.keeper.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    /** Newest first. Notes waiting to be deleted on the server are already hidden. */
    @Query("SELECT * FROM notes WHERE syncState != 'PENDING_DELETE' ORDER BY createdAt DESC, id DESC")
    fun observeVisible(): Flow<List<NoteEntity>>

    @Insert
    suspend fun insert(note: NoteEntity): Long

    @Update
    suspend fun update(note: NoteEntity)

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun getById(id: Long): NoteEntity?

    @Query("SELECT * FROM notes WHERE syncState = :state ORDER BY id")
    suspend fun getByState(state: SyncState): List<NoteEntity>

    @Query("SELECT * FROM notes ORDER BY id")
    suspend fun getAll(): List<NoteEntity>

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: Long)
}
