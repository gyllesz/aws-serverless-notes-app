package com.gylles.keeper.data

import app.cash.turbine.test
import com.gylles.keeper.data.local.SyncState
import com.gylles.keeper.data.remote.NoteDto
import com.gylles.keeper.fakes.FakeKeeperApi
import com.gylles.keeper.fakes.FakeNoteDao
import com.gylles.keeper.fakes.FakeSyncScheduler
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineFirstNoteRepositoryTest {
    private val dao = FakeNoteDao()
    private val api = FakeKeeperApi()
    private val scheduler = FakeSyncScheduler()
    private var now = 1_000L
    private val repo = OfflineFirstNoteRepository(dao, api, scheduler, clock = { now++ })

    @Test
    fun `add saves locally as pending and asks for a sync without calling the API`() = runTest {
        repo.add("Shopping", "Milk")

        val row = dao.all.single()
        assertEquals(SyncState.PENDING_CREATE, row.syncState)
        assertEquals(null, row.remoteId)
        assertEquals(1, scheduler.requests)
        assertTrue(api.createCalls.isEmpty())
    }

    @Test
    fun `notes flow shows newest first and marks pending notes as not synced`() = runTest {
        repo.add("old", "a")
        repo.add("new", "b")

        repo.notes.test {
            val list = awaitItem()
            assertEquals(listOf("new", "old"), list.map { it.title })
            assertTrue(list.none { it.isSynced })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `sync pushes a pending create and stores the server id`() = runTest {
        repo.add("Shopping", "Milk")

        val result = repo.sync()

        assertEquals(SyncResult.Success, result)
        assertEquals(1, api.createCalls.size)
        assertEquals("Shopping", api.createCalls.single().title)
        val row = dao.all.single()
        assertEquals("server-1", row.remoteId)
        assertEquals(SyncState.SYNCED, row.syncState)
    }

    @Test
    fun `sync pulls remote notes that are not stored locally`() = runTest {
        api.server += NoteDto("r1", "Hello", "From API Gateway")

        repo.sync()

        val row = dao.all.single()
        assertEquals("r1", row.remoteId)
        assertEquals("Hello", row.title)
        assertEquals(SyncState.SYNCED, row.syncState)
    }

    @Test
    fun `sync does not duplicate a note it already has`() = runTest {
        api.server += NoteDto("r1", "Hello", "x")

        repo.sync()
        repo.sync()

        assertEquals(1, dao.all.size)
    }

    @Test
    fun `sync drops local synced notes that were deleted on the server`() = runTest {
        api.server += NoteDto("r1", "Hello", "x")
        repo.sync()
        api.server.clear()

        repo.sync()

        assertTrue(dao.all.isEmpty())
    }

    @Test
    fun `offline sync keeps a pending note and asks for a retry`() = runTest {
        repo.add("local only", "not pushed yet")
        api.offline = true

        val result = repo.sync()

        assertEquals(SyncResult.Retry, result)
        assertEquals(SyncState.PENDING_CREATE, dao.all.single().syncState)
    }

    @Test
    fun `delete of a never-synced note removes it locally and never calls the API`() = runTest {
        repo.add("temp", "x")
        val id = dao.all.single().id

        repo.delete(id)

        assertTrue(dao.all.isEmpty())
        repo.sync()
        assertTrue(api.deleteCalls.isEmpty())
    }

    @Test
    fun `delete of a synced note hides it at once and removes it from the server on sync`() = runTest {
        api.server += NoteDto("r1", "Hello", "x")
        repo.sync()
        val id = dao.all.single().id

        repo.delete(id)

        repo.notes.test {
            assertTrue(awaitItem().isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(SyncState.PENDING_DELETE, dao.all.single().syncState)

        repo.sync()

        assertEquals(listOf("r1"), api.deleteCalls)
        assertTrue(dao.all.isEmpty())
        assertTrue(api.server.isEmpty())
    }

    @Test
    fun `offline delete stays hidden and is retried later`() = runTest {
        api.server += NoteDto("r1", "Hello", "x")
        repo.sync()
        val id = dao.all.single().id
        repo.delete(id)
        api.offline = true

        assertEquals(SyncResult.Retry, repo.sync())
        assertEquals(SyncState.PENDING_DELETE, dao.all.single().syncState)

        api.offline = false
        assertEquals(SyncResult.Success, repo.sync())
        assertTrue(dao.all.isEmpty())
    }

    @Test
    fun `two syncs at once do not insert the same remote note twice`() = runTest {
        // Happens on app start: the launch sync and the periodic worker's first run overlap.
        api.server += NoteDto("r1", "Hello", "x")

        listOf(async { repo.sync() }, async { repo.sync() }).awaitAll()

        assertEquals(1, dao.all.size)
    }

    @Test
    fun `update changes the local note only because the API has no update route`() = runTest {
        api.server += NoteDto("r1", "Hello", "x")
        repo.sync()
        val id = dao.all.single().id

        repo.update(id, "Edited", "y")
        repo.sync()

        val row = dao.all.single()
        assertEquals("Edited", row.title)
        assertEquals("y", row.content)
        assertEquals(SyncState.SYNCED, row.syncState)
        assertTrue(api.createCalls.isEmpty())
        assertTrue(api.deleteCalls.isEmpty())
    }

    @Test
    fun `update of a pending note is what gets pushed`() = runTest {
        repo.add("draft", "v1")
        val id = dao.all.single().id

        repo.update(id, "final", "v2")
        repo.sync()

        assertEquals("final", api.createCalls.single().title)
        assertEquals("v2", api.createCalls.single().content)
    }
}
