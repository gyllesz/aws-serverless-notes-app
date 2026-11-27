package com.gylles.keeper.fakes

import com.gylles.keeper.data.remote.CreateNoteRequest
import com.gylles.keeper.data.remote.CreateNoteResponse
import com.gylles.keeper.data.remote.KeeperApi
import com.gylles.keeper.data.remote.NoteDto
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

fun httpError(code: Int) = HttpException(Response.error<Any>(code, "".toResponseBody(null)))

/** Fake backend. Never touches the network, so tests cannot create or delete live notes. */
class FakeKeeperApi : KeeperApi {
    val server = mutableListOf<NoteDto>()
    var offline = false
    val createCalls = mutableListOf<CreateNoteRequest>()
    val deleteCalls = mutableListOf<String>()
    private val createdIds = mutableSetOf<String>()
    private var counter = 0

    var listFailure: Throwable? = null
    var createFailure: (CreateNoteRequest) -> Throwable? = { null }
    var deleteFailure: (String) -> Throwable? = { null }

    /** Server stores the note but the answer never arrives (the request times out). */
    var loseNextCreateResponse = false

    /** Runs after the server stored the note and before the answer reaches the app. */
    var duringCreate: (suspend () -> Unit)? = null

    /** Eventually consistent reads: notes created through this fake are missing from the list. */
    var hideCreatedFromList = false

    private fun checkOnline() {
        if (offline) throw IOException("offline")
    }

    override suspend fun listNotes(): List<NoteDto> {
        checkOnline()
        listFailure?.let { throw it }
        return server.filterNot { hideCreatedFromList && it.noteId in createdIds }
    }

    override suspend fun createNote(request: CreateNoteRequest): CreateNoteResponse {
        checkOnline()
        createFailure(request)?.let { throw it }
        createCalls += request
        val note = NoteDto("server-${++counter}", request.title, request.content)
        server += note
        createdIds += note.noteId
        if (loseNextCreateResponse) {
            loseNextCreateResponse = false
            throw IOException("timeout")
        }
        duringCreate?.invoke()
        return CreateNoteResponse(note)
    }

    override suspend fun deleteNote(noteId: String) {
        checkOnline()
        deleteFailure(noteId)?.let { throw it }
        deleteCalls += noteId
        server.removeAll { it.noteId == noteId }
    }
}
