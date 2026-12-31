package com.example.thesuzettetime.radio

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The phone's own radio, as the router sees it (the service's player, or the letter's MediaController). */
interface LocalRadio {
    /** A journal radio is in progress (playing or paused). */
    val loaded: Boolean
    val playing: Boolean
    fun position(): RadioPosition?
    fun start(at: RadioPosition?)
    fun toggle()
    /** No more sound from the phone: the radio moved to the speaker. */
    fun silence()
}

/** [chosen] is the last output asked for, [default] the one of the place where the phone is. */
data class OutputState(
    val chosen: RadioOutput? = null,
    val default: RadioOutput = RadioOutput.PHONE,
    val speaker: SpeakerState? = null,
    /** Message shown with "Jouer ici". */
    val problem: String? = null,
) {
    fun output(localPlaying: Boolean): RadioOutput = when {
        localPlaying -> RadioOutput.PHONE
        speaker?.active == true -> RadioOutput.SPEAKER
        else -> chosen ?: default
    }
}

/**
 * Sends the radio to one output at a time and moves it from one to the other at the same section and second.
 * A speaker switched off or unreachable never makes the phone play by surprise: it only raises a [OutputState.problem].
 * Call it from the main thread (the [LocalRadio] is a player); network calls go to [io].
 */
class OutputRouter(
    private val speaker: suspend () -> SpeakerApi?,
    private val defaultOutput: suspend () -> RadioOutput,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(OutputState())
    val state: StateFlow<OutputState> = _state.asStateFlow()

    /** Where to start next, after a change of output while nothing was playing. */
    private var pending: RadioPosition? = null
    /** Last point heard on the speaker, for "Jouer ici". */
    private var lastOnSpeaker: RadioPosition? = null

    /** Gargouille: starts, pauses or resumes on the current output. */
    suspend fun owl(local: LocalRadio) = mutex.withLock {
        resolveDefault()
        val api = speaker()
        if (api == null || _state.value.output(local.playing) == RadioOutput.PHONE) {
            _state.update { it.copy(chosen = RadioOutput.PHONE, problem = null) }
            val at = pending
            pending = null
            if (at == null && local.loaded) local.toggle() else local.start(at)
            return@withLock
        }
        _state.update { it.copy(chosen = RadioOutput.SPEAKER) }
        onSpeaker {
            val now = withContext(io) { api.state() }
            val next = if (now.playing) withContext(io) { api.pause() } else {
                // A paused speaker resumes by itself; a place is only given to a stopped one.
                val at = pending.takeUnless { now.active }
                withContext(io) { api.play(at) }
            }
            pending = null
            local.silence()
            adopt(next)
        }
    }

    /** "Jouer ici" and the "Écouter" action: the phone, whatever the default output and the speaker. */
    suspend fun playHere(local: LocalRadio) = mutex.withLock {
        startHere(speaker(), local, pending ?: lastOnSpeaker)
    }

    /** Changes the output, also while listening: the radio goes on at the same section and second. */
    suspend fun switchTo(target: RadioOutput, local: LocalRadio) = mutex.withLock {
        val api = speaker() ?: return@withLock
        val now = _state.value
        if (target == RadioOutput.SPEAKER) {
            val at = if (local.loaded) local.position() else null
            if (!local.playing) {
                pending = at
                local.silence()
                _state.update { it.copy(chosen = target, problem = null) }
                return@withLock
            }
            onSpeaker {
                val next = withContext(io) { api.play(at) }
                pending = null
                local.silence()
                _state.update { it.copy(chosen = target) }
                adopt(next)
            }
        } else {
            if (now.speaker?.active != true) {
                _state.update { it.copy(chosen = target, problem = null) }
                return@withLock
            }
            onSpeaker {
                val resume = withContext(io) { api.stop() }
                _state.update { it.copy(chosen = target, speaker = null, problem = null) }
                lastOnSpeaker = null
                if (now.speaker.playing) {
                    pending = null
                    local.start(resume)
                } else {
                    pending = resume
                }
            }
        }
    }

    /** Light polling while the letter is visible. Skipped when a command is running. */
    suspend fun refresh(localPlaying: Boolean) {
        if (!mutex.tryLock()) return
        try {
            resolveDefault()
            val api = speaker()
            if (api == null) {
                _state.update { it.copy(speaker = null, problem = null) }
                return
            }
            try {
                adopt(withContext(io) { api.state() }, localPlaying)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    val gone = it.copy(speaker = null)
                    if (gone.output(localPlaying) == RadioOutput.SPEAKER) gone.copy(problem = message(e)) else gone
                }
            }
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun resolveDefault() {
        val output = defaultOutput()
        _state.update { it.copy(default = output) }
    }

    private suspend fun startHere(api: SpeakerApi?, local: LocalRadio, at: RadioPosition?) {
        pending = null
        lastOnSpeaker = null
        _state.update { it.copy(chosen = RadioOutput.PHONE, speaker = null, problem = null) }
        local.start(at)
        // One output at a time: stop the speaker if something is on it; unreachable is fine.
        if (api != null) try {
            withContext(io) { if (api.state().active) api.stop() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private fun adopt(speaker: SpeakerState, localPlaying: Boolean = false) {
        speaker.position?.let { lastOnSpeaker = it }
        _state.update {
            val next = it.copy(speaker = speaker)
            when {
                next.output(localPlaying) != RadioOutput.SPEAKER -> next
                speaker.speakerOn -> next.copy(problem = null)
                else -> next.copy(problem = OFF)
            }
        }
    }

    private suspend fun onSpeaker(command: suspend () -> Unit) {
        try {
            command()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(problem = message(e)) }
        }
    }

    private fun message(e: Exception) = when (e) {
        is SpeakerOffException -> OFF
        is SpeakerTokenException -> "Le lecteur de l'enceinte refuse le jeton."
        else -> "Le lecteur de l'enceinte ne répond pas."
    }

    companion object {
        const val OFF = "L'enceinte est éteinte."
    }
}
