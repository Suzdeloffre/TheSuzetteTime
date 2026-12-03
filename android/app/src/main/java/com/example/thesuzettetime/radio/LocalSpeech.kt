package com.example.thesuzettetime.radio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

/** The part of a speech engine that the user's settings act on (lets the logic be tested without an engine). */
interface VoiceTarget {
    val voices: Set<Voice>
    fun setFrench()
    fun setVoice(voice: Voice)
    fun setSpeechRate(rate: Float)
}

/**
 * Renders French text to an audio file. The engine behind it (today the phone's TextToSpeech, soon an offline
 * engine) can change without touching [RadioLoader] or the service.
 */
interface SpeechRenderer {
    /** Returns the file, or null if speech synthesis is unavailable. */
    suspend fun synthesize(id: String, text: String): File?
    fun shutdown()
}

private class TtsTarget(private val tts: TextToSpeech) : VoiceTarget {
    override val voices: Set<Voice> get() = runCatching { tts.voices }.getOrNull().orEmpty()
    override fun setFrench() { tts.language = Locale.FRENCH }
    override fun setVoice(voice: Voice) { tts.voice = voice }
    override fun setSpeechRate(rate: Float) { tts.setSpeechRate(rate) }
}

/** Renders French text to an audio file with the phone's TextToSpeech, so it plays like any other section. */
class LocalSpeech(
    private val context: Context,
    private val settingsProvider: suspend () -> Settings = { context.settingsRepository().current() },
) : SpeechRenderer {
    private var tts: TextToSpeech? = null

    private suspend fun engine(): TextToSpeech? {
        tts?.let { return it }
        return suspendCancellableCoroutine { cont ->
            var created: TextToSpeech? = null
            created = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts = created
                    cont.resume(created)
                } else cont.resume(null)
            }
        }
    }

    /** Returns the file, or null if speech synthesis is unavailable. */
    override suspend fun synthesize(id: String, text: String): File? {
        val engine = engine() ?: return null
        applySettings(TtsTarget(engine), runCatching { settingsProvider() }.getOrDefault(Settings()))
        val file = File(context.cacheDir, "local-$id.wav")
        return suspendCancellableCoroutine { cont ->
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { if (cont.isActive) cont.resume(file) }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { if (cont.isActive) cont.resume(null) }
            })
            val r = engine.synthesizeToFile(text, Bundle(), file, id)
            if (r != TextToSpeech.SUCCESS && cont.isActive) cont.resume(null)
        }
    }

    override fun shutdown() { tts?.shutdown(); tts = null }

    companion object {
        /** A-17: French language, then the configured voice if it exists, then the configured rate. */
        fun applySettings(target: VoiceTarget, s: Settings) {
            target.setFrench()
            s.voiceName?.let { name -> target.voices.firstOrNull { it.name == name }?.let(target::setVoice) }
            target.setSpeechRate(s.speechRate.coerceIn(0.5f, 2.0f))
        }

        /** Names of the French voices installed on the phone, for the settings screen. */
        suspend fun frenchVoices(context: Context): List<String> = suspendCancellableCoroutine { cont ->
            var created: TextToSpeech? = null
            created = TextToSpeech(context) { status ->
                val names = if (status == TextToSpeech.SUCCESS) {
                    runCatching { created?.voices.orEmpty() }.getOrDefault(emptySet())
                        .filter { it.locale.language == "fr" }.map { it.name }.sorted()
                } else emptyList()
                created?.shutdown()
                if (cont.isActive) cont.resume(names)
            }
            cont.invokeOnCancellation { created?.shutdown() }
        }
    }
}
