package com.gylles.keeper.data.remote

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * The existing Keeper backend (API Gateway + Lambda + DynamoDB). Contract taken from the web app:
 * list, create and delete only. There is no update route.
 * Non-2xx answers throw retrofit2.HttpException; connection problems throw IOException.
 */
interface KeeperApi {
    @GET("notes")
    suspend fun listNotes(): List<NoteDto>

    @POST("notes")
    suspend fun createNote(@Body request: CreateNoteRequest): CreateNoteResponse

    @DELETE("notes/{noteId}")
    suspend fun deleteNote(@Path("noteId") noteId: String)
}
