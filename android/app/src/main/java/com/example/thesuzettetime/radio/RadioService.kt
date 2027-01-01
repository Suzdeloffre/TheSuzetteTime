package com.example.thesuzettetime.radio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.thesuzettetime.R
import com.example.thesuzettetime.edition.EditionEvents
import com.example.thesuzettetime.edition.EditionOrigin
import com.example.thesuzettetime.edition.EditionSources
import com.example.thesuzettetime.settings.settingsRepository
import com.example.thesuzettetime.ui.radioUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hosts the ExoPlayer and its MediaSession. Plays the journal radio, or a single audio file (the weekly horoscope).
 * Controlled by intents (start, play a file, toggle, stop) and, from the UI, by a MediaController.
 */
class RadioService : MediaSessionService() {

    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var speech: SpeechRenderer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var radioJob: Job? = null
    /** Date of the edition in the queue; null for a single file or an empty queue. */
    private var queuedDate: String? = null

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        session = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .setCustomLayout(ImmutableList.of(stopButton()))
            .build()
        // Same voice as the server's radio (Piper, offline); the phone's own voice if the model is missing or fails.
        speech = FallbackSpeech(
            PiperSpeech(cacheDir, { SherpaVoice.load(this) }, { settingsRepository().current() }),
            LocalSpeech(this),
        )
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) scope.launch { dropOutdated() }
            }
        })
        scope.launch { EditionEvents.version.collect { dropOutdated() } }
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setNotificationId(NOTIFICATION_ID).setChannelId(CHANNEL_ID).setChannelName(R.string.app_name).build()
        )
    }

    /**
     * A radio left paused must not come back once a newer edition is on the phone: the notification, the letter and
     * the computer (KDE Connect) would all resume yesterday's. Nothing is cut while it plays.
     */
    private suspend fun dropOutdated() {
        val queued = queuedDate ?: return
        if (player.playWhenReady) return
        val latest = EditionSources.get(this).loadLocal()
        if (latest.origin != EditionOrigin.CACHE || latest.edition.date <= queued) return
        // Things may have changed while the edition was being read.
        if (queuedDate == queued && !player.playWhenReady) stopAll()
    }

    private fun stopButton(): CommandButton =
        CommandButton.Builder(CommandButton.ICON_STOP)
            .setDisplayName("Arrêter")
            .setSessionCommand(SessionCommand(CUSTOM_STOP, Bundle.EMPTY))
            .build()

    /** Lets the notification and the lock screen controllers use the "Arrêter" button. */
    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(CUSTOM_STOP, Bundle.EMPTY)).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(commands).build()
        }

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == CUSTOM_STOP) stopAll()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action != null && action.startsWith(PREFIX)) {
            ensureForeground()
            when (action) {
                // Without the extra it is "Écouter" (or the "Radio" tab): always the phone.
                ACTION_START_RADIO ->
                    if (intent.getStringExtra(EXTRA_OUTPUT) == OUTPUT_LOCAL) startRadio(autoPlay = true, at = position(intent))
                    else playOnPhone()
                ACTION_PLAY_FILE -> playFile(intent.getStringExtra(EXTRA_URI), intent.getStringExtra(EXTRA_TITLE))
                ACTION_TOGGLE -> if (player.playWhenReady) player.pause() else player.play()
                ACTION_STOP -> stopAll()
            }
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    /** Plays on the phone, whatever the default output, and stops the speaker if something is on it. */
    private fun playOnPhone() {
        scope.launch {
            if (settingsRepository().current().speakerConfigured) RadioOutputs.router(this@RadioService).playHere(localRadio)
            else startRadio(autoPlay = true)
        }
    }

    private val localRadio = object : LocalRadio {
        override val loaded: Boolean
            get() = radioUiState(
                player.mediaItemCount, player.playbackState, player.currentMediaItem?.mediaId, null, player.playWhenReady, 1f,
            ).loaded
        override val playing: Boolean get() = loaded && player.playWhenReady
        override fun position(): RadioPosition? =
            RadioController(player).currentTitle?.let { RadioPosition(it, player.currentPosition / 1000.0) }
        override fun start(at: RadioPosition?) = startRadio(autoPlay = true, at = at)
        override fun toggle() = RadioController(player).toggle()
        override fun silence() {
            radioJob?.cancel()
            player.stop()
        }
    }

    private fun position(intent: Intent): RadioPosition? =
        intent.getStringExtra(EXTRA_TITLE)?.let { RadioPosition(it, intent.getDoubleExtra(EXTRA_SECONDS, 0.0)) }

    private fun ensureForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Radio", NotificationManager.IMPORTANCE_LOW))
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_envelope)
            .setContentTitle("The Suzette Time")
            .setContentText("La radio démarre…")
            .setOngoing(true)
        startForeground(NOTIFICATION_ID, builder.build())
    }

    /** Plays one audio file (weekly horoscope) in place of the radio queue. */
    private fun playFile(uri: String?, title: String?) {
        if (uri.isNullOrBlank()) return
        radioJob?.cancel()
        queuedDate = null
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true
        )
        RadioController(player).load(
            listOf(
                MediaItem.Builder().setUri(Uri.parse(uri)).setMediaId(FILE_MEDIA_ID)
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(title ?: "Écoute").build()).build()
            ),
            autoPlay = true,
        )
    }

    // --- Radio ----------------------------------------------------------------------------------

    private fun startRadio(autoPlay: Boolean, at: RadioPosition? = null) {
        radioJob?.cancel()
        radioJob = scope.launch {
            player.setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true
            )
            val edition = EditionSources.get(this@RadioService).loadToday().edition
            val built = withContext(Dispatchers.IO) { RadioPlaylist.build(edition) }
            // The first sections must come first: render the leading local ones before starting.
            val items = renderLeading(built)
            queuedDate = edition.date
            // Server sections start at once; sections without audio are rendered in the background and inserted when ready.
            RadioLoader(player) { item -> speech.synthesize(item.id, item.localText!!)?.let { Uri.fromFile(it) } }
                .start(this, items, autoPlay, at)
        }
    }

    /** Replaces the local sections at the very start of [items] by their rendered audio (dropped if rendering fails). */
    private suspend fun renderLeading(items: List<RadioItem>): List<RadioItem> {
        val lead = items.takeWhile { it.isLocalSpeech }
        if (lead.isEmpty()) return items
        val rendered = lead.mapNotNull { item ->
            val uri = withContext(Dispatchers.IO) {
                try { speech.synthesize(item.id, item.localText!!) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
            }
            uri?.let { RadioItem(item.id, item.title, Uri.fromFile(it).toString(), null) }
        }
        return rendered + items.drop(lead.size)
    }

    private fun stopAll() {
        radioJob?.cancel()
        queuedDate = null
        player.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        speech.shutdown()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    companion object {
        private const val PREFIX = "com.example.thesuzettetime.radio."
        const val ACTION_START_RADIO = PREFIX + "START_RADIO"
        const val ACTION_PLAY_FILE = PREFIX + "PLAY_FILE"
        const val ACTION_STOP = PREFIX + "STOP"
        const val ACTION_TOGGLE = PREFIX + "TOGGLE"
        const val FILE_MEDIA_ID = "file"
        const val EXTRA_URI = "uri"
        const val EXTRA_TITLE = "title"
        const val EXTRA_SECONDS = "seconds"
        /** [OUTPUT_LOCAL]: the router asks for the phone and has handled the speaker. Absent: phone, speaker stopped. */
        const val EXTRA_OUTPUT = "output"
        const val OUTPUT_LOCAL = "local"
        private const val CUSTOM_STOP = PREFIX + "CUSTOM_STOP"
        private const val CHANNEL_ID = "radio"
        private const val NOTIFICATION_ID = 42

        private fun send(context: Context, intent: Intent) = ContextCompat.startForegroundService(context, intent)

        fun startRadio(context: Context) = send(context, Intent(context, RadioService::class.java).setAction(ACTION_START_RADIO))

        /** Plays the radio on the phone, from [at] when it comes from the speaker. */
        fun startLocal(context: Context, at: RadioPosition?) = send(
            context,
            Intent(context, RadioService::class.java).setAction(ACTION_START_RADIO).putExtra(EXTRA_OUTPUT, OUTPUT_LOCAL)
                .apply { at?.let { putExtra(EXTRA_TITLE, it.title).putExtra(EXTRA_SECONDS, it.seconds) } },
        )

        /** Plays one audio file [uri] (file:// or http) with the radio player, titled [title]. */
        fun playFile(context: Context, uri: String, title: String) = send(
            context,
            Intent(context, RadioService::class.java).setAction(ACTION_PLAY_FILE).putExtra(EXTRA_URI, uri).putExtra(EXTRA_TITLE, title),
        )

        fun stop(context: Context) = send(context, Intent(context, RadioService::class.java).setAction(ACTION_STOP))
    }
}
