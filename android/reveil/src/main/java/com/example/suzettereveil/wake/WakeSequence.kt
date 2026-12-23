package com.example.suzettereveil.wake

/** What the wake sequence drives. Implemented by the service; faked in tests. */
interface WakeOutput {
    fun startMusic()
    fun setMusicVolume(volume: Float)
    fun stopMusic()
    fun startRadio()
    fun setVoiceVolume(volume: Float) {}
}

/** Volume curves of the fades. Pure functions of the elapsed time. */
object Fades {
    /** Music going down while the voice starts. */
    const val CROSSFADE_MS = 4_000L
    const val VOICE_IN_MS = 1_500L
    /** Short fade on "Arrêter" and "Rappel". */
    const val STOP_MS = 800L

    /** From 1 down to 0 over [durationMs]. */
    fun out(elapsedMs: Long, durationMs: Long): Float =
        if (durationMs <= 0) 0f else (1f - elapsedMs / durationMs.toFloat()).coerceIn(0f, 1f)

    /** From 0 up to 1 over [durationMs]. */
    fun into(elapsedMs: Long, durationMs: Long): Float = 1f - out(elapsedMs, durationMs)
}

/**
 * Wake mode logic: alarm music fading in for [musicSeconds], then the voice. Pure logic with an injected clock:
 * call [tick] regularly (ten times a second for smooth fades).
 *
 * With [crossfadeMs] > 0 the music goes on until the voice is really playing ([voiceStarted]), so that there is
 * never a silence while the voice is being made; then the music fades out while the voice fades in.
 */
class WakeSequence(
    private val output: WakeOutput,
    private val musicSeconds: Int,
    private val clock: () -> Long,
    private val fadeInSeconds: Int = 20,
    private val crossfadeMs: Long = 0,
    private val voiceFadeMs: Long = Fades.VOICE_IN_MS,
) {
    enum class State { IDLE, MUSIC, WAITING_VOICE, CROSSFADE, RADIO, STOPPED }

    var state = State.IDLE
        private set
    private var startedAt = 0L
    private var crossfadeAt = 0L
    private var musicLevel = 0f

    fun start() {
        if (state != State.IDLE) return
        startedAt = clock()
        if (musicSeconds <= 0) { state = State.RADIO; output.startRadio(); return }
        state = State.MUSIC
        output.setMusicVolume(0f)
        output.startMusic()
    }

    fun tick() {
        when (state) {
            State.MUSIC -> {
                val elapsedMs = clock() - startedAt
                if (elapsedMs >= musicSeconds * 1000L) musicOver() else level(elapsedMs)
            }
            State.WAITING_VOICE -> level(clock() - startedAt)
            State.CROSSFADE -> {
                val elapsedMs = clock() - crossfadeAt
                output.setVoiceVolume(Fades.into(elapsedMs, voiceFadeMs))
                if (elapsedMs >= crossfadeMs) endCrossfade()
                else output.setMusicVolume(musicLevel * Fades.out(elapsedMs, crossfadeMs))
            }
            else -> Unit
        }
    }

    private fun level(elapsedMs: Long) {
        musicLevel = volumeAt(elapsedMs)
        output.setMusicVolume(musicLevel)
    }

    private fun musicOver() {
        if (crossfadeMs <= 0) {
            output.stopMusic()
            state = State.RADIO
        } else {
            level(musicSeconds * 1000L)
            state = State.WAITING_VOICE
        }
        output.startRadio()
    }

    /** The voice can be heard: start the crossfade. */
    fun voiceStarted() {
        if (state != State.WAITING_VOICE) return
        state = State.CROSSFADE
        crossfadeAt = clock()
        output.setVoiceVolume(0f)
    }

    /** Ends the crossfade at once (also used when the voice is paused during it). */
    fun endCrossfade() {
        if (state != State.CROSSFADE) return
        state = State.RADIO
        output.setVoiceVolume(1f)
        output.stopMusic()
    }

    /** Fade-in of the music; shorter than [fadeInSeconds] when the music itself is short. */
    fun volumeAt(elapsedMs: Long): Float {
        val fadeMs = minOf(fadeInSeconds * 1000L, (musicSeconds * 500L).coerceAtLeast(1000L))
        return (elapsedMs / fadeMs.toFloat()).coerceIn(0.05f, 1f)
    }

    /** "Arrêt" button. */
    fun stop() {
        if (state == State.MUSIC || state == State.WAITING_VOICE || state == State.CROSSFADE) output.stopMusic()
        state = State.STOPPED
    }

    /** "Report" button: stops everything; the caller schedules the new alarm. */
    fun snooze() = stop()
}
