package com.gymtracker.app.work

import android.content.Context
import androidx.hilt.work.HiltWorker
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
import androidx.work.workDataOf
import com.gymtracker.app.data.cloud.CloudSyncManager
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

@HiltWorker
class CloudSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val prefsRepo: UserPreferencesRepository,
    private val cloudSyncManager: CloudSyncManager
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = prefsRepo.getOnce()
        if (!prefs.supabaseAutoSyncEnabled || prefs.supabaseUserId.isNullOrBlank()) {
            return Result.success()
        }
        val incremental = inputData.getBoolean(KEY_INCREMENTAL, false)
        return runCatching {
            if (incremental) {
                cloudSyncManager.syncIncremental()
            } else {
                cloudSyncManager.syncNow()
            }
            Result.success()
        }.getOrElse {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val UNIQUE_PERIODIC_NAME = "supabase_cloud_heartbeat"
        private const val UNIQUE_ONESHOT_NAME = "supabase_cloud_sync_now"
        private const val UNIQUE_INCREMENTAL_NAME = "supabase_cloud_sync_incremental"
        private const val KEY_INCREMENTAL = "incremental_only"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<CloudSyncWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    req
                )
            }
        }

        fun enqueueImmediate(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(constraints)
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    UNIQUE_ONESHOT_NAME,
                    ExistingWorkPolicy.REPLACE,
                    req
                )
            }
        }

        fun enqueueDebouncedIncremental(context: Context, delaySeconds: Long = 45L) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(constraints)
                .setInitialDelay(delaySeconds.coerceAtLeast(5L), TimeUnit.SECONDS)
                .setInputData(workDataOf(KEY_INCREMENTAL to true))
                .build()
            runCatching {
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    UNIQUE_INCREMENTAL_NAME,
                    ExistingWorkPolicy.REPLACE,
                    req
                )
            }
        }
    }
}
