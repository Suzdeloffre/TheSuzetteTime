package com.example.thesuzettetime.wake

/** What the wake sequence drives. Implemented by the service; faked in tests. */
interface WakeOutput {
    fun startMusic()
    fun setMusicVolume(volume: Float)
    fun stopMusic()
    fun startRadio()
}

/**
 * Wake mode logic: alarm music fading in for [musicMinutes], then the radio. Pure logic with an injected clock:
 * call [tick] regularly (every second is enough).
 */
class WakeSequence(
    private val output: WakeOutput,
    private val musicMinutes: Int,
    private val clock: () -> Long,
    private val fadeInSeconds: Int = 20,
) {
    enum class State { IDLE, MUSIC, RADIO, STOPPED }

    var state = State.IDLE
        private set
    private var startedAt = 0L

    fun start() {
        if (state != State.IDLE) return
        startedAt = clock()
        if (musicMinutes <= 0) { state = State.RADIO; output.startRadio(); return }
        state = State.MUSIC
        output.setMusicVolume(0f)
        output.startMusic()
    }

    fun tick() {
        if (state != State.MUSIC) return
        val elapsedMs = clock() - startedAt
        if (elapsedMs >= musicMinutes * 60_000L) {
            output.stopMusic()
            state = State.RADIO
            output.startRadio()
        } else {
            output.setMusicVolume(volumeAt(elapsedMs))
        }
    }

    fun volumeAt(elapsedMs: Long): Float =
        (elapsedMs / (fadeInSeconds * 1000f)).coerceIn(0.05f, 1f)

    /** "Arrêt" button. */
    fun stop() {
        if (state == State.MUSIC) output.stopMusic()
        state = State.STOPPED
    }

    /** "Report" button: stops everything; the caller schedules the new alarm. */
    fun snooze() = stop()
}
