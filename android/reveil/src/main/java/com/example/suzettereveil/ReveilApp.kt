package com.example.suzettereveil

import android.app.Application
import com.example.suzettereveil.alarm.AlarmScheduler
import com.example.suzettereveil.settings.settingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Registers the next alarm at each process start (idempotent). */
class ReveilApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { AlarmScheduler.schedule(this@ReveilApp, settingsRepository().current()) }
        }
    }
}
