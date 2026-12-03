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
        // Plug the network layer into the UI (reports from the server, profile sent after each save).
        com.example.thesuzettetime.ui.UiHooks.reportSource =
            com.example.thesuzettetime.network.ServerReportSource({ settingsRepository().current() })
        com.example.thesuzettetime.ui.UiHooks.onSettingsSaved =
            { ctx, s -> com.example.thesuzettetime.settings.ProfileSync.onSettingsSaved(ctx, s) }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { EditionDownloadScheduler.schedule(this@SuzetteApp, settingsRepository().current()) }
        }
    }
}
