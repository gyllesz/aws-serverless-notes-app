package com.gylles.keeper.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun `update and deleteById change the stored row`() = runTest {
        val id = dao.insert(note("a", 1))

        dao.update(dao.getById(id)!!.copy(title = "b", syncState = SyncState.PENDING_CREATE))
        assertEquals("b", dao.getById(id)!!.title)
        assertEquals(listOf("b"), dao.getByState(SyncState.PENDING_CREATE).map { it.title })

        dao.deleteById(id)
        assertNull(dao.getById(id))
    }

    @Test(expected = android.database.sqlite.SQLiteConstraintException::class)
    fun `the database refuses two rows for the same server note`() = runTest {
        dao.insert(note("a", 1, remote = "r1"))
        dao.insert(note("b", 2, remote = "r1"))
    }

    @Test
    fun `many local-only rows are allowed because null remote ids do not clash`() = runTest {
        dao.insert(note("a", 1, SyncState.PENDING_CREATE))
        dao.insert(note("b", 2, SyncState.PENDING_CREATE))

        assertEquals(2, dao.getAll().size)
    }
}
