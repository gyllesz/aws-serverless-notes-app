package com.gylles.keeper.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NoteDaoTest {
    private lateinit var db: KeeperDatabase
    private lateinit var dao: NoteDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, KeeperDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.noteDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun note(title: String, at: Long, state: SyncState = SyncState.SYNCED, remote: String? = null) =
        NoteEntity(remoteId = remote, title = title, content = "c", syncState = state, createdAt = at)

    @Test
    fun `insert returns a generated id and getById reads it back`() = runTest {
        val id = dao.insert(note("a", 1))

        assertEquals("a", dao.getById(id)!!.title)
    }

    @Test
    fun `observeVisible emits newest first and hides pending deletes`() = runTest {
        dao.insert(note("old", 1))
        dao.insert(note("new", 2))
        dao.insert(note("gone", 3, SyncState.PENDING_DELETE))

        dao.observeVisible().test {
            assertEquals(listOf("new", "old"), awaitItem().map { it.title })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `observeVisible re-emits when a row changes`() = runTest {
        dao.observeVisible().test {
            assertEquals(emptyList<NoteEntity>(), awaitItem())
            dao.insert(note("a", 1))
            assertEquals(listOf("a"), awaitItem().map { it.title })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the database ignores a second row for the same server note`() = runTest {
        dao.insert(note("a", 1, remote = "r1"))

        val second = dao.insert(note("b", 2, remote = "r1"))

        assertEquals(-1L, second)
        assertEquals(listOf("a"), dao.getAll().map { it.title })
    }

    @Test
    fun `many local-only rows are allowed because null remote ids do not clash`() = runTest {
        dao.insert(note("a", 1, SyncState.PENDING_CREATE))
        dao.insert(note("b", 2, SyncState.PENDING_CREATE))

        assertEquals(2, dao.getAll().size)
    }

    @Test
    fun `updateContent flags only synced rows as edited and skips pending deletes`() = runTest {
        val synced = dao.insert(note("s", 1, remote = "r1"))
        val pending = dao.insert(note("p", 2, SyncState.PENDING_CREATE))
        val gone = dao.insert(note("g", 3, SyncState.PENDING_DELETE, remote = "r2"))

        assertEquals(1, dao.updateContent(synced, "s2", "c2"))
        assertEquals(1, dao.updateContent(pending, "p2", "c2"))
        assertEquals(0, dao.updateContent(gone, "g2", "c2"))

        assertTrue(dao.getById(synced)!!.locallyEdited)
        assertFalse(dao.getById(pending)!!.locallyEdited)
        assertEquals("g", dao.getById(gone)!!.title)
    }

    @Test
    fun `markSynced only touches a pending create and flags text that changed after the push`() = runTest {
        val id = dao.insert(note("a", 1, SyncState.PENDING_CREATE))
        dao.updateContent(id, "a-edited", "c")

        assertEquals(1, dao.markSynced(id, "r1", sentTitle = "a", sentContent = "c"))
        assertTrue(dao.getById(id)!!.locallyEdited)
        assertEquals(0, dao.markSynced(id, "r2", sentTitle = "a-edited", sentContent = "c"))
        assertEquals("r1", dao.getById(id)!!.remoteId)
    }

    @Test
    fun `markPendingDelete and deleteLocalOnly each act only on the rows they are meant for`() = runTest {
        val synced = dao.insert(note("s", 1, remote = "r1"))
        val pending = dao.insert(note("p", 2, SyncState.PENDING_CREATE))

        assertEquals(0, dao.markPendingDelete(pending))
        assertEquals(1, dao.markPendingDelete(synced))
        assertEquals(0, dao.deleteLocalOnly(synced))
        assertEquals(1, dao.deleteLocalOnly(pending))
        assertNull(dao.getById(pending))
        assertEquals(SyncState.PENDING_DELETE, dao.getById(synced)!!.syncState)
    }
}
