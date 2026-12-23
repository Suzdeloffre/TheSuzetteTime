package com.example.suzettereveil.radio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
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
import com.example.suzettereveil.wake.Fades
import com.example.suzettereveil.wake.WakeOutput
import com.example.suzettereveil.wake.WakeSequence
import com.example.suzettereveil.work.LifeQuestPrefetchWorker
import com.example.suzettereveil.work.WakePreparation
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
import kotlinx.coroutines.withContext

/**
 * Hosts two ExoPlayers (alarm sound and voice, so that they can cross-fade) and the MediaSession, which follows
 * the one being heard. The service stays in the foreground from the alarm to "Arrêter", to the end of the voice
 * or to the maximum delay.
 * Controlled by intents (wake, relight, toggle, stop, snooze) and, from the wake screen, by a MediaController.
 */
class RadioService : MediaSessionService(), WakeOutput {

    internal var session: MediaSession? = null
        private set
    /** The voice. */
    private lateinit var player: ExoPlayer
    /** The alarm sound, on the alarm volume and without audio focus, so that the voice can start over it. */
    private lateinit var music: ExoPlayer
    private lateinit var speech: SpeechRenderer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var wake: WakeSequence? = null
    private var radioJob: Job? = null
    private var startJob: Job? = null
    /** True from the alarm until everything is stopped: the wake-up notification stays in the foreground. */
    private var active = false
    private var stopping = false
    private var prepared: List<PreparedSection>? = null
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
            tick()
            if (active) handler.postDelayed(this, TICK_MS)
        }
    }

    private val deadline = Runnable { stopAll() }

    private val voiceFocus: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(
            android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        .build()

    private fun tick() {
        val sequence = wake
        if (sequence != null) {
            if (sequence.state == WakeSequence.State.WAITING_VOICE && player.isPlaying) {
                session?.player = player
                sequence.voiceStarted()
            }
            // Paused during the crossfade: the music must not go on alone.
            if (sequence.state == WakeSequence.State.CROSSFADE && !player.playWhenReady) sequence.endCrossfade()
            sequence.tick()
        }
        val fading = sequence?.state == WakeSequence.State.CROSSFADE
        val voiceOver = radioJob?.isCompleted == true && player.mediaItemCount > 0 && player.playbackState == Player.STATE_ENDED
        if (voiceOver && !fading) stopAll()
    }

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            // Alarm volume, like the music: with the media volume at zero the voice was inaudible. Media3 only
            // manages the audio focus for media and game usages, so it is requested by hand (voiceFocus).
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_ALARM).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                false,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        music = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_ALARM).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                false,
            )
            .build()
        session = MediaSession.Builder(this, player)
            // Unique per instance: a new service can be created before the previous one is destroyed.
            .setId("wake-" + System.identityHashCode(this))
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
                .setNotificationId(MEDIA_NOTIFICATION_ID).setChannelId(CHANNEL_ID).setChannelName(R.string.app_name).build()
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
            if (customCommand.customAction == CUSTOM_STOP) fadeOutAndStop()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /**
     * Media3 1.5.1 stops the foreground as soon as its player has nothing to play (between the alarm sound and the
     * voice, or while the voice is being made): the process was then frozen and the voice never came (23/12/2026).
     * During the wake-up, our own notification stays and Media3 does not touch the foreground.
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (!active) super.onUpdateNotification(session, startInForegroundRequired)
    }

    /** Swiping the app away from the recent apps does not silence a ringing alarm. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!active) super.onTaskRemoved(rootIntent)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action != null && action.startsWith(PREFIX)) {
            ensureForeground()
            when (action) {
                ACTION_START_WAKE -> startWake(intent.getLongExtra(EXTRA_TRIGGER, 0L))
                // "Rallumer le réveil": the spoken broadcast again, without the alarm sound.
                ACTION_START_WAKE_RADIO -> startVoiceOnly()
                ACTION_TOGGLE -> session?.player?.let { if (it.playWhenReady) it.pause() else it.play() }
                ACTION_STOP -> fadeOutAndStop()
                ACTION_SNOOZE -> { AlarmScheduler.snooze(this); fadeOutAndStop() }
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

    private fun abandonVoiceFocus() {
        getSystemService(AudioManager::class.java).abandonAudioFocusRequest(voiceFocus)
    }

    /** Leaves whatever was playing, before a new start. */
    private fun reset() {
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(deadline)
        startJob?.cancel()
        radioJob?.cancel()
        radioJob = null
        content?.cancel()
        content = null
        wake = null
        prepared = null
        stopping = false
        stopMusic()
        player.stop()
        player.clearMediaItems()
        player.volume = 1f
        abandonVoiceFocus()
    }

    private fun startTicking(maxMs: Long) {
        handler.post(ticker)
        handler.postDelayed(deadline, maxMs)
    }

    private fun startWake(trigger: Long) {
        reset()
        active = true
        holdCpu(60 + VOICE_MINUTES) // music lasts at most 60 min (settings bounds); refined below
        openWakeSession()
        session?.player = music
        WakePreparation.stopWork(this) // too late to prepare: the live voice must not wait behind it
        startJob = scope.launch {
            val s = settingsRepository().current()
            holdCpu(s.musicSeconds / 60 + 1 + VOICE_MINUTES)
            alarmSound = s.alarmSound
            prepared = withContext(Dispatchers.IO) { PreparedWakeStore.of(cacheDir).find(trigger, s) }
            // Not prepared: the data is collected while the sound plays, so that it never delays it.
            if (prepared == null) collectContent()
            wake = WakeSequence(
                this@RadioService, s.musicSeconds, System::currentTimeMillis, crossfadeMs = Fades.CROSSFADE_MS,
            ).also { it.start() }
            startTicking((s.musicSeconds + VOICE_MINUTES * 60) * 1000L)
        }
    }

    /** "Rallumer le réveil": the spoken broadcast again, without the alarm sound. */
    private fun startVoiceOnly() {
        reset()
        active = true
        holdCpu(VOICE_MINUTES)
        openWakeSession()
        collectContent()
        startSpeech()
        startTicking(VOICE_MINUTES * 60_000L)
    }

    // --- WakeOutput -----------------------------------------------------------------------------

    override fun startMusic() {
        val uri: Uri = alarmSound?.let { Uri.parse(it) }
            ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        music.repeatMode = Player.REPEAT_MODE_ONE
        music.setMediaItem(MediaItem.Builder().setUri(uri).setMediaMetadata(MediaMetadata.Builder().setTitle("Réveil").build()).build())
        music.prepare()
        music.playWhenReady = true
    }

    override fun setMusicVolume(volume: Float) { music.volume = volume }

    override fun setVoiceVolume(volume: Float) { player.volume = volume }

    override fun stopMusic() {
        music.stop()
        music.clearMediaItems()
        music.volume = 1f
    }

    override fun startRadio() = startSpeech()

    // --- Spoken broadcast -------------------------------------------------------------------------

    private fun startSpeech() {
        radioJob?.cancel()
        // Other sounds step aside while the voice speaks. The alarm plays even if this is refused.
        getSystemService(AudioManager::class.java).requestAudioFocus(voiceFocus)
        // Over the music, the voice waits silently for the crossfade; alone, it is heard at once.
        if (music.mediaItemCount > 0) player.volume = 0f
        else { player.volume = 1f; session?.player = player }
        radioJob = scope.launch {
            val ready = prepared
            val loader = WakeRadioLoader(player) { item ->
                val file = ready?.firstOrNull { it.item.id == item.id }?.file ?: speech.synthesize(item.id, item.localText)
                file?.let { Uri.fromFile(it) }
            }
            if (ready != null) {
                loader.start(this, ready.first().item) { ready.drop(1).map { it.item } }
            } else {
                val settings = settingsRepository().current()
                if (content == null) collectContent()
                val pending = content!!
                // The greeting needs no data: it is read at once; the rest follows when the data is there.
                loader.start(this, WakePlaylist.greeting()) { WakePlaylist.rest(pending.await(), settings) }
            }
        }
    }

    /** "Arrêter" and "Rappel": a short fade when something is being heard, then everything stops. */
    private fun fadeOutAndStop() {
        if (stopping) return
        val playing = listOf(player, music).filter { it.isPlaying }
        if (playing.isEmpty()) { stopAll(); return }
        stopping = true
        handler.removeCallbacks(ticker)
        startJob?.cancel()
        val volumes = playing.map { it.volume }
        val start = SystemClock.uptimeMillis()
        handler.post(object : Runnable {
            override fun run() {
                if (!stopping) return
                val elapsed = SystemClock.uptimeMillis() - start
                playing.forEachIndexed { i, p -> p.volume = volumes[i] * Fades.out(elapsed, Fades.STOP_MS) }
                if (elapsed >= Fades.STOP_MS) stopAll() else handler.postDelayed(this, 50)
            }
        })
    }

    private fun stopAll() {
        wake?.stop()
        reset()
        active = false
        releaseCpu()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        active = false
        stopping = false
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        releaseCpu()
        speech.shutdown()
        abandonVoiceFocus()
        session?.release()
        player.release()
        music.release()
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
        /** Media3's own notification: a different id, so that it can never replace or cancel the wake-up one. */
        private const val MEDIA_NOTIFICATION_ID = 43
        private const val EXTRA_TRIGGER = "trigger"
        private const val TICK_MS = 100L
        /** Upper bound for rendering and reading the voice; the lock is released earlier by "Arrêter". */
        private const val VOICE_MINUTES = 15

        private fun send(context: Context, action: String) =
            ContextCompat.startForegroundService(context, Intent(context, RadioService::class.java).setAction(action))

        /** [trigger] is the planned time of a regular alarm: its prepared voice is used. 0 = synthesize live. */
        fun startWake(context: Context, trigger: Long = 0L) = ContextCompat.startForegroundService(
            context,
            Intent(context, RadioService::class.java).setAction(ACTION_START_WAKE).putExtra(EXTRA_TRIGGER, trigger),
        )
        /** "Rallumer le réveil": relaunches the spoken broadcast of the day, without the alarm sound. */
        fun startWakeRadio(context: Context) = send(context, ACTION_START_WAKE_RADIO)
        fun stop(context: Context) = send(context, ACTION_STOP)
        fun snooze(context: Context) = send(context, ACTION_SNOOZE)
    }
}
