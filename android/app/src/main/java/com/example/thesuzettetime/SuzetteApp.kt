package com.example.thesuzettetime

import android.app.Application
import com.example.thesuzettetime.edition.EditionDownloadScheduler
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Plans the edition downloads at each process start (the plan is idempotent). */
class SuzetteApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { EditionDownloadScheduler.schedule(this@SuzetteApp, settingsRepository().current()) }
        }
    }
}
