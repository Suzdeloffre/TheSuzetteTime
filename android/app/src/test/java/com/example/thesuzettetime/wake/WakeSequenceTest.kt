package com.example.thesuzettetime.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeSequenceTest {
    private class Recorder : WakeOutput {
        val events = mutableListOf<String>()
        var volume = -1f
        override fun startMusic() { events += "music" }
        override fun setMusicVolume(volume: Float) { this.volume = volume }
        override fun stopMusic() { events += "stopMusic" }
        override fun startRadio() { events += "radio" }
    }

    private var now = 1_000_000L
    private val out = Recorder()

    @Test fun musicThenRadioAfterConfiguredMinutes() { // A-15
        val seq = WakeSequence(out, musicMinutes = 2, clock = { now })
        seq.start()
        assertEquals(listOf("music"), out.events)
        assertTrue("fade-in starts quiet", out.volume < 0.1f)

        now += 10_000; seq.tick()
        assertTrue(out.volume > 0.1f && out.volume < 1f)
        now += 60_000; seq.tick() // 70 s
        assertEquals(1f, out.volume, 0f)
        assertEquals(listOf("music"), out.events) // radio not yet

        now += 49_000; seq.tick() // 119 s
        assertEquals(listOf("music"), out.events)
        now += 1_000; seq.tick() // 120 s
        assertEquals(listOf("music", "stopMusic", "radio"), out.events)
        assertEquals(WakeSequence.State.RADIO, seq.state)

        now += 5_000; seq.tick() // nothing more
        assertEquals(3, out.events.size)
    }

    @Test fun stopCutsTheMusicAndNeverStartsRadio() { // A-15 (arrêt)
        val seq = WakeSequence(out, 2, { now })
        seq.start()
        seq.stop()
        now += 300_000; seq.tick()
        assertEquals(listOf("music", "stopMusic"), out.events)
        assertEquals(WakeSequence.State.STOPPED, seq.state)
    }

    @Test fun snoozeStopsLikeStop() { // A-15 (report)
        val seq = WakeSequence(out, 2, { now })
        seq.start(); seq.snooze()
        assertEquals(WakeSequence.State.STOPPED, seq.state)
    }

    @Test fun zeroMinutesGoesStraightToRadio() { // A-15
        WakeSequence(out, 0, { now }).start()
        assertEquals(listOf("radio"), out.events)
    }
}
