package com.gylles.keeper.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class SyncState { SYNCED, PENDING_CREATE, PENDING_DELETE, REJECTED }

/**
 * One row per note. [id] is a local key that never changes; [remoteId] is the DynamoDB noteId
 * and stays null until the note has been pushed. [locallyEdited] marks a synced note whose text
 * was changed on this phone (the API cannot take updates).
 */
// Unique remoteId (NULLs allowed) means the database itself refuses a duplicate server note.
@Entity(tableName = "notes", indices = [Index(value = ["remoteId"], unique = true)])
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val remoteId: String?,
    val title: String,
    val content: String,
    val syncState: SyncState,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val locallyEdited: Boolean = false,
)
