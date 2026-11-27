package com.gylles.keeper.di

import android.content.Context
import androidx.room.Room
import com.gylles.keeper.BuildConfig
import com.gylles.keeper.data.NoteRepository
import com.gylles.keeper.data.OfflineFirstNoteRepository
import com.gylles.keeper.data.SyncScheduler
import com.gylles.keeper.data.local.KeeperDatabase
import com.gylles.keeper.data.local.NoteDao
import com.gylles.keeper.data.remote.ApiFactory
import com.gylles.keeper.data.remote.KeeperApi
import com.gylles.keeper.sync.WorkManagerSyncScheduler
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): KeeperDatabase =
        Room.databaseBuilder(context, KeeperDatabase::class.java, "keeper.db").build()

    @Provides
    fun noteDao(db: KeeperDatabase): NoteDao = db.noteDao()

    @Provides
    @Singleton
    fun api(): KeeperApi = ApiFactory.create(BuildConfig.API_BASE_URL)

    @Provides
    @Singleton
    fun scheduler(@ApplicationContext context: Context): WorkManagerSyncScheduler =
        WorkManagerSyncScheduler(context)

    @Provides
    @Singleton
    fun repository(
        dao: NoteDao,
        api: KeeperApi,
        scheduler: WorkManagerSyncScheduler,
    ): NoteRepository = OfflineFirstNoteRepository(dao, api, scheduler)
}
