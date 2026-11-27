package com.gylles.keeper.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.gylles.keeper.data.SyncScheduler
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** Both kinds of work wait for a network connection; WorkManager retries with backoff. */
class WorkManagerSyncScheduler @Inject constructor(
    private val context: Context,
) : SyncScheduler {
    private val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    override fun requestSync() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(constraints).build()
        // KEEP: if a sync is already queued it will see the newest rows anyway.
        WorkManager.getInstance(context).enqueueUniqueWork(ONE_TIME, ExistingWorkPolicy.KEEP, request)
    }

    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private companion object {
        const val ONE_TIME = "keeper-sync-now"
        const val PERIODIC = "keeper-sync-periodic"
    }
}
