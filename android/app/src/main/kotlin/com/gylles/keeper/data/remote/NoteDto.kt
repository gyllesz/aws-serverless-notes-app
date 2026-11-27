package com.gylles.keeper.data.remote

import kotlinx.serialization.Serializable

/** A note as the Lambda returns it. Title may be missing on notes created without one. */
@Serializable
data class NoteDto(
    val noteId: String,
    val title: String = "",
    val content: String = "",
)

@Serializable
data class CreateNoteRequest(val title: String, val content: String)

/** POST /notes answers with the stored note wrapped in a `note` field. */
@Serializable
data class CreateNoteResponse(val note: NoteDto)
