package com.example.thesuzettetime.radio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import com.example.thesuzettetime.ui.WakeActivity
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.thesuzettetime.R
import com.example.thesuzettetime.alarm.AlarmScheduler
import com.example.thesuzettetime.data.CalendarReader
import com.example.thesuzettetime.data.TodoTodayReader
import com.example.thesuzettetime.edition.EditionSources
import com.example.thesuzettetime.settings.settingsRepository
import com.example.thesuzettetime.wake.WakeOutput
import com.example.thesuzettetime.wake.WakeSequence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hosts the ExoPlayer and its MediaSession. Plays the radio, and in wake mode the alarm music first.
 * Controlled by intents (start, wake, stop, snooze) and, from the UI, by a MediaController.
 */
class RadioService : MediaSessionService(), WakeOutput {

    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var speech: SpeechRenderer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var wake: WakeSequence? = null
    private var radioJob: Job? = null
    private var alarmSound: String? = null

    private val ticker = object : Runnable {
        override fun run() {
            wake?.tick()
            handler.postDelayed(this, 1000)
        }
    }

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
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setNotificationId(NOTIFICATION_ID).setChannelId(CHANNEL_ID).setChannelName(R.string.app_name).build()
        )
    }

    private fun stopButton(): CommandButton =
        CommandButton.Builder(CommandButton.ICON_STOP)
            .setDisplayName("Arrêter")
            .setSessionCommand(SessionCommand(CUSTOM_STOP, Bundle.EMPTY))
            .build()

    /** Lets the notification and the lock screen controllers use the "Arrêter" button of the wake-up alarm. */
    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(CUSTOM_STOP, Bundle.EMPTY)).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(commands).build()
        }

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == CUSTOM_STOP) { wake?.stop(); stopAll() }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action != null && action.startsWith(PREFIX)) {
            ensureForeground(wake = action == ACTION_START_WAKE || action == ACTION_START_WAKE_RADIO)
            when (action) {
                ACTION_START_RADIO -> startRadio(autoPlay = true, mode = RadioMode.fromExtra(intent.getStringExtra(RadioMode.EXTRA)))
                ACTION_START_WAKE -> startWake()
                // "Rallumer le réveil": the wake-up broadcast again (same queue as the alarm), without the music.
                ACTION_START_WAKE_RADIO -> { openWakeSession(); startRadio(autoPlay = true, mode = RadioMode.WAKE) }
                ACTION_TOGGLE -> if (player.playWhenReady) player.pause() else player.play()
                ACTION_STOP -> { wake?.stop(); stopAll() }
                ACTION_SNOOZE -> { wake?.snooze(); AlarmScheduler.snooze(this); stopAll() }
            }
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun wakeScreenIntent(): PendingIntent =
        PendingIntent.getActivity(
            this, 0, WakeActivity.intent(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun servicePendingIntent(action: String, code: Int): PendingIntent =
        PendingIntent.getService(
            this, code, Intent(this, RadioService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** Tapping the media notification opens the wake-up screen (Pause / Arrêter) while the wake-up radio runs. */
    private fun openWakeSession() { session?.setSessionActivity(wakeScreenIntent()) }

    private fun ensureForeground(wake: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Radio", NotificationManager.IMPORTANCE_LOW))
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_envelope)
            .setContentTitle("The Suzette Time")
            .setContentText("La radio démarre…")
            .setOngoing(true)
        if (wake) {
            // The alarm presents itself as a full-screen screen (also over the lock screen), with Pause and Arrêter.
            nm.createNotificationChannel(NotificationChannel(WAKE_CHANNEL_ID, "Réveil", NotificationManager.IMPORTANCE_HIGH))
            builder.setChannelId(WAKE_CHANNEL_ID)
                .setContentText("Le réveil sonne.")
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(wakeScreenIntent())
                .addAction(0, "Pause", servicePendingIntent(ACTION_TOGGLE, 1))
                .addAction(0, "Arrêter", servicePendingIntent(ACTION_STOP, 2))
            if (Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()) builder.setFullScreenIntent(wakeScreenIntent(), true)
        }
        startForeground(NOTIFICATION_ID, builder.build())
    }

    private fun startWake() {
        openWakeSession()
        scope.launch {
            val s = settingsRepository().current()
            alarmSound = s.alarmSound
            wake = WakeSequence(this@RadioService, s.musicMinutes, System::currentTimeMillis).also { it.start() }
            handler.removeCallbacks(ticker)
            handler.post(ticker)
        }
    }

    // --- WakeOutput -----------------------------------------------------------------------------

    override fun startMusic() {
        val uri: Uri = alarmSound?.let { Uri.parse(it) }
            ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_ALARM).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false
        )
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.setMediaItem(MediaItem.Builder().setUri(uri).setMediaMetadata(MediaMetadata.Builder().setTitle("Réveil").build()).build())
        player.prepare()
        player.playWhenReady = true
    }

    override fun setMusicVolume(volume: Float) { player.volume = volume }

    override fun stopMusic() {
        player.stop()
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.volume = 1f
    }

    // The wake sequence hands over to the wake-up broadcast (not the journal).
    override fun startRadio() = startRadio(autoPlay = true, mode = RadioMode.WAKE)

    // --- Radio ----------------------------------------------------------------------------------

    private fun startRadio(autoPlay: Boolean, mode: RadioMode) {
        radioJob?.cancel()
        radioJob = scope.launch {
            player.setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true
            )
            val settings = settingsRepository().current()
            val built = withContext(Dispatchers.IO) {
                val edition = EditionSources.get(this@RadioService).loadToday().edition
                // The journal never reads the agenda nor the tasks (V2); V1 editions keep reading them.
                val local = !(mode == RadioMode.JOURNAL && edition.wake != null)
                val events = if (local) runCatching { CalendarReader(this@RadioService).readToday() }.getOrDefault(emptyList()) else emptyList()
                // The wake-up advice looks beyond the top 3 (deadlines in the next days); the V1 broadcast reads 3.
                val tasks = if (!local) emptyList() else runCatching {
                    TodoTodayReader(this@RadioService).readTop(if (mode == RadioMode.WAKE && edition.wake != null) 10 else 3)
                }.getOrDefault(emptyList())
                RadioPlaylist.forMode(mode, edition, events, tasks, settings)
            }
            // The first sections must come first: render the leading local ones (the greeting) before starting.
            val items = renderLeading(built)
            // Server sections start at once; agenda and tasks are rendered in the background and inserted when ready.
            RadioLoader(player) { item -> speech.synthesize(item.id, item.localText!!)?.let { Uri.fromFile(it) } }
                .start(this, items, autoPlay)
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
        handler.removeCallbacks(ticker)
        radioJob?.cancel()
        player.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        scope.cancel()
        speech.shutdown()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    companion object {
        private const val PREFIX = "com.example.thesuzettetime.radio."
        const val ACTION_START_RADIO = PREFIX + "START_RADIO"
        const val ACTION_START_WAKE = PREFIX + "START_WAKE"
        const val ACTION_STOP = PREFIX + "STOP"
        const val ACTION_SNOOZE = PREFIX + "SNOOZE"
        const val ACTION_START_WAKE_RADIO = PREFIX + "START_WAKE_RADIO"
        const val ACTION_TOGGLE = PREFIX + "TOGGLE"
        private const val CUSTOM_STOP = PREFIX + "CUSTOM_STOP"
        private const val WAKE_CHANNEL_ID = "wake"
        private const val CHANNEL_ID = "radio"
        private const val NOTIFICATION_ID = 42

        private fun send(context: Context, action: String) =
            ContextCompat.startForegroundService(context, Intent(context, RadioService::class.java).setAction(action))

        fun startRadio(context: Context) = send(context, ACTION_START_RADIO)
        fun startWake(context: Context) = send(context, ACTION_START_WAKE)
        /** "Rallumer le réveil": relaunches the wake-up radio of the day (same queue as the alarm). */
        fun startWakeRadio(context: Context) = send(context, ACTION_START_WAKE_RADIO)
        fun stop(context: Context) = send(context, ACTION_STOP)
        fun snooze(context: Context) = send(context, ACTION_SNOOZE)
    }
}
