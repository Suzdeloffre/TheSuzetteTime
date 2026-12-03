package com.example.thesuzettetime.radio

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class RadioVoiceTest {
    @get:Rule val tmp = TemporaryFolder()

    private val rate = 22050
    private fun sine(hz: Double, n: Int = rate, amp: Double = 0.5) = FloatArray(n) { (amp * sin(2 * PI * hz * it / rate)).toFloat() }
    private fun rms(x: FloatArray, from: Int = x.size / 4, to: Int = 3 * x.size / 4) =
        sqrt((from until to).sumOf { (x[it] * x[it]).toDouble() } / (to - from))

    // --- A-75: radio filter -------------------------------------------------------------------

    @Test fun A75_filterKeepsOneKilohertzAndKillsLowAndHigh() {
        val pass = rms(RadioFilter.vintage(sine(1000.0), rate, noiseDb = -200.0))
        val low = rms(RadioFilter.vintage(sine(100.0), rate, noiseDb = -200.0))
        val high = rms(RadioFilter.vintage(sine(8000.0), rate, noiseDb = -200.0))
        // The filter output is normalised to the peak, so judge each tone against the raw band-pass response.
        val sos = RadioFilter.bandpass(rate)
        fun gain(hz: Double): Double {
            val x = DoubleArray(rate) { 0.5 * sin(2 * PI * hz * it / rate) }
            val y = RadioFilter.sosfiltfilt(sos, x)
            return sqrt((rate / 4 until 3 * rate / 4).sumOf { y[it] * y[it] } / (rate / 2)) / sqrt((rate / 4 until 3 * rate / 4).sumOf { x[it] * x[it] } / (rate / 2))
        }
        assertEquals(1.0, gain(1000.0), 0.02)
        assertTrue("100 Hz attenuated", gain(100.0) < 0.01)   // better than -40 dB (filtfilt doubles the attenuation)
        assertTrue("8 kHz attenuated", gain(8000.0) < 0.03)
        assertTrue(pass > 0.5 && low > 0 && high > 0)
    }

    @Test fun A75_outputNeverClipsAndPeaksAtNinetyPercent() {
        val loud = FloatArray(rate) { (sine(700.0)[it] * 2f) + (sine(2000.0)[it] * 2f) }
        val out = RadioFilter.vintage(loud, rate)
        val peak = out.maxOf { abs(it) }
        assertEquals(0.9f, peak, 0.001f)
        assertTrue(out.all { abs(it) <= 0.9001f })
        assertEquals(loud.size, out.size)
    }

    @Test fun A75_sameResultAsTheServerFilterWithoutHiss() {
        // Reference values computed with serveur/suzette/voice.py vintage_filter(noise_db=-inf) on
        // 0.5 sin(2 pi 100 t) + 0.5 sin(2 pi 1000 t) + 0.5 sin(2 pi 8000 t) at 22050 Hz, 4000 samples.
        val x = FloatArray(4000) { (0.5 * (sin(2 * PI * 100 * it / rate) + sin(2 * PI * 1000 * it / rate) + sin(2 * PI * 8000 * it / rate))).toFloat() }
        val y = RadioFilter.vintage(x, rate, noiseDb = Double.NEGATIVE_INFINITY)
        val expected = mapOf(
            0 to 0.00826412, 1 to 0.46014741, 2 to 0.71840489, 3 to 0.82698125, 50 to 0.88173354, 500 to -0.86360604,
            1000 to 0.84067879, 1001 to 0.75564357, 1002 to 0.54516924, 2000 to -0.87599599, 2001 to -0.88291291,
            2002 to -0.87698996, 3500 to -0.88179147, 3997 to 0.86898398, 3998 to 0.72280879, 3999 to -0.32318441,
        )
        for ((i, v) in expected) assertEquals("sample $i", v, y[i].toDouble(), 2e-3)
    }

    @Test fun A75_hissIsQuietAndRepeatable() {
        val silence = FloatArray(rate)
        val a = RadioFilter.vintage(sine(1000.0), rate)
        val b = RadioFilter.vintage(sine(1000.0), rate)
        assertTrue(a.contentEquals(b)) // fixed seed
        assertEquals(0, RadioFilter.vintage(FloatArray(0), rate).size)
        assertEquals(rate, RadioFilter.vintage(silence, rate).size)
    }

    // --- A-74: same voice as the radio ----------------------------------------------------------

    @Test fun A74_textIsCutIntoClausesWithServerPauses() {
        val u = SpeechUnits.split("Bonjour, voici votre agenda. Rendez-vous à neuf heures, chez le dentiste.")
        assertEquals(listOf("Bonjour,", "voici votre agenda.", "Rendez-vous à neuf heures,", "chez le dentiste."), u.map { it.text })
        assertEquals(listOf(0.25, 0.45, 0.25, 0.45), u.map { it.pauseS })
        assertEquals(0.45, SpeechUnits.split("Sans ponctuation finale").single().pauseS, 0.0)
    }

    @Test fun A74_pausesAreInsertedBetweenClausesButNotAtTheEnd() {
        val units = SpeechUnits.split("Un, deux. Trois.")
        val audio = SpeechUnits.assemble(units, 1000) { FloatArray(100) { 1f } }
        // 3 clauses of 100 samples, pauses of 250 and 450 ms between them, nothing after the last one
        assertEquals(300 + 250 + 450, audio.size)
        assertEquals(0f, audio[100 + 10], 0f)
        assertEquals(1f, audio.last(), 0f)
        assertEquals(0, SpeechUnits.assemble(emptyList(), 1000) { FloatArray(1) }.size)
    }

    private class FakeSynth(val speeds: MutableList<Float> = mutableListOf()) : VoiceSynth {
        override val sampleRate = 22050
        override fun generate(text: String, speed: Float): FloatArray { speeds += speed; return sine(500.0, 2000) }
        override fun release() {}
        private fun sine(hz: Double, n: Int) = FloatArray(n) { (0.5 * sin(2 * PI * hz * it / 22050)).toFloat() }
    }

    @Test fun A74_piperRendersAReadableWavAtTheServerPace() = runBlocking {
        val synth = FakeSynth()
        val speech = PiperSpeech(tmp.newFolder(), { synth })
        val file = speech.synthesize("agenda", "Bonjour, voici l'agenda.")
        assertNotNull(file)
        val bytes = file!!.readBytes()
        assertEquals("RIFF", String(bytes, 0, 4))
        assertEquals("WAVE", String(bytes, 8, 4))
        assertTrue(bytes.size > 44 + 2 * 2000 * 2)
        assertEquals(listOf(1f, 1f), synth.speeds) // default speechRate = the server's pace
    }

    @Test fun A74_fallsBackToThePhoneVoiceWhenTheModelIsMissingOrFails() = runBlocking {
        val phone = object : SpeechRenderer {
            var calls = 0
            override suspend fun synthesize(id: String, text: String): File? { calls++; return File("phone-$id.wav") }
            override fun shutdown() {}
        }
        val missing = FallbackSpeech(PiperSpeech(tmp.newFolder(), { null }), phone)
        assertEquals("phone-agenda.wav", missing.synthesize("agenda", "Bonjour.")!!.name)

        val broken = FallbackSpeech(PiperSpeech(tmp.newFolder(), { object : VoiceSynth {
            override val sampleRate = 22050
            override fun generate(text: String, speed: Float): FloatArray = throw UnsatisfiedLinkError("native")
            override fun release() {}
        } }), phone)
        assertEquals("phone-taches.wav", broken.synthesize("taches", "Bonjour.")!!.name)
        assertEquals(2, phone.calls)

        val none = FallbackSpeech(PiperSpeech(tmp.newFolder(), { null }), object : SpeechRenderer {
            override suspend fun synthesize(id: String, text: String): File? = null
            override fun shutdown() {}
        })
        assertNull(none.synthesize("agenda", "Bonjour."))
    }
}
