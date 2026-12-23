package com.example.suzettereveil.radio

import com.example.suzettereveil.settings.Settings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.coroutines.EmptyCoroutineContext

/** A speech model that turns one short text into mono float samples. Today Piper through sherpa-onnx. */
interface VoiceSynth {
    val sampleRate: Int
    /** [speed] 1.0 is the voice's own pace (length_scale 1.3 for the server voice). */
    fun generate(text: String, speed: Float): FloatArray
    fun release()
}

/** Cutting text into the pieces spoken one by one, with the pause that follows each (same as the server). */
object SpeechUnits {
    const val COMMA_PAUSE_S = 0.25
    const val SENTENCE_PAUSE_S = 0.45

    data class Unit(val text: String, val pauseS: Double)

    private val sentenceEnd = Regex("[.!?…]+[\"'»”)\\]]*$")
    private val commaEnd = Regex("[,;:]+$")

    /** One unit per clause: 0.25 s after a comma, 0.45 s after a sentence end (and at a line break). */
    fun split(text: String): List<Unit> {
        val out = ArrayList<Unit>()
        for (line in text.split('\n')) {
            val start = out.size
            for (piece in line.split(Regex("(?<=[,;:.!?…])\\s+"))) {
                val t = piece.trim()
                if (t.isEmpty()) continue
                val pause = when {
                    sentenceEnd.containsMatchIn(t) -> SENTENCE_PAUSE_S
                    commaEnd.containsMatchIn(t) -> COMMA_PAUSE_S
                    else -> 0.0
                }
                out += Unit(t, pause)
            }
            if (out.size > start) out[out.size - 1] = out.last().copy(pauseS = SENTENCE_PAUSE_S)
        }
        return out
    }

    /** Clause by clause with silences between, no trailing silence. Clauses the voice cannot read are skipped. */
    fun assemble(units: List<Unit>, rate: Int, speak: (String) -> FloatArray): FloatArray {
        val parts = ArrayList<FloatArray>()
        var lastPause = 0
        for (u in units) {
            val audio = speak(u.text)
            if (audio.isEmpty()) continue
            parts += audio
            lastPause = (u.pauseS * rate).toInt()
            parts += FloatArray(lastPause)
        }
        if (parts.isNotEmpty() && lastPause > 0) parts.removeAt(parts.size - 1)
        val all = FloatArray(parts.sumOf { it.size })
        var at = 0
        for (p in parts) { p.copyInto(all, at); at += p.size }
        return all
    }
}

/** Minimal 16-bit mono PCM WAV writer, readable by ExoPlayer. */
object WavWriter {
    fun write(file: File, samples: FloatArray, rate: Int) {
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) data.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()).putInt(36 + data.capacity()).put("WAVE".toByteArray())
        header.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        header.put("data".toByteArray()).putInt(data.capacity())
        file.parentFile?.mkdirs()
        RandomAccessFile(file, "rw").use { f ->
            f.setLength(0)
            f.write(header.array())
            f.write(data.array())
        }
    }
}

/**
 * The same voice as the server's radio: Piper fr_FR-siwis-medium, clause by clause with pauses, then the radio
 * filter. [engine] is created on first use; if it cannot be (model missing, native library failing) or fails
 * while speaking, [synthesize] returns null so that [FallbackSpeech] can use the phone's voice instead.
 */
class PiperSpeech(
    private val outputDir: File,
    private val engine: () -> VoiceSynth?,
    private val settingsProvider: suspend () -> Settings = { Settings() },
    private val dispatcher: CoroutineDispatcher = SherpaThread,
) : SpeechRenderer {
    // Both are only touched on [dispatcher], which must run one task at a time.
    private var synth: VoiceSynth? = null
    private var closed = false
    @Volatile private var failed = false

    override suspend fun synthesize(id: String, text: String): File? {
        if (failed) return null
        val settings = runCatching { settingsProvider() }.getOrDefault(Settings())
        // The default speechRate gives exactly the server's pace; the setting scales it from there.
        val speed = (settings.speechRate.coerceIn(0.5f, 2.0f)) / Settings().speechRate
        return try {
            withContext(dispatcher) {
                if (closed) return@withContext null
                val s = synth ?: engine()?.also { synth = it } ?: run { failed = true; return@withContext null }
                val audio = SpeechUnits.assemble(SpeechUnits.split(text), s.sampleRate) { clause ->
                    ensureActive()
                    s.generate(clause, speed)
                }
                if (audio.isEmpty()) return@withContext null
                val file = File(outputDir, "local-$id.wav")
                WavWriter.write(file, RadioFilter.vintage(audio, s.sampleRate), s.sampleRate)
                file
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) { // includes UnsatisfiedLinkError and out-of-memory from the native engine
            failed = true
            null
        }
    }

    /**
     * Releases the model AFTER any synthesis in progress: the release is queued on the same single thread.
     * Releasing it from another thread while it was speaking crashed the native library (19/12/2026).
     */
    override fun shutdown() {
        dispatcher.dispatch(EmptyCoroutineContext, Runnable {
            closed = true
            synth?.release()
            synth = null
        })
    }

    companion object {
        /** The only thread that loads, runs and releases sherpa-onnx models, for the whole application. */
        val SherpaThread: CoroutineDispatcher =
            Executors.newSingleThreadExecutor { r -> Thread(r, "sherpa-voice") }.asCoroutineDispatcher()
    }
}

/** Tries [primary], and the [fallback] when it gives nothing: the radio is never left without the section. */
class FallbackSpeech(private val primary: SpeechRenderer, private val fallback: SpeechRenderer) : SpeechRenderer {
    override suspend fun synthesize(id: String, text: String): File? {
        val first = try { primary.synthesize(id, text) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { null }
        return first ?: fallback.synthesize(id, text)
    }

    override fun shutdown() { primary.shutdown(); fallback.shutdown() }
}
