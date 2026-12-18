package com.example.suzettereveil.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.suzettereveil.alarm.AlarmScheduler
import com.example.suzettereveil.data.LifeQuestCache
import com.example.suzettereveil.data.LifeQuestClient
import com.example.suzettereveil.settings.settingsRepository
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * The evening before the alarm: reads the next day and the tasks from LifeQuest and keeps them in the cache,
 * so that the morning broadcast has them even without a network. Read only; it changes nothing on LifeQuest.
 */
class LifeQuestPrefetchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = applicationContext.settingsRepository().current()
        if (!settings.lifequestConfigured) return Result.success()
        val now = ZonedDateTime.now(ZoneId.systemDefault())
        // The day the alarm will ring: the next trigger's date (today if the alarm is still ahead today).
        val date: LocalDate = AlarmScheduler.nextTrigger(now, settings)?.toLocalDate() ?: now.toLocalDate()
        val data = LifeQuestClient(cache = cache(applicationContext)).load(settings, date, timeoutMs = 15_000)
        // Without a network, try again later (the cache of the previous fetch stays valid meanwhile).
        val fresh = data != null &&
            ((data.events != null && !data.eventsFromCache) || (data.tasks != null && !data.tasksFromCache))
        return if (fresh || runAttemptCount >= MAX_ATTEMPTS) Result.success() else Result.retry()
    }

    companion object {
        const val WORK_NAME = "lifequest-prefetch"
        private const val MAX_ATTEMPTS = 5

        fun cache(context: Context) = LifeQuestCache(File(context.filesDir, "lifequest"))

        fun schedule(context: Context, delay: Duration) {
            val request = OneTimeWorkRequestBuilder<LifeQuestPrefetchWorker>()
                .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) {
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME) }
        }
    }
}
