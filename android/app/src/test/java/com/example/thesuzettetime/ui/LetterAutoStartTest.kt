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
        assertTrue(LetterAutoStart.shouldStart(radioEnabled = true, alreadyRequested = false, queuedItems = 0, playing = false))
        // Rotation / seal touch after the request: no second start.
        assertFalse(LetterAutoStart.shouldStart(true, alreadyRequested = true, queuedItems = 0, playing = false))
        // Already playing, or paused with a queue (manual pause): never forced.
        assertFalse(LetterAutoStart.shouldStart(true, false, queuedItems = 4, playing = true))
        assertFalse(LetterAutoStart.shouldStart(true, false, queuedItems = 4, playing = false))
        // Disabled radio is untouched.
        assertFalse(LetterAutoStart.shouldStart(radioEnabled = false, alreadyRequested = false, queuedItems = 0, playing = false))
    }

    @Test fun A153_finishedRadioDoesNotBlockTheJournal() {
        // A finished playlist stays loaded: it must count as empty when the letter opens again.
        val queued = LetterAutoStart.activeItems(count = 6, ended = true)
        assertTrue(LetterAutoStart.shouldStart(true, false, queuedItems = queued, playing = false))
        assertFalse(LetterAutoStart.shouldStart(true, false, LetterAutoStart.activeItems(6, ended = false), false))
    }
}
