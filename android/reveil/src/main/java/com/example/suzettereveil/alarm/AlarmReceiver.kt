package com.example.suzettereveil.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.suzettereveil.radio.RadioService
import com.example.suzettereveil.settings.settingsRepository
import kotlinx.coroutines.runBlocking

/**
 * Wake-up alarm: starts the wake-up broadcast (alarm sound, then greeting, weather, agenda, tasks, closing),
 * and schedules the next alarms. The settings screen's "Essai" button sends an intent without action: it rings
 * even when the alarm is off.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val settings = runBlocking { context.settingsRepository().current() }
        val manualTest = intent.action == null
        if (settings.enabled || manualTest) RadioService.startWake(context, intent.getLongExtra(AlarmScheduler.EXTRA_TRIGGER, 0L))
        // A snooze alarm replaces the daily one in AlarmManager: always restore the next regular alarm.
        AlarmScheduler.schedule(context, settings)
    }
}
