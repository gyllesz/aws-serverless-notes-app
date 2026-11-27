package com.gylles.keeper.data

/** What the UI sees. [isSynced] is false while the note only exists on this phone. */
data class Note(
    val id: Long,
    val title: String,
    val content: String,
    val isSynced: Boolean,
)

enum class SyncResult { Success, Retry }
