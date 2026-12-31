package com.example.thesuzettetime.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.thesuzettetime.edition.EditionSources
import com.example.thesuzettetime.radio.LocalRadio
import com.example.thesuzettetime.radio.RadioController
import com.example.thesuzettetime.radio.RadioOutput
import com.example.thesuzettetime.radio.RadioOutputs
import com.example.thesuzettetime.radio.RadioPosition
import com.example.thesuzettetime.radio.speakerConfigured
import com.example.thesuzettetime.radio.RadioService
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Opened by the envelope notification. */
class LetterActivity : ComponentActivity() {

    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var radioState by mutableStateOf(RadioUiState())
    private var controller: RadioController? = null
    private var mediaController: MediaController? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    private fun refresh() {
        val c = mediaController ?: return
        radioState = radioUiState(
            c.mediaItemCount, c.playbackState, c.currentMediaItem?.mediaId,
            c.currentMediaItem?.mediaMetadata?.title?.toString(), c.playWhenReady, c.playbackParameters.speed,
        )
    }

    private val localRadio = object : LocalRadio {
        override val loaded: Boolean get() = radioState.loaded
        override val playing: Boolean get() = radioState.playing
        override fun position(): RadioPosition? {
            val mc = mediaController ?: return null
            val title = mc.currentMediaItem?.mediaMetadata?.title?.toString() ?: return null
            return RadioPosition(title, mc.currentPosition / 1000.0)
        }
        override fun start(at: RadioPosition?) = RadioService.startLocal(this@LetterActivity, at)
        override fun toggle() {
            controller?.toggle()
        }
        override fun silence() {
            mediaController?.stop()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val source = EditionSources.get(this)
        // Local read only (demo, cache or fallback): the download is done by the worker and the radio.
        val opened = kotlinx.coroutines.runBlocking { source.loadLocal().edition }
        source.markRead(opened.date)
        setContent {
            val settings by produceState(Settings()) { settingsRepository().settings.collect { value = it } }
            // The letter may open before the download ends (empty fallback edition): follow the downloads.
            val edition by rememberTodayEdition(opened)
            LaunchedEffect(settings.serverUrl, edition.date) {
                com.example.thesuzettetime.edition.EditionDownloadScheduler.downloadNowIfMissing(this@LetterActivity, settings, edition.date)
                if (edition.date != opened.date) EditionSources.get(this@LetterActivity).markRead(edition.date)
            }
            val router = remember { RadioOutputs.router(this@LetterActivity) }
            val outputs by router.state.collectAsState()
            val speakerSet = settings.speakerConfigured
            // Light polling of the speaker, only while the letter is visible.
            LaunchedEffect(speakerSet) {
                if (speakerSet) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        router.refresh(radioState.playing)
                        delay(POLL_MS)
                    }
                }
            }
            val output = outputs.output(radioState.playing)
            val onSpeaker = speakerSet && output == RadioOutput.SPEAKER
            val shown = if (!onSpeaker) radioState else outputs.speaker.let { s ->
                RadioUiState(s?.title?.takeIf { it.isNotBlank() }, s?.playing == true, loaded = s?.active == true)
            }
            val owl: () -> Unit = { lifecycleScope.launch { router.owl(localRadio) } }
            SuzetteTheme {
                LetterScreen(
                    edition = edition,
                    maxArticles = settings.articleCount,
                    // Only the owl starts the radio (never the opening of the letter).
                    onStartRadio = { if (speakerSet) owl() else RadioService.startRadio(this) },
                    radio = shown,
                    onToggle = { if (speakerSet) owl() else controller?.toggle() },
                    onNext = { controller?.next() },
                    onSpeed = { controller?.let { it.setSpeed(if (it.speed < 1.25f) 1.25f else if (it.speed < 1.5f) 1.5f else 1f) } },
                    output = if (speakerSet) OutputUi(output, outputs.problem) else null,
                    onSwitchOutput = {
                        val other = if (output == RadioOutput.PHONE) RadioOutput.SPEAKER else RadioOutput.PHONE
                        lifecycleScope.launch { router.switchTo(other, localRadio) }
                    },
                    onPlayHere = { lifecycleScope.launch { router.playHere(localRadio) } },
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
            mediaController = mc
            controller = RadioController(mc)
            refresh()
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        mediaController = null
        super.onStop()
    }

    companion object {
        private const val POLL_MS = 3_000L

        fun intent(context: Context): Intent =
            Intent(context, LetterActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
