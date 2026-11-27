package com.gylles.keeper.data

import kotlinx.coroutines.flow.Flow

interface NoteRepository {
    /** The local database, newest first. The UI only ever reads from here. */
    val notes: Flow<List<Note>>

    suspend fun add(title: String, content: String)

    /** Local only: the API has no update route. */
    suspend fun update(id: Long, title: String, content: String)

    suspend fun delete(id: Long)

    /** Push local changes, then pull the server list. */
    suspend fun sync(): SyncResult
}

/** Asks the OS to run syncs. Implemented with WorkManager in the app and faked in tests. */
interface SyncScheduler {
    /** Run one sync as soon as there is a network connection. */
    fun requestSync()

    /** Keep a sync running every 15 minutes in the background. */
    fun schedulePeriodic()
}

/** A clock the tests can control. */
fun interface Clock {
    fun now(): Long
}
