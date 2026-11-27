package com.gylles.keeper.fakes

import com.gylles.keeper.data.remote.CreateNoteRequest
import com.gylles.keeper.data.remote.CreateNoteResponse
import com.gylles.keeper.data.remote.KeeperApi
import com.gylles.keeper.data.remote.NoteDto
import java.io.IOException

/** Fake backend. Never touches the network, so tests cannot create or delete live notes. */
class FakeKeeperApi : KeeperApi {
    val server = mutableListOf<NoteDto>()
    var offline = false
    val createCalls = mutableListOf<CreateNoteRequest>()
    val deleteCalls = mutableListOf<String>()
    private var counter = 0

    private fun checkOnline() {
        if (offline) throw IOException("offline")
    }

    override suspend fun listNotes(): List<NoteDto> {
        checkOnline()
        return server.toList()
    }

    override suspend fun createNote(request: CreateNoteRequest): CreateNoteResponse {
        checkOnline()
        createCalls += request
        val note = NoteDto("server-${++counter}", request.title, request.content)
        server += note
        return CreateNoteResponse(note)
    }

    override suspend fun deleteNote(noteId: String) {
        checkOnline()
        deleteCalls += noteId
        server.removeAll { it.noteId == noteId }
    }
}
