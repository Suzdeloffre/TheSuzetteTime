package com.example.suzettereveil.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FadeTest {
    private class Recorder : WakeOutput {
        val events = mutableListOf<String>()
        var music = -1f
        var voice = -1f
        override fun startMusic() { events += "music" }
        override fun setMusicVolume(volume: Float) { music = volume }
        override fun stopMusic() { events += "stopMusic" }
        override fun startRadio() { events += "radio" }
        override fun setVoiceVolume(volume: Float) { voice = volume }
    }

    private var now = 5_000L
    private val out = Recorder()
    private fun sequence(seconds: Int = 10) = WakeSequence(out, seconds, { now }, crossfadeMs = Fades.CROSSFADE_MS)

    @Test fun A225_fadeCurves() {
        assertEquals(1f, Fades.out(0, 4000), 0f)
        assertEquals(0.5f, Fades.out(2000, 4000), 0.001f)
        assertEquals(0f, Fades.out(9000, 4000), 0f)
        assertEquals(0f, Fades.into(0, 1500), 0f)
        assertEquals(0.5f, Fades.into(750, 1500), 0.001f)
        assertEquals(1f, Fades.into(3000, 1500), 0f)
        assertEquals(0f, Fades.out(0, 0), 0f)
        // a 10 s music reaches full volume after 5 s, not after 20
        assertEquals(1f, WakeSequence(out, 10, { now }).volumeAt(5_000), 0f)
    }

    @Test fun A226_musicGoesOnUntilTheVoiceIsHeardThenCrossFades() {
        val seq = sequence()
        seq.start()
        now += 10_000; seq.tick()
        assertEquals(listOf("music", "radio"), out.events) // voice asked for, music still there
        assertEquals(WakeSequence.State.WAITING_VOICE, seq.state)
        now += 30_000; seq.tick() // a slow synthesis: no silence
        assertEquals(1f, out.music, 0f)

        seq.voiceStarted()
        assertEquals(0f, out.voice, 0f)
        now += 750; seq.tick()
        assertEquals(0.5f, out.voice, 0.01f)
        assertEquals(0.81f, out.music, 0.01f)
        now += 1_250; seq.tick() // 2 s
        assertEquals(1f, out.voice, 0f)
        assertEquals(0.5f, out.music, 0.01f)
        now += 2_000; seq.tick() // 4 s
        assertEquals(listOf("music", "radio", "stopMusic"), out.events)
        assertEquals(WakeSequence.State.RADIO, seq.state)
    }

    @Test fun A226_stopWhileWaitingOrCrossFadingCutsTheMusic() {
        val seq = sequence()
        seq.start(); now += 10_000; seq.tick()
        seq.stop()
        assertEquals("stopMusic", out.events.last())
        seq.voiceStarted() // too late: nothing happens
        assertEquals(WakeSequence.State.STOPPED, seq.state)
        assertTrue(out.events.count { it == "stopMusic" } == 1)
    }
}
