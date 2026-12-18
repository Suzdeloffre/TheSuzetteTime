package com.example.suzettereveil.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.suzettereveil.settings.settingsRepository
import kotlinx.coroutines.runBlocking

/** Re-registers the wake-up alarm after a reboot, an update, or a time or time zone change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val settings = runBlocking { context.settingsRepository().current() }
        AlarmScheduler.schedule(context, settings)
    }
}
