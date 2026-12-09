package com.example.thesuzettetime.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.thesuzettetime.radio.RadioService
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.runBlocking

/**
 * Wake-up alarm: starts the wake-up broadcast (music, then greeting, weather, agenda, tasks, horoscope) when wake
 * mode is on, and schedules the next alarms. It no longer posts the letter: that is the 10 o'clock alarm's job
 * ([LetterAlarmReceiver]). The settings screen's "Essai" button sends an intent without action: it still shows the
 * envelope when wake mode is off.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val settings = runBlocking { context.settingsRepository().current() }
        if (settings.wakeMode) RadioService.startWake(context)
        else if (intent.action == null) EnvelopeNotification.post(context, wake = false) // manual test only
        // A snooze alarm replaces the daily one in AlarmManager: always restore the next regular alarms.
        AlarmScheduler.schedule(context, settings)
    }
}
