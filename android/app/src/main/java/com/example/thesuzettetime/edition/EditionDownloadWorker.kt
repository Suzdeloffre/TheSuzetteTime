package com.example.thesuzettetime.edition

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.thesuzettetime.network.UnauthorizedException
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Downloads the latest edition and its audio into the cache (F8, A-14). Network required;
 * on failure WorkManager retries with a backoff. Each run schedules the next ones before starting.
 */
class EditionDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = applicationContext.settingsRepository().current()
        EditionDownloadScheduler.schedule(applicationContext, settings)
        if (settings.serverUrl.isBlank()) return Result.success()
        return try {
            repositoryFactory(applicationContext).download(settings)
            Result.success()
        } catch (e: UnauthorizedException) {
            Result.failure() // a retry cannot fix a wrong token
        } catch (e: Exception) {
            if (runAttemptCount >= MAX_ATTEMPTS) Result.failure() else Result.retry()
        }
    }

    companion object {
        const val MAX_ATTEMPTS = 5

        /** Replaceable in tests. */
        @Volatile var repositoryFactory: (Context) -> EditionRepository = { EditionRepository.create(it) }
    }
}

/** Plans the downloads: every day at 5:00, and 30 minutes before the alarm on the days it rings. */
object EditionDownloadScheduler {
    const val TAG = "edition-download"
    private val FIXED_TIME = LocalTime.of(5, 0)
    private val BEFORE_ALARM = Duration.ofMinutes(30)

    /** Next download instants strictly after [now]: the daily 5:00 one, and the one before the alarm (if any day is enabled). */
    fun nextTimes(now: ZonedDateTime, s: Settings): List<ZonedDateTime> {
        val out = mutableListOf(nextAt(now, FIXED_TIME) { true })
        if (s.days.isNotEmpty()) {
            val alarmTime = LocalTime.of(s.hour, s.minute).minus(BEFORE_ALARM)
            // An alarm in the first 30 minutes of the day means a download on the evening before: the alarm day is the day after the download day.
            val wraps = s.hour * 60 + s.minute < BEFORE_ALARM.toMinutes()
            out += nextAt(now, alarmTime) { day -> alarmDay(day, wraps) in s.days }
        }
        return out.distinct().sorted()
    }

    private fun alarmDay(downloadDay: LocalDate, wraps: Boolean): DayOfWeek =
        (if (wraps) downloadDay.plusDays(1) else downloadDay).dayOfWeek

    private fun nextAt(now: ZonedDateTime, time: LocalTime, dayOk: (LocalDate) -> Boolean): ZonedDateTime {
        var day = now.toLocalDate()
        repeat(9) {
            val candidate = ZonedDateTime.of(day, time, now.zone)
            if (candidate.isAfter(now) && dayOk(day)) return candidate
            day = day.plusDays(1)
        }
        return ZonedDateTime.of(day, time, now.zone)
    }

    /** Enqueues the next downloads; names carry the instant, so planning twice is harmless. */
    fun schedule(context: Context, s: Settings, now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())) {
        if (s.serverUrl.isBlank()) return
        val wm = WorkManager.getInstance(context)
        nextTimes(now, s).forEach { at ->
            val request = OneTimeWorkRequestBuilder<EditionDownloadWorker>()
                .setInitialDelay(Duration.between(now, at).toMillis(), TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
                .addTag(TAG)
                .build()
            wm.enqueueUniqueWork("$TAG-${at.toInstant()}", ExistingWorkPolicy.KEEP, request)
        }
    }

    /** Unique name of the immediate download, so opening the app several times queues it only once. */
    const val NOW_WORK = "edition-download-now"

    /**
     * Downloads now when the edition of [today] is not on the phone (first launch, history cleared,
     * phone off at download time). Does nothing without a server.
     */
    fun downloadNowIfMissing(context: Context, s: Settings, localDate: String?, today: LocalDate = LocalDate.now()) {
        if (localDate != today.toString()) downloadNow(context, s)
    }

    /** Asks the server now for the latest revision; queued only once. Does nothing without a server. */
    fun downloadNow(context: Context, s: Settings) {
        if (s.serverUrl.isBlank()) return
        val request = OneTimeWorkRequestBuilder<EditionDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW_WORK, ExistingWorkPolicy.KEEP, request)
    }

    /** After a settings change: forget the plan and rebuild it. */
    fun reschedule(context: Context, s: Settings) {
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
        schedule(context, s)
    }
}
