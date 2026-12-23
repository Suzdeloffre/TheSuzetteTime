package com.example.suzettereveil.radio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.suzettereveil.settings.Settings
import com.example.suzettereveil.settings.settingsRepository
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

/** Renders French text to an audio file. The engine behind it can change without touching the loader or the service. */
interface SpeechRenderer {
    /** Returns the file, or null if speech synthesis is unavailable. */
    suspend fun synthesize(id: String, text: String): File?
    fun shutdown()
}

/** Renders French text to an audio file with the phone's TextToSpeech: the fallback when the offline voice fails. */
class LocalSpeech(
    private val context: Context,
    private val settingsProvider: suspend () -> Settings = { context.settingsRepository().current() },
    private val outputDir: File = context.cacheDir,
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

    override suspend fun synthesize(id: String, text: String): File? {
        val engine = engine() ?: return null
        engine.language = Locale.FRENCH
        engine.setSpeechRate(runCatching { settingsProvider() }.getOrDefault(Settings()).speechRate.coerceIn(0.5f, 2.0f))
        outputDir.mkdirs()
        val file = File(outputDir, "local-$id.wav")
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
}
