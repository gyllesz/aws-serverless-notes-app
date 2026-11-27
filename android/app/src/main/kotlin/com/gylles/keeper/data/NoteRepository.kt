package com.gylles.keeper.data

import kotlinx.coroutines.flow.Flow

interface NoteRepository {
    /** The local database, newest first. The UI only ever reads from here. */
    val notes: Flow<List<Note>>

    suspend fun add(title: String, content: String)

    /** Local only: the API has no update route. */
    suspend fun update(id: Long, title: String, content: String)

    suspend fun delete(id: Long)

    /** Push local changes, then pull the server list. [SyncResult.Retry] means we were offline. */
    suspend fun sync(): SyncResult
}

/** Asks the OS to run a sync when the network is available. */
fun interface SyncScheduler {
    fun requestSync()
}
