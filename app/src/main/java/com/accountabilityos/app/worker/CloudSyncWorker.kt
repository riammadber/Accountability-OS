package com.accountabilityos.app.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.accountabilityos.domain.repository.AccountabilityRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

/**
 * Offline-First Background Sync Worker:
 * - One-time immediate sync with exponential backoff whenever local data changes offline.
 * - Periodic 6-hour safety-net sync (`NetworkType.CONNECTED`) so weak mobile networks never
 *   permanently strand unsynced outbox items.
 */
class CloudSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params), KoinComponent {

    private val repository: AccountabilityRepository by inject()

    override suspend fun doWork(): Result {
        if (!repository.isLiveSupabaseConfigured()) {
            return Result.success()
        }
        return repository.syncWithCloud().fold(
            onSuccess = { Result.success() },
            onFailure = { err ->
                when {
                    isPermanentAuthFailure(err) -> Result.failure()
                    runAttemptCount < MAX_RETRY_ATTEMPTS -> Result.retry()
                    else -> Result.failure() // Periodic 6h worker will continue retrying safely
                }
            }
        )
    }

    companion object {
        const val UNIQUE_SYNC_WORK_NAME = "accountability_cloud_outbox_sync"
        const val PERIODIC_SYNC_WORK_NAME = "accountability_cloud_periodic_sync"
        private const val MAX_RETRY_ATTEMPTS = 12

        internal fun isPermanentAuthFailure(err: Throwable?): Boolean {
            if (err == null) return false
            var cur: Throwable? = err
            while (cur != null) {
                if (cur is java.io.IOException) return false
                cur = cur.cause.takeIf { it !== cur }
            }
            val msg = err.message.orEmpty().lowercase()
            return msg.contains("jwt expired") ||
                msg.contains("refresh_token") ||
                msg.contains("invalid_grant") ||
                msg.contains("session_not_found") ||
                msg.contains("not authenticated")
        }

        fun enqueueWhenConnected(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_SYNC_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun schedulePeriodicSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<CloudSyncWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_SYNC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        /** Cancels both one-time and periodic cloud sync work (e.g. on sign-out). */
        fun cancel(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(UNIQUE_SYNC_WORK_NAME)
            wm.cancelUniqueWork(PERIODIC_SYNC_WORK_NAME)
        }
    }
}
