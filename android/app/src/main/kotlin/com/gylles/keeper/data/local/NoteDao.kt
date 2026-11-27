package com.gylles.keeper.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * The write queries are conditional single statements on purpose. A read-copy-write in Kotlin could
 * overwrite a change made in between (for example flip a synced row back to pending). Each query
 * returns how many rows it changed so the caller can tell when the row was no longer in the expected state.
 */
@Dao
interface NoteDao {
    /** Newest first. Notes waiting to be deleted on the server are already hidden. */
    @Query("SELECT * FROM notes WHERE syncState != 'PENDING_DELETE' ORDER BY createdAt DESC, id DESC")
    fun observeVisible(): Flow<List<NoteEntity>>

    /** Returns -1 and does nothing when a row with the same remoteId exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(note: NoteEntity): Long

    @Query(
        "UPDATE notes SET title = :title, content = :content, " +
            "locallyEdited = CASE WHEN syncState = 'SYNCED' THEN 1 ELSE locallyEdited END " +
            "WHERE id = :id AND syncState != 'PENDING_DELETE'",
    )
    suspend fun updateContent(id: Long, title: String, content: String): Int

    /** Only a pending create can become synced. The edit flag is set if the text changed after the push began. */
    @Query(
        "UPDATE notes SET remoteId = :remoteId, syncState = 'SYNCED', " +
            "locallyEdited = CASE WHEN title = :sentTitle AND content = :sentContent THEN 0 ELSE 1 END " +
            "WHERE id = :id AND syncState = 'PENDING_CREATE'",
    )
    suspend fun markSynced(id: Long, remoteId: String, sentTitle: String, sentContent: String): Int

    @Query("UPDATE notes SET syncState = 'PENDING_DELETE' WHERE id = :id AND syncState = 'SYNCED'")
    suspend fun markPendingDelete(id: Long): Int

    /** Removes a row the server has never seen. */
    @Query("DELETE FROM notes WHERE id = :id AND syncState IN ('PENDING_CREATE', 'REJECTED')")
    suspend fun deleteLocalOnly(id: Long): Int

    @Query("UPDATE notes SET syncState = :state WHERE id = :id")
    suspend fun setState(id: Long, state: SyncState): Int

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun getById(id: Long): NoteEntity?

    @Query("SELECT * FROM notes WHERE syncState = :state ORDER BY id")
    suspend fun getByState(state: SyncState): List<NoteEntity>

    @Query("SELECT * FROM notes ORDER BY id")
    suspend fun getAll(): List<NoteEntity>

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: Long)
}
