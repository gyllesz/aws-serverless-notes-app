package com.gylles.keeper.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import javax.inject.Inject

@Database(entities = [NoteEntity::class], version = 2, exportSchema = true)
abstract class KeeperDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
}

object KeeperMigrations {
    /**
     * Version 1 had no unique index, so builds before the sync fix may hold the same server note twice.
     * Keep the oldest copy, then add the index (IF NOT EXISTS: a later build already created it at version 1)
     * and the edit flag.
     */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "DELETE FROM notes WHERE remoteId IS NOT NULL AND id NOT IN " +
                    "(SELECT MIN(id) FROM notes WHERE remoteId IS NOT NULL GROUP BY remoteId)",
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_notes_remoteId ON notes (remoteId)")
            db.execSQL("ALTER TABLE notes ADD COLUMN locallyEdited INTEGER NOT NULL DEFAULT 0")
        }
    }
}

/** Runs a block as one database transaction: everything inside happens or nothing does. */
interface TransactionRunner {
    suspend fun <T> run(block: suspend () -> T): T
}

class RoomTransactionRunner @Inject constructor(private val db: KeeperDatabase) : TransactionRunner {
    override suspend fun <T> run(block: suspend () -> T): T = db.withTransaction { block() }
}
