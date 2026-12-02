package com.example.thesuzettetime.radio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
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
import androidx.media3.session.DefaultMediaNotificationProvider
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
    private lateinit var speech: LocalSpeech
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var wake: WakeSequence? = null
    private var radioJob: Job? = null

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
        session = MediaSession.Builder(this, player).build()
        speech = LocalSpeech(this)
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setNotificationId(NOTIFICATION_ID).setChannelId(CHANNEL_ID).setChannelName(R.string.app_name).build()
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action != null && action.startsWith(PREFIX)) {
            ensureForeground()
            when (action) {
                ACTION_START_RADIO -> startRadio(autoPlay = true)
                ACTION_START_WAKE -> startWake()
                ACTION_STOP -> { wake?.stop(); stopAll() }
                ACTION_SNOOZE -> { wake?.snooze(); AlarmScheduler.snooze(this); stopAll() }
            }
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun ensureForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Radio", NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_envelope)
            .setContentTitle("The Suzette Time")
            .setContentText("La radio démarre…")
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, n)
    }

    private fun startWake() {
        scope.launch {
            val s = settingsRepository().current()
            wake = WakeSequence(this@RadioService, s.musicMinutes, System::currentTimeMillis).also { it.start() }
            handler.removeCallbacks(ticker)
            handler.post(ticker)
        }
    }

    // --- WakeOutput -----------------------------------------------------------------------------

    override fun startMusic() {
        val uri: Uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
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

    override fun startRadio() = startRadio(autoPlay = true)

    // --- Radio ----------------------------------------------------------------------------------

    private fun startRadio(autoPlay: Boolean) {
        radioJob?.cancel()
        radioJob = scope.launch {
            player.setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true
            )
            val items = withContext(Dispatchers.IO) {
                val edition = EditionSources.get(this@RadioService).loadToday().edition
                val events = runCatching { CalendarReader(this@RadioService).readToday() }.getOrDefault(emptyList())
                val tasks = runCatching { TodoTodayReader(this@RadioService).readTop(3) }.getOrDefault(emptyList())
                RadioPlaylist.build(edition, events, tasks)
            }
            val mediaItems = items.mapNotNull { item ->
                val uri = if (item.isLocalSpeech) {
                    speech.synthesize(item.id, item.localText!!)?.let { Uri.fromFile(it) }
                } else Uri.parse(item.audioUri)
                uri?.let {
                    MediaItem.Builder().setUri(it).setMediaId(item.id)
                        .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build()).build()
                }
            }
            RadioController(player).load(mediaItems, autoPlay)
        }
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
        private const val CHANNEL_ID = "radio"
        private const val NOTIFICATION_ID = 42

        private fun send(context: Context, action: String) =
            ContextCompat.startForegroundService(context, Intent(context, RadioService::class.java).setAction(action))

        fun startRadio(context: Context) = send(context, ACTION_START_RADIO)
        fun startWake(context: Context) = send(context, ACTION_START_WAKE)
        fun stop(context: Context) = send(context, ACTION_STOP)
        fun snooze(context: Context) = send(context, ACTION_SNOOZE)
    }
}
