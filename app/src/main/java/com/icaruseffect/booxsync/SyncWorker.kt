package com.icaruseffect.booxsync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * WorkManager entry point. The heavy lifting lives in [SyncRunner]; this worker
 * just schedules it on the IO dispatcher.
 *
 * Scheduling policy (spec M2): periodic work at the 15-minute WorkManager
 * minimum, unique name, KEEP policy, connected-network constraint, no charging
 * constraint. A manual one-time sync is enqueued on demand from the UI.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // SyncRunner records per-target errors internally and never aborts on a
        // single target, so a normal run always completes. Unexpected throws fall
        // through to WorkManager's default backoff retry.
        SyncRunner(applicationContext).run()
        Result.success()
    }

    companion object {
        private const val PERIODIC_WORK = "booxsync_periodic"
        private const val MANUAL_WORK = "booxsync_manual"
        private const val TRIGGERED_WORK = "booxsync_triggered"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK)
        }

        fun syncNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                MANUAL_WORK,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        /**
         * Queues an on-demand one-time sync (e.g. from the screen-off receiver).
         * Network-gated like the periodic job; KEEP coalesces rapid triggers so an
         * already-pending/running sync is not duplicated. SyncRunner still only pushes
         * books whose progress actually changed.
         */
        fun enqueueTriggeredSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                TRIGGERED_WORK,
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }
}
