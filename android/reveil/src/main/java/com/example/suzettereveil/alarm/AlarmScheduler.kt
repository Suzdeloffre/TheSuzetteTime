package com.example.suzettereveil.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.suzettereveil.settings.Settings
import com.example.suzettereveil.ui.MainActivity
import com.example.suzettereveil.work.LifeQuestPrefetchWorker
import com.example.suzettereveil.work.WakePreparation
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Computes and registers the next wake-up alarm, and the evening fetch of the LifeQuest data. */
object AlarmScheduler {

    const val ACTION_ALARM = "com.example.suzettereveil.ACTION_ALARM"
    const val EXTRA_SNOOZE = "snooze"
    /** The planned time of a regular alarm (not set for a snooze). */
    const val EXTRA_TRIGGER = "trigger"
    const val SNOOZE_MINUTES = 9L
    private const val REQUEST_CODE = 100
    private const val REQUEST_SHOW = 101

    /** The evening before the alarm, at this hour, the day and tasks are fetched from LifeQuest. */
    const val EVENING_HOUR = 21

    /**
     * Pure computation: the next trigger strictly after [now] at [hour]:[minute] local time on an enabled day.
     * Built from the local date and time so that it stays at the same wall-clock time across a DST change.
     * Returns null when no day is enabled.
     */
    fun nextTrigger(now: ZonedDateTime, hour: Int, minute: Int, days: Set<DayOfWeek>): ZonedDateTime? {
        if (days.isEmpty()) return null
        for (offset in 0L..7L) {
            val date = now.toLocalDate().plusDays(offset)
            if (date.dayOfWeek !in days) continue
            val candidate = ZonedDateTime.of(date, LocalTime.of(hour, minute), now.zone)
            if (candidate.isAfter(now)) return candidate
        }
        return null
    }

    fun nextTrigger(now: ZonedDateTime, s: Settings): ZonedDateTime? = nextTrigger(now, s.hour, s.minute, s.days)

    /** Delay before the evening fetch: 21:00 the day before [trigger], or none when that moment is already past. */
    fun prefetchDelay(now: ZonedDateTime, trigger: ZonedDateTime): Duration {
        val evening = ZonedDateTime.of(trigger.toLocalDate().minusDays(1), LocalTime.of(EVENING_HOUR, 0), trigger.zone)
        return if (evening.isAfter(now)) Duration.between(now, evening) else Duration.ZERO
    }

    fun canScheduleExact(context: Context): Boolean =
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /**
     * Registers the wake-up alarm with setAlarmClock, the evening fetch and the preparation of the voice
     * 15 minutes before. When the alarm is off they are all cancelled. Returns the trigger time, or null if none or not permitted.
     */
    fun schedule(context: Context, settings: Settings, now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())): ZonedDateTime? {
        val next = if (settings.enabled) nextTrigger(now, settings) else null
        val am = context.getSystemService(AlarmManager::class.java)
        if (next == null) {
            am.cancel(alarmIntent(context, snooze = false))
            LifeQuestPrefetchWorker.cancel(context)
            WakePreparation.cancel(context)
            return null
        }
        if (settings.lifequestConfigured) {
            // A failure of the background queue must never prevent the alarm from being registered.
            runCatching { LifeQuestPrefetchWorker.schedule(context, prefetchDelay(now, next)) }
        }
        val trigger = next.toInstant().toEpochMilli()
        if (!scheduleAt(context, trigger, snooze = false)) return null
        // After the alarm itself: the preparation must never prevent it.
        WakePreparation.schedule(context, trigger, now.toInstant().toEpochMilli())
        return next
    }

    /** Snooze: rings again after [minutes] minutes (same receiver, same wake sequence). */
    fun snooze(context: Context, minutes: Long = SNOOZE_MINUTES, nowMillis: Long = System.currentTimeMillis()): Boolean =
        scheduleAt(context, nowMillis + Duration.ofMinutes(minutes).toMillis(), snooze = true)

    private fun scheduleAt(context: Context, triggerMillis: Long, snooze: Boolean): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        return try {
            val show = PendingIntent.getActivity(
                context, REQUEST_SHOW, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            am.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerMillis, show),
                alarmIntent(context, snooze, if (snooze) 0L else triggerMillis),
            )
            true
        } catch (e: SecurityException) {
            false // exact alarms not allowed: the settings screen asks the user
        }
    }

    private fun alarmIntent(context: Context, snooze: Boolean, trigger: Long = 0L): PendingIntent =
        PendingIntent.getBroadcast(
            context, REQUEST_CODE,
            Intent(context, AlarmReceiver::class.java).setAction(ACTION_ALARM).putExtra(EXTRA_SNOOZE, snooze)
                .putExtra(EXTRA_TRIGGER, trigger),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
