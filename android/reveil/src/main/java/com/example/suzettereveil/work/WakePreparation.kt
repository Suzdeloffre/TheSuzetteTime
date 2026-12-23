package com.example.suzettereveil.work

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.suzettereveil.R
import com.example.suzettereveil.data.CalendarReader
import com.example.suzettereveil.data.LifeQuestClient
import com.example.suzettereveil.data.TodoTodayReader
import com.example.suzettereveil.data.WakeDataLoader
import com.example.suzettereveil.data.WeatherClient
import com.example.suzettereveil.radio.FallbackSpeech
import com.example.suzettereveil.radio.LocalSpeech
import com.example.suzettereveil.radio.PiperSpeech
import com.example.suzettereveil.radio.PreparedWakeStore
import com.example.suzettereveil.radio.SherpaVoice
import com.example.suzettereveil.radio.WakePreparer
import com.example.suzettereveil.settings.settingsRepository
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

private const val TAG = "SuzettePrepare"

/**
 * About [LEAD] before the alarm, an exact alarm starts the preparation of the broadcast. It is a separate alarm:
 * whatever happens to it, the wake-up alarm rings at its own time.
 */
object WakePreparation {
    val LEAD: Duration = Duration.ofMinutes(15)
    const val WORK_NAME = "wake-prepare"
    const val EXTRA_TRIGGER = "trigger"
    private const val REQUEST_CODE = 102

    /** [LEAD] before [trigger], or at once when that moment is already past. */
    fun startAt(now: Long, trigger: Long): Long = maxOf(now, trigger - LEAD.toMillis())

    fun schedule(context: Context, trigger: Long, now: Long) {
        runCatching {
            context.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, startAt(now, trigger), intent(context, trigger),
            )
        }.onFailure { Log.w(TAG, "Préparation non planifiée", it) }
    }

    fun cancel(context: Context) {
        runCatching { context.getSystemService(AlarmManager::class.java).cancel(intent(context, 0L)) }
        stopWork(context)
    }

    /** Stops a preparation in progress (the alarm is ringing: the live voice takes over). */
    fun stopWork(context: Context) {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME) }
    }

    private fun intent(context: Context, trigger: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context, REQUEST_CODE,
            Intent(context, PrepareReceiver::class.java).putExtra(EXTRA_TRIGGER, trigger),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}

class PrepareReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val trigger = intent.getLongExtra(WakePreparation.EXTRA_TRIGGER, 0L)
        if (trigger <= 0L) return
        Log.i(TAG, "Préparation du réveil demandée")
        // Bridges the gap until the worker holds its own lock.
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "suzettereveil:prepare-start").acquire(30_000L)
        val request = OneTimeWorkRequestBuilder<PrepareWakeWorker>()
            .setInputData(workDataOf(WakePreparation.EXTRA_TRIGGER to trigger))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(WakePreparation.WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }.onFailure { Log.w(TAG, "Préparation non lancée", it) }
    }
}

class PrepareWakeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val settings = context.settingsRepository().current()
        val millis = inputData.getLong(WakePreparation.EXTRA_TRIGGER, 0L)
        val trigger = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        // Nothing to do when the alarm is off or past. The sources only know the current day: an alarm just
        // after midnight is left to the live synthesis.
        val now = ZonedDateTime.now(trigger.zone)
        if (!settings.enabled || !trigger.isAfter(now) || trigger.toLocalDate() != now.toLocalDate()) return Result.success()

        val lock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "suzettereveil:prepare")
        lock.acquire(Duration.ofMinutes(10).toMillis())
        try {
            val preparer = WakePreparer(
                PreparedWakeStore.of(context.cacheDir),
                speechFor = { dir ->
                    FallbackSpeech(
                        PiperSpeech(dir, { SherpaVoice.load(context) }, { context.settingsRepository().current() }),
                        LocalSpeech(context, outputDir = dir),
                    )
                },
                content = { s, at ->
                    WakeDataLoader(
                        LifeQuestClient(cache = LifeQuestPrefetchWorker.cache(context)),
                        WeatherClient(),
                        phoneEvents = { CalendarReader(context).readToday() },
                        phoneTasks = { TodoTodayReader(context).readTop(it) },
                    ).load(s, at.toLocalDate(), timeoutMs = 10_000)
                },
            )
            Log.i(TAG, "Préparation du réveil commencée")
            val ready = withTimeoutOrNull(Duration.ofMinutes(8).toMillis()) {
                preparer.prepare(trigger, settings, requireWeather = runAttemptCount == 0)
            } == true
            Log.i(TAG, if (ready) "Réveil prêt : voix préparée" else "Préparation incomplète")
            return if (ready || runAttemptCount >= 1) Result.success() else Result.retry()
        } finally {
            if (lock.isHeld) lock.release()
        }
    }

    /** Required for expedited work before Android 12. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("prepare", "Préparation du réveil", NotificationManager.IMPORTANCE_LOW))
        val notification = NotificationCompat.Builder(applicationContext, "prepare")
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle("Suzette Réveil prépare le réveil")
            .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(43_000, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST)
        else ForegroundInfo(43_000, notification)
    }
}
