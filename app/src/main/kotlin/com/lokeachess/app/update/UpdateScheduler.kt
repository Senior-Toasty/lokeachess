package com.lokeachess.app.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lokeachess.app.LokeachessApplication
import java.util.concurrent.TimeUnit

object UpdateScheduler {
    const val UNIQUE_WORK_NAME = "lokeachess-update-check"

    fun schedule(context: Context, preferences: UpdatePreferences) {
        val workManager = WorkManager.getInstance(context)
        if (!preferences.autoCheck) {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }
        val hours = preferences.checkIntervalHours
            .coerceIn(MIN_INTERVAL_HOURS, MAX_INTERVAL_HOURS)
            .toLong()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (preferences.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED,
            )
            .setRequiresBatteryNotLow(preferences.batteryNotLow)
            .build()
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(hours, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    const val MIN_INTERVAL_HOURS = 6
    const val MAX_INTERVAL_HOURS = 72
}

class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val application = applicationContext as? LokeachessApplication ?: return Result.success()
        return runCatching {
            application.appContainer.updateRepository.runBackgroundCheck()
            Result.success()
        }.getOrElse {
            if (runAttemptCount < 3) Result.retry() else Result.success()
        }
    }
}
