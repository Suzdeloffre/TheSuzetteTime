package com.example.thesuzettetime.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.thesuzettetime.edition.EditionSources
import com.example.thesuzettetime.radio.RadioController
import com.example.thesuzettetime.radio.RadioService
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository

/** Opened by the envelope notification (or its full-screen intent in wake mode). */
class LetterActivity : ComponentActivity() {

    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var radioState by mutableStateOf(RadioUiState())
    private var controller: RadioController? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    private fun refresh() {
        val c = controller ?: return
        radioState = RadioUiState(c.currentTitle, c.isPlaying, c.speed)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wake = intent.getBooleanExtra(EXTRA_WAKE, false)
        val source = EditionSources.get(this)
        // Local read only (demo, cache or fallback): the download is done by the worker and the radio.
        val opened = kotlinx.coroutines.runBlocking { source.loadLocal().edition }
        source.markRead(opened.date)
        setContent {
            val settings by produceState(Settings()) { settingsRepository().settings.collect { value = it } }
            // The letter may open before the download ends (empty fallback edition): follow the downloads.
            val edition by rememberTodayEdition(opened)
            androidx.compose.runtime.LaunchedEffect(settings.serverUrl, edition.date) {
                com.example.thesuzettetime.edition.EditionDownloadScheduler.downloadNowIfMissing(this@LetterActivity, settings, edition.date)
                if (edition.date != opened.date) EditionSources.get(this@LetterActivity).markRead(edition.date)
            }
            SuzetteTheme {
                LetterScreen(
                    edition = edition,
                    maxArticles = settings.articleCount,
                    radioEnabled = settings.radioEnabled || wake,
                    wakeMode = wake,
                    // In wake mode the service already runs the sequence: music, then radio.
                    onStartRadio = { if (!wake) RadioService.startRadio(this) },
                    radio = radioState,
                    onToggle = { controller?.toggle() },
                    onNext = { controller?.next() },
                    onSpeed = { controller?.let { it.setSpeed(if (it.speed < 1.25f) 1.25f else if (it.speed < 1.5f) 1.5f else 1f) } },
                    onWakeStop = { RadioService.stop(this); finish() },
                    onWakeSnooze = { RadioService.snooze(this); finish() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, RadioService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val mc = runCatching { future.get() }.getOrNull() ?: return@addListener
            mc.addListener(listener)
            controller = RadioController(mc)
            refresh()
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        super.onStop()
    }

    companion object {
        const val EXTRA_WAKE = "wake"
        fun intent(context: Context, wake: Boolean): Intent =
            Intent(context, LetterActivity::class.java)
                .putExtra(EXTRA_WAKE, wake)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
