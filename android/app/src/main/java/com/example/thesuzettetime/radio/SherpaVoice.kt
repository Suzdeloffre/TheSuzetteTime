package com.example.thesuzettetime.radio

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File

/**
 * Piper fr_FR-siwis-medium run offline with sherpa-onnx. The model is not in Git: android/scripts/fetch_voice.sh
 * puts it in the app assets (voice/vits-piper-fr_FR-siwis-medium). only espeak-ng-data, which must be a real folder,
 * is copied once to the app's private storage.
 */
class SherpaVoice private constructor(private val tts: OfflineTts) : VoiceSynth {
    override val sampleRate: Int get() = tts.sampleRate()
    override fun generate(text: String, speed: Float): FloatArray = tts.generate(text, 0, speed).samples
    override fun release() = tts.release()

    companion object {
        private const val TAG = "SuzetteVoice"
        const val MODEL_DIR = "vits-piper-fr_FR-siwis-medium"
        // Same articulation as the server (serveur/suzette/voice.py).
        const val LENGTH_SCALE = 1.3f
        const val NOISE_SCALE = 0.33f
        const val NOISE_SCALE_W = 0.2f

        /** Bump to replace the espeak-ng-data copy in private storage (new model or new data). */
        private const val DATA_VERSION = "1"
        private const val ASSET_DIR = "voice/$MODEL_DIR"

        /** Returns null when the model is not in the app or cannot be loaded. */
        fun load(context: Context): SherpaVoice? = try {
            val espeak = installEspeakData(context) ?: return null
            // The model and tokens are read straight from the APK assets (stored uncompressed, no copy).
            val vits = OfflineTtsVitsModelConfig(
                model = "$ASSET_DIR/fr_FR-siwis-medium.onnx",
                tokens = "$ASSET_DIR/tokens.txt",
                dataDir = espeak.path,
                noiseScale = NOISE_SCALE, noiseScaleW = NOISE_SCALE_W, lengthScale = LENGTH_SCALE,
            )
            val config = OfflineTtsConfig(model = OfflineTtsModelConfig(vits = vits, numThreads = 2, debug = false, provider = "cpu"))
            val tts = OfflineTts(assetManager = context.assets, config = config)
            // sherpa-onnx 2.x loads a Piper model but cannot phonemize French text (no espeak frontend):
            // it then returns silence. Check once so the phone TTS takes over instead of a mute voice.
            if (tts.generate("Bonjour.", 0, 1f).samples.isEmpty()) {
                Log.w(TAG, "Voix hors ligne muette (phonémisation espeak indisponible) : repli sur la voix du téléphone")
                tts.release()
                null
            } else {
                Log.i(TAG, "Voix hors ligne $MODEL_DIR prête")
                SherpaVoice(tts)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Voix hors ligne indisponible : repli sur la voix du téléphone", e)
            null
        }

        /** Only espeak-ng-data must be a real folder: copied once, with a version marker; null if absent. */
        private fun installEspeakData(context: Context): File? {
            File(context.filesDir, "voice").deleteRecursively() // full copy made by an earlier version
            val target = File(context.filesDir, "voice-espeak/$MODEL_DIR/espeak-ng-data")
            val marker = File(target.parentFile, ".espeak-v$DATA_VERSION")
            if (marker.exists()) return target
            if (context.assets.list("$ASSET_DIR/espeak-ng-data").isNullOrEmpty()) return null
            File(context.filesDir, "voice-espeak").deleteRecursively() // older version of the data
            copy(context, "$ASSET_DIR/espeak-ng-data", target)
            marker.writeText("ok")
            return target
        }

        private fun copy(context: Context, assetPath: String, dest: File) {
            val children = context.assets.list(assetPath).orEmpty()
            if (children.isEmpty()) {
                dest.parentFile?.mkdirs()
                context.assets.open(assetPath).use { input -> dest.outputStream().use { input.copyTo(it) } }
            } else {
                dest.mkdirs()
                children.forEach { copy(context, "$assetPath/$it", File(dest, it)) }
            }
        }
    }
}
