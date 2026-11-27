package com.gylles.keeper.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), KeeperDatabase::class.java)

    private fun insert(db: androidx.sqlite.db.SupportSQLiteDatabase, remote: String?, title: String) =
        db.execSQL(
            "INSERT INTO notes (remoteId, title, content, syncState, createdAt) " +
                "VALUES (${remote?.let { "'$it'" } ?: "NULL"}, '$title', 'c', 'SYNCED', 1)",
        )

    @Test
    fun `1 to 2 removes duplicate server notes, adds the unique index and the edit flag`() {
        helper.createDatabase("keeper-test", 1).use { db ->
            insert(db, "r1", "first")
            insert(db, "r1", "duplicate")
            insert(db, null, "local a")
            insert(db, null, "local b")
            insert(db, "r2", "other")
        }

        val migrated = helper.runMigrationsAndValidate("keeper-test", 2, true, KeeperMigrations.MIGRATION_1_2)

        migrated.query("SELECT title, locallyEdited FROM notes ORDER BY id").use { c ->
            val rows = buildList { while (c.moveToNext()) add(c.getString(0) to c.getInt(1)) }
            assertEquals(listOf("first" to 0, "local a" to 0, "local b" to 0, "other" to 0), rows)
        }
        // The unique index now rejects a duplicate.
        val failed = runCatching { insert(migrated, "r1", "again") }.isFailure
        assertEquals(true, failed)
    }

    @Test
    fun `1 to 2 also works on a database that already has the unique index`() {
        helper.createDatabase("keeper-test-2", 1).use { db ->
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_notes_remoteId ON notes(remoteId)")
            insert(db, "r1", "only")
        }

        helper.runMigrationsAndValidate("keeper-test-2", 2, true, KeeperMigrations.MIGRATION_1_2)
    }
}
