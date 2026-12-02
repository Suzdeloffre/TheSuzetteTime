package com.example.thesuzettetime.radio

import android.speech.tts.Voice
import com.example.thesuzettetime.settings.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LocalSpeechTest {
    private class Fake(override val voices: Set<Voice>) : VoiceTarget {
        var french = false
        var chosen: Voice? = null
        var rate: Float? = null
        override fun setFrench() { french = true }
        override fun setVoice(voice: Voice) { chosen = voice }
        override fun setSpeechRate(rate: Float) { this.rate = rate }
    }

    private fun voice(name: String) = Voice(name, Locale.FRENCH, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, false, emptySet())

    @Test fun usesConfiguredVoiceAndRate() { // A-17
        val fake = Fake(setOf(voice("fr-fr-x-aaa"), voice("fr-fr-x-bbb")))
        LocalSpeech.applySettings(fake, Settings(voiceName = "fr-fr-x-bbb", speechRate = 1.3f))
        assertTrue(fake.french)
        assertEquals("fr-fr-x-bbb", fake.chosen?.name)
        assertEquals(1.3f, fake.rate!!, 0.001f)
    }

    @Test fun unknownOrDefaultVoiceKeepsEngineDefault() { // A-17
        val fake = Fake(setOf(voice("fr-fr-x-aaa")))
        LocalSpeech.applySettings(fake, Settings(voiceName = "absent", speechRate = 5f))
        assertNull(fake.chosen)
        assertEquals(2.0f, fake.rate!!, 0.001f) // clamped to the contract range
    }
}
