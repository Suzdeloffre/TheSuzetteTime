package com.example.thesuzettetime.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.runBlocking

/** Re-registers the wake-up and letter alarms after a reboot, an update, or a time or time zone change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val settings = runBlocking { context.settingsRepository().current() }
        AlarmScheduler.schedule(context, settings)
    }
}
