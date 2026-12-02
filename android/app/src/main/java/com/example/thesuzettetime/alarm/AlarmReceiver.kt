package com.example.thesuzettetime.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.thesuzettetime.radio.RadioService
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.runBlocking

/** Fires at the set time: posts the envelope, starts the wake sequence if enabled, schedules the next alarm. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val settings = runBlocking { context.settingsRepository().current() }
        EnvelopeNotification.post(context, wake = settings.wakeMode)
        if (settings.wakeMode) RadioService.startWake(context)
        // A snooze alarm replaces the daily one in AlarmManager: always restore the next regular alarm.
        AlarmScheduler.schedule(context, settings)
    }
}
