package com.gylles.keeper.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.gylles.keeper.data.NoteRepository
import com.gylles.keeper.data.SyncResult
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: NoteRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (repository.sync()) {
        SyncResult.Success -> Result.success()
        SyncResult.Retry -> Result.retry()
        SyncResult.Failed -> Result.failure()
    }
}
