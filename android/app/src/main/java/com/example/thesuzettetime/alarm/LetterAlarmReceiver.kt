package com.example.thesuzettetime.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.thesuzettetime.edition.EditionDownloadWorker
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Letter alarm (10:00 by default): downloads the latest revision of today's edition, then posts the "letter"
 * notification. The notification is posted even if the download fails or times out (the cached edition is used).
 */
class LetterAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync() // null when called directly (tests)
        CoroutineScope(Dispatchers.IO).launch {
            try { handle(context) } finally { pending?.finish() }
        }
    }

    companion object {
        const val DOWNLOAD_TIMEOUT_MS = 20_000L

        suspend fun handle(context: Context) {
            val settings = context.settingsRepository().current()
            // Next day first: a failure below must not lose the following letters.
            AlarmScheduler.scheduleLetter(context, settings, java.time.ZonedDateTime.now().plusMinutes(1)) // not the same minute again
            if (!settings.letterEnabled) return
            if (settings.serverUrl.isNotBlank()) {
                runCatching {
                    withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) { EditionDownloadWorker.repositoryFactory(context).download(settings) }
                }
            }
            EnvelopeNotification.post(context, wake = false)
        }
    }
}
