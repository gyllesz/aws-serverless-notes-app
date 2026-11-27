package com.gylles.keeper.data

import app.cash.turbine.test
import com.gylles.keeper.data.local.SyncState
import com.gylles.keeper.data.remote.NoteDto
import com.gylles.keeper.fakes.FakeKeeperApi
import com.gylles.keeper.fakes.FakeNoteDao
import com.gylles.keeper.fakes.FakeSyncScheduler
import com.gylles.keeper.fakes.FakeTransactionRunner
import com.gylles.keeper.fakes.httpError
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class OfflineFirstNoteRepositoryTest {
    private val dao = FakeNoteDao()
    private val api = FakeKeeperApi()
    private val scheduler = FakeSyncScheduler()
    private val transactions = FakeTransactionRunner()
    private var now = 1_000L
    private val repo = OfflineFirstNoteRepository(dao, api, scheduler, transactions, Clock { now++ })

    private suspend fun syncedNote(remoteId: String = "r1", title: String = "Hello", content: String = "x"): Long {
        api.server += NoteDto(remoteId, title, content)
        repo.sync()
        return dao.all.single { it.remoteId == remoteId }.id
    }

    // ---- local writes ----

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
    fun `notes flow shows newest first with a pending status`() = runTest {
        repo.add("old", "a")
        repo.add("new", "b")

        repo.notes.test {
            val list = awaitItem()
            assertEquals(listOf("new", "old"), list.map { it.title })
            assertTrue(list.all { it.status == NoteStatus.Pending })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `update of a pending note asks for a sync again`() = runTest {
        repo.add("draft", "v1")
        val before = scheduler.requests

        repo.update(dao.all.single().id, "final", "v2")

        assertEquals(before + 1, scheduler.requests)
    }

    @Test
    fun `update of a synced note is local only and is shown as an edit on this phone`() = runTest {
        val id = syncedNote()
        val requests = scheduler.requests

        repo.update(id, "Edited", "y")
        repo.sync()

        val row = dao.all.single()
        assertEquals("Edited", row.title)
        assertEquals("y", row.content)
        assertEquals(SyncState.SYNCED, row.syncState)
        assertTrue(row.locallyEdited)
        assertEquals(requests, scheduler.requests)
        assertTrue(api.createCalls.isEmpty())
        assertTrue(api.deleteCalls.isEmpty())
        repo.notes.test {
            assertEquals(NoteStatus.LocalEdit, awaitItem().single().status)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `update of a pending note is what gets pushed and is not marked as a local edit`() = runTest {
        repo.add("draft", "v1")
        val id = dao.all.single().id

        repo.update(id, "final", "v2")
        repo.sync()

        assertEquals("final", api.createCalls.single().title)
        assertEquals("v2", api.createCalls.single().content)
        assertFalse(dao.all.single().locallyEdited)
    }

    @Test
    fun `an edit made while the create is in flight is kept and flagged as local only`() = runTest {
        repo.add("draft", "v1")
        val id = dao.all.single().id
        api.duringCreate = { repo.update(id, "edited", "v2") }

        repo.sync()

        val row = dao.all.single()
        assertEquals(SyncState.SYNCED, row.syncState)
        assertEquals("edited", row.title)
        assertTrue(row.locallyEdited)
    }

    // ---- push ----

    @Test
    fun `sync pushes a pending create and stores the server id`() = runTest {
        repo.add("Shopping", "Milk")

        assertEquals(SyncResult.Success, repo.sync())

        assertEquals("Shopping", api.createCalls.single().title)
        val row = dao.all.single()
        assertEquals("server-1", row.remoteId)
        assertEquals(SyncState.SYNCED, row.syncState)
    }

    @Test
    fun `offline sync keeps a pending note and asks for a retry`() = runTest {
        repo.add("local only", "not pushed yet")
        api.offline = true

        assertEquals(SyncResult.Retry, repo.sync())
        assertEquals(SyncState.PENDING_CREATE, dao.all.single().syncState)
    }

    @Test
    fun `delete of a never-synced note removes it locally and never calls the API`() = runTest {
        repo.add("temp", "x")

        repo.delete(dao.all.single().id)

        assertTrue(dao.all.isEmpty())
        repo.sync()
        assertTrue(api.deleteCalls.isEmpty())
    }

    @Test
    fun `delete of a synced note hides it at once and removes it from the server on sync`() = runTest {
        val id = syncedNote()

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
        repo.delete(syncedNote())
        api.offline = true

        assertEquals(SyncResult.Retry, repo.sync())
        assertEquals(SyncState.PENDING_DELETE, dao.all.single().syncState)

        api.offline = false
        assertEquals(SyncResult.Success, repo.sync())
        assertTrue(dao.all.isEmpty())
    }

    @Test
    fun `delete treats a 404 from the server as already deleted`() = runTest {
        repo.delete(syncedNote())
        api.deleteFailure = { httpError(404) }
        api.server.clear() // it really is gone on the server

        assertEquals(SyncResult.Success, repo.sync())

        assertTrue(dao.all.isEmpty())
    }

    @Test
    fun `a server error on delete is retried and the note stays hidden`() = runTest {
        repo.delete(syncedNote())
        api.deleteFailure = { httpError(503) }

        assertEquals(SyncResult.Retry, repo.sync())

        assertEquals(SyncState.PENDING_DELETE, dao.all.single().syncState)
    }

    @Test
    fun `a refused delete brings the note back instead of hiding it forever`() = runTest {
        repo.delete(syncedNote())
        api.deleteFailure = { httpError(403) }

        assertEquals(SyncResult.Success, repo.sync())

        assertEquals(SyncState.SYNCED, dao.all.single().syncState)
    }

    @Test
    fun `a note deleted while its own create is in flight is removed from the server too`() = runTest {
        repo.add("temp", "x")
        val id = dao.all.single().id
        api.duringCreate = { repo.delete(id) }

        repo.sync()

        assertTrue(dao.all.isEmpty())
        assertTrue(api.server.isEmpty())
    }

    @Test
    fun `deletes are pushed before creates and a failed delete stops the sync`() = runTest {
        repo.delete(syncedNote())
        repo.add("new", "n")
        api.deleteFailure = { IOException("flaky") }

        assertEquals(SyncResult.Retry, repo.sync())

        assertTrue(api.createCalls.isEmpty())
    }

    @Test
    fun `a server error on create is retried and the note stays pending`() = runTest {
        repo.add("a", "1")
        api.createFailure = { httpError(500) }

        assertEquals(SyncResult.Retry, repo.sync())

        assertEquals(SyncState.PENDING_CREATE, dao.all.single().syncState)
    }

    @Test
    fun `one rejected note does not block the others or the pull`() = runTest {
        repo.add("bad", "1")
        repo.add("good", "2")
        api.createFailure = { if (it.title == "bad") httpError(400) else null }
        api.server += NoteDto("r9", "From web", "w")

        assertEquals(SyncResult.Success, repo.sync())

        val byTitle = dao.all.associateBy { it.title }
        assertEquals(SyncState.REJECTED, byTitle.getValue("bad").syncState)
        assertEquals(SyncState.SYNCED, byTitle.getValue("good").syncState)
        assertEquals(SyncState.SYNCED, byTitle.getValue("From web").syncState)
        // The rejected note is not retried on the next sync, and the pull leaves it alone.
        api.createFailure = { null }
        repo.sync()
        assertEquals(listOf("good"), api.createCalls.map { it.title })
        assertEquals(SyncState.REJECTED, dao.all.single { it.title == "bad" }.syncState)
    }

    @Test
    fun `a rejected note can still be deleted locally`() = runTest {
        repo.add("bad", "1")
        api.createFailure = { httpError(422) }
        repo.sync()

        repo.delete(dao.all.single().id)

        assertTrue(dao.all.isEmpty())
    }

    // ---- pull ----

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
    fun `the pull runs as one all-or-nothing block`() = runTest {
        api.server += NoteDto("r1", "Hello", "x")

        repo.sync()

        assertEquals(1, transactions.runs)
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
        syncedNote()
        api.server.clear()

        repo.sync()

        assertTrue(dao.all.isEmpty())
    }

    @Test
    fun `a note pushed in this sync survives a list that does not show it yet`() = runTest {
        api.hideCreatedFromList = true
        repo.add("fresh", "n")

        repo.sync()
        assertEquals(SyncState.SYNCED, dao.all.single().syncState)

        // Next sync still hides it from the list, but it was not pushed in that sync.
        api.hideCreatedFromList = false
        repo.sync()
        assertEquals(1, dao.all.size)
    }

    @Test
    fun `two syncs at once do not insert the same remote note twice`() = runTest {
        // Happens on app start: the launch sync and the periodic worker's first run overlap.
        api.server += NoteDto("r1", "Hello", "x")

        listOf(async { repo.sync() }, async { repo.sync() }).awaitAll()

        assertEquals(1, dao.all.size)
    }

    @Test
    fun `a lost create response does not leave a duplicate once the server note is listed`() = runTest {
        repo.add("Groceries", "Milk")
        api.loseNextCreateResponse = true

        assertEquals(SyncResult.Retry, repo.sync())
        assertEquals(1, api.server.size)

        assertEquals(SyncResult.Success, repo.sync())

        assertEquals(1, api.createCalls.size)
        val row = dao.all.single()
        assertEquals(SyncState.SYNCED, row.syncState)
        assertEquals("server-1", row.remoteId)
    }

    @Test
    fun `a pending note is not merged with a server note that has different text`() = runTest {
        api.server += NoteDto("r1", "Groceries", "Eggs")
        repo.add("Groceries", "Milk")

        repo.sync()

        assertEquals(2, dao.all.size)
        assertEquals(1, api.createCalls.size)
    }

    // ---- bad replies ----

    @Test
    fun `an unreadable server reply is a failure, not a retry`() = runTest {
        api.listFailure = SerializationException("<html>captive portal</html>")

        assertEquals(SyncResult.Failed, repo.sync())
    }

    @Test
    fun `a client error on the list is a failure but a server error is a retry`() = runTest {
        api.listFailure = httpError(401)
        assertEquals(SyncResult.Failed, repo.sync())

        api.listFailure = httpError(503)
        assertEquals(SyncResult.Retry, repo.sync())

        api.listFailure = httpError(429)
        assertEquals(SyncResult.Retry, repo.sync())
    }
}
