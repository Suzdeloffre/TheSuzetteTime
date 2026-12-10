package com.example.thesuzettetime.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.thesuzettetime.settings.Settings
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

/** Computes and registers the next "envelope" alarm. */
object AlarmScheduler {

    const val ACTION_ALARM = "com.example.thesuzettetime.ACTION_ALARM"
    const val EXTRA_SNOOZE = "snooze"
    private const val REQUEST_CODE = 100
    private const val REQUEST_SHOW = 101
    private const val REQUEST_LETTER = 102
    const val ACTION_LETTER = "com.example.thesuzettetime.ACTION_LETTER"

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
            val candidate = ZonedDateTime.of(date, java.time.LocalTime.of(hour, minute), now.zone)
            if (candidate.isAfter(now)) return candidate
        }
        return null
    }

    fun nextTrigger(now: ZonedDateTime, s: Settings): ZonedDateTime? = nextTrigger(now, s.hour, s.minute, s.days)

    fun canScheduleExact(context: Context): Boolean =
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Next "letter" (10 o'clock journal) trigger: every day at the letter time, null when the letter is off. */
    fun nextLetterTrigger(now: ZonedDateTime, s: Settings): ZonedDateTime? =
        if (s.letterEnabled) nextTrigger(now, s.letterHour, s.letterMinute, DayOfWeek.values().toSet()) else null

    /**
     * Registers both alarms: the wake-up one (only in wake mode; returns its trigger time, or null if none or
     * not permitted) and the letter one.
     */
    fun schedule(context: Context, settings: Settings, now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())): ZonedDateTime? {
        scheduleLetter(context, settings, now)
        return scheduleWake(context, settings, now)
    }

    /** Registers the letter alarm (inexact if exact alarms are not allowed), or cancels it when disabled. */
    fun scheduleLetter(context: Context, settings: Settings, now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())): ZonedDateTime? {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = letterIntent(context)
        val next = nextLetterTrigger(now, settings)
        if (next == null) { am.cancel(pi); return null }
        val at = next.toInstant().toEpochMilli()
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
        return next
    }

    private fun letterIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, REQUEST_LETTER,
            Intent(context, LetterAlarmReceiver::class.java).setAction(ACTION_LETTER),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** Registers the wake-up alarm with setAlarmClock. Without wake mode there is no wake-up: the alarm is cancelled. */
    fun scheduleWake(context: Context, settings: Settings, now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())): ZonedDateTime? {
        val next = if (settings.wakeMode) nextTrigger(now, settings) else null
        val am = context.getSystemService(AlarmManager::class.java)
        if (next == null) {
            am.cancel(alarmIntent(context, snooze = false))
            return null
        }
        return if (scheduleAt(context, next.toInstant().toEpochMilli(), snooze = false)) next else null
    }

    /** Snooze: rings again after [minutes] minutes (same receiver, wake sequence). */
    fun snooze(context: Context, minutes: Long = 9, nowMillis: Long = System.currentTimeMillis()): Boolean =
        scheduleAt(context, nowMillis + Duration.ofMinutes(minutes).toMillis(), snooze = true)

    private fun scheduleAt(context: Context, triggerMillis: Long, snooze: Boolean): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        return try {
            val show = PendingIntent.getActivity(
                context, REQUEST_SHOW,
                Intent(context, com.example.thesuzettetime.ui.MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerMillis, show), alarmIntent(context, snooze))
            true
        } catch (e: SecurityException) {
            false // exact alarms not allowed: the settings screen asks the user
        }
    }

    private fun alarmIntent(context: Context, snooze: Boolean): PendingIntent =
        PendingIntent.getBroadcast(
            context, REQUEST_CODE,
            Intent(context, AlarmReceiver::class.java).setAction(ACTION_ALARM).putExtra(EXTRA_SNOOZE, snooze),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
