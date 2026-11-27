package com.gylles.keeper.data

/** How a note relates to the server. The UI shows one short label per status. */
enum class NoteStatus {
    /** Same as the server. */
    Synced,

    /** Created on this phone, not pushed yet. */
    Pending,

    /** Synced note whose text was changed on this phone. The API has no update route, so it stays here. */
    LocalEdit,

    /** The server refused this note (a 4xx answer). It is not retried. */
    Rejected,
}

/** What the UI sees. */
data class Note(
    val id: Long,
    val title: String,
    val content: String,
    val status: NoteStatus,
)

enum class SyncResult {
    Success,

    /** Offline or a temporary server problem: try again later. */
    Retry,

    /** The server answered with something we cannot use (bad JSON, 4xx on the list): retrying will not help. */
    Failed,
}
