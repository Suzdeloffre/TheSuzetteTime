package com.example.suzettereveil.radio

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
import android.os.PowerManager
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
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.suzettereveil.R
import com.example.suzettereveil.alarm.AlarmScheduler
import com.example.suzettereveil.data.CalendarReader
import com.example.suzettereveil.data.LifeQuestClient
import com.example.suzettereveil.data.TodoTodayReader
import com.example.suzettereveil.data.WakeDataLoader
import com.example.suzettereveil.data.WeatherClient
import com.example.suzettereveil.settings.settingsRepository
import com.example.suzettereveil.ui.WakeActivity
import com.example.suzettereveil.wake.WakeOutput
import com.example.suzettereveil.wake.WakeSequence
import com.example.suzettereveil.work.LifeQuestPrefetchWorker
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Hosts the ExoPlayer and its MediaSession. The alarm sound first, then the spoken broadcast.
 * Controlled by intents (wake, relight, toggle, stop, snooze) and, from the wake screen, by a MediaController.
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

    /**
     * Keeps the CPU awake from the alarm to the end of the voice. Without it, once the alarm sound stopped, a locked
     * phone could fall asleep while the voice was being rendered (several seconds on the 32-bit Galaxy A13), A-219.
     */
    private var cpuLock: PowerManager.WakeLock? = null

    private fun holdCpu(minutes: Int) {
        val lock = cpuLock ?: getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "suzettereveil:wake").also { it.setReferenceCounted(false); cpuLock = it }
        lock.acquire(minutes * 60_000L)
    }

    private fun releaseCpu() { cpuLock?.takeIf { it.isHeld }?.release() }

    /** Agenda, tasks and weather, collected while the alarm sound plays (never before it). */
    private var content: Deferred<WakeContent>? = null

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
        // Same voice as the journal's radio (Piper siwis, offline); the phone's own voice if the model fails.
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
            if (customCommand.customAction == CUSTOM_STOP) { wake?.stop(); stopAll() }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action != null && action.startsWith(PREFIX)) {
            ensureForeground()
            when (action) {
                ACTION_START_WAKE -> startWake()
                // "Rallumer le réveil": the spoken broadcast again, without the alarm sound.
                ACTION_START_WAKE_RADIO -> { holdCpu(VOICE_MINUTES); openWakeSession(); collectContent(); startSpeech() }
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

    /** Tapping the media notification opens the wake-up screen (Pause / Rappel / Arrêter). */
    private fun openWakeSession() { session?.setSessionActivity(wakeScreenIntent()) }

    /** The alarm presents itself as a full-screen screen (also over the lock screen), with Pause and Arrêter. */
    private fun ensureForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(WAKE_CHANNEL_ID, "Réveil", NotificationManager.IMPORTANCE_HIGH))
        val builder = NotificationCompat.Builder(this, WAKE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle("Suzette Réveil")
            .setContentText("Le réveil sonne.")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(wakeScreenIntent())
            .addAction(0, "Pause", servicePendingIntent(ACTION_TOGGLE, 1))
            .addAction(0, "Rappel ${AlarmScheduler.SNOOZE_MINUTES} min", servicePendingIntent(ACTION_SNOOZE, 3))
            .addAction(0, "Arrêter", servicePendingIntent(ACTION_STOP, 2))
        if (Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()) builder.setFullScreenIntent(wakeScreenIntent(), true)
        startForeground(NOTIFICATION_ID, builder.build())
    }

    /** Starts to collect the data in the background. It never delays the alarm sound. */
    private fun collectContent() {
        content?.cancel()
        content = scope.async(Dispatchers.IO) {
            val loader = WakeDataLoader(
                LifeQuestClient(cache = LifeQuestPrefetchWorker.cache(this@RadioService)),
                WeatherClient(),
                phoneEvents = { CalendarReader(this@RadioService).readToday() },
                phoneTasks = { TodoTodayReader(this@RadioService).readTop(it) },
            )
            loader.load(settingsRepository().current())
        }
    }

    private fun startWake() {
        holdCpu(60 + VOICE_MINUTES) // music lasts at most 60 min (settings bounds); refined below
        openWakeSession()
        scope.launch {
            val s = settingsRepository().current()
            holdCpu(s.musicMinutes + VOICE_MINUTES)
            alarmSound = s.alarmSound
            wake = WakeSequence(this@RadioService, s.musicMinutes, System::currentTimeMillis).also { it.start() }
            handler.removeCallbacks(ticker)
            handler.post(ticker)
        }
        // Parallel to the sound: by the time the sound is over, the content is ready.
        collectContent()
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
        player.clearMediaItems() // the ringtone must not stay in front of the voice (A-218)
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.volume = 1f
    }

    override fun startRadio() = startSpeech()

    // --- Spoken broadcast -------------------------------------------------------------------------

    private fun startSpeech() {
        radioJob?.cancel()
        radioJob = scope.launch {
            player.setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true
            )
            val settings = settingsRepository().current()
            if (content == null) collectContent()
            val pending = content!!
            // The greeting needs no data: it is read at once; the rest follows when the data is there.
            WakeRadioLoader(player) { item -> speech.synthesize(item.id, item.localText)?.let { Uri.fromFile(it) } }
                .start(this, WakePlaylist.greeting()) { WakePlaylist.rest(pending.await(), settings) }
        }
    }

    private fun stopAll() {
        handler.removeCallbacks(ticker)
        radioJob?.cancel()
        content?.cancel()
        content = null
        player.stop()
        releaseCpu()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        scope.cancel()
        releaseCpu()
        speech.shutdown()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    companion object {
        private const val PREFIX = "com.example.suzettereveil.radio."
        const val ACTION_START_WAKE = PREFIX + "START_WAKE"
        const val ACTION_STOP = PREFIX + "STOP"
        const val ACTION_SNOOZE = PREFIX + "SNOOZE"
        const val ACTION_START_WAKE_RADIO = PREFIX + "START_WAKE_RADIO"
        const val ACTION_TOGGLE = PREFIX + "TOGGLE"
        private const val CUSTOM_STOP = PREFIX + "CUSTOM_STOP"
        private const val WAKE_CHANNEL_ID = "wake"
        private const val CHANNEL_ID = "radio"
        private const val NOTIFICATION_ID = 42
        /** Upper bound for rendering and reading the voice; the lock is released earlier by "Arrêter". */
        private const val VOICE_MINUTES = 15

        private fun send(context: Context, action: String) =
            ContextCompat.startForegroundService(context, Intent(context, RadioService::class.java).setAction(action))

        fun startWake(context: Context) = send(context, ACTION_START_WAKE)
        /** "Rallumer le réveil": relaunches the spoken broadcast of the day, without the alarm sound. */
        fun startWakeRadio(context: Context) = send(context, ACTION_START_WAKE_RADIO)
        fun stop(context: Context) = send(context, ACTION_STOP)
        fun snooze(context: Context) = send(context, ACTION_SNOOZE)
    }
}
