package com.example.thesuzettetime.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LetterAutoStartTest {
    @Test fun A153_journalRadioStartsOnceWhenLetterOpens() {
        // First opening, radio enabled, nothing queued: start.
        assertTrue(LetterAutoStart.shouldStart(wake = false, radioEnabled = true, alreadyRequested = false, queuedItems = 0, playing = false))
        // Rotation / seal touch after the request: no second start.
        assertFalse(LetterAutoStart.shouldStart(false, true, alreadyRequested = true, queuedItems = 0, playing = false))
        // Already playing, or paused with a queue (manual pause): never forced.
        assertFalse(LetterAutoStart.shouldStart(false, true, false, queuedItems = 4, playing = true))
        assertFalse(LetterAutoStart.shouldStart(false, true, false, queuedItems = 4, playing = false))
        // Wake mode and disabled radio are untouched.
        assertFalse(LetterAutoStart.shouldStart(wake = true, radioEnabled = true, alreadyRequested = false, queuedItems = 0, playing = false))
        assertFalse(LetterAutoStart.shouldStart(false, radioEnabled = false, alreadyRequested = false, queuedItems = 0, playing = false))
    }

    @Test fun A153_finishedWakeRadioDoesNotBlockTheJournal() {
        // The 7 a.m. wake playlist stays loaded once finished: at 10 a.m. it must count as empty.
        val queued = LetterAutoStart.activeItems(count = 6, ended = true)
        assertTrue(LetterAutoStart.shouldStart(false, true, false, queuedItems = queued, playing = false))
        assertFalse(LetterAutoStart.shouldStart(false, true, false, LetterAutoStart.activeItems(6, ended = false), false))
    }
}
