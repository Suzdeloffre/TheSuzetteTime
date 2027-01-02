package com.example.thesuzettetime.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.thesuzettetime.edition.EditionDownloadScheduler
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Letter alarm (10:00 by default): posts the "letter" notification, then hands the download of the latest revision of
 * today's edition to WorkManager. The letter shows the cached edition and follows the download.
 */
class LetterAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync() // null when called directly (tests)
        CoroutineScope(Dispatchers.IO).launch {
            try { handle(context) } finally { pending?.finish() }
        }
    }

    companion object {
        suspend fun handle(context: Context) {
            val settings = context.settingsRepository().current()
            // Next day first: a failure below must not lose the following letters.
            AlarmScheduler.scheduleLetter(context, settings, java.time.ZonedDateTime.now().plusMinutes(1)) // not the same minute again
            if (!settings.letterEnabled) return
            // Before any network access: Android may stop this receiver while a slow download blocks it.
            EnvelopeNotification.post(context)
            runCatching { EditionDownloadScheduler.downloadNow(context, settings) }
        }
    }
}
