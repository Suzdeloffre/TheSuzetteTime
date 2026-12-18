package com.example.thesuzettetime.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.thesuzettetime.settings.Settings
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

/** Computes and registers the next "letter" (10 o'clock journal) alarm. */
object AlarmScheduler {

    private const val LEGACY_ACTION_ALARM = "com.example.thesuzettetime.ACTION_ALARM"
    private const val LEGACY_WAKE_RECEIVER = "com.example.thesuzettetime.alarm.AlarmReceiver"
    private const val LEGACY_REQUEST_WAKE = 100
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

    fun canScheduleExact(context: Context): Boolean =
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Next "letter" (10 o'clock journal) trigger: every day at the letter time, null when the letter is off. */
    fun nextLetterTrigger(now: ZonedDateTime, s: Settings): ZonedDateTime? =
        if (s.letterEnabled) nextTrigger(now, s.letterHour, s.letterMinute, DayOfWeek.values().toSet()) else null

    /**
     * Registers the letter alarm (the only alarm of this app since V3: the wake-up is the "Suzette Réveil" app),
     * and cancels the wake-up alarm that an older version of this app may have registered.
     */
    fun schedule(context: Context, settings: Settings, now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())): ZonedDateTime? {
        cancelLegacyWakeAlarm(context)
        return scheduleLetter(context, settings, now)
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

    /** Same request code, action and component as the V1/V2 wake-up alarm, whose receiver no longer exists. */
    private fun cancelLegacyWakeAlarm(context: Context) {
        val old = PendingIntent.getBroadcast(
            context, LEGACY_REQUEST_WAKE,
            Intent().setComponent(ComponentName(context, LEGACY_WAKE_RECEIVER)).setAction(LEGACY_ACTION_ALARM).putExtra("snooze", false),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        )
        if (old != null) {
            context.getSystemService(AlarmManager::class.java).cancel(old)
            old.cancel()
        }
    }
}
