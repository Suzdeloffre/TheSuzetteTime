package com.example.thesuzettetime.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.Player
import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.radio.RadioService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h2400dp")
class LetterFlowTest {
    @get:Rule val rule = createComposeRule()

    @Test fun openingLetter_showsJournal() { // A-06
        rule.setContent { SuzetteTheme { LetterScreen(TestEdition.sample(), 6, onStartRadio = {}) } }
        rule.onNodeWithTag("seal").assertIsDisplayed()
        rule.onNodeWithTag("seal").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Un train de nuit relie Paris à Berlin").assertIsDisplayed()
    }

    @Test fun A264_owlStartsThenPausesThenResumesTheRadio() {
        var state by mutableStateOf(RadioUiState())
        var starts = 0
        var toggles = 0
        rule.setContent {
            SuzetteTheme {
                LetterScreen(
                    TestEdition.sample(), 6,
                    onStartRadio = { starts++; state = RadioUiState("Titre", playing = true, loaded = true) },
                    radio = state,
                    onToggle = { toggles++; state = state.copy(playing = !state.playing) },
                )
            }
        }
        rule.onNodeWithTag("seal").performClick()
        rule.waitForIdle()
        assertEquals(0, starts) // opening the letter alone plays nothing
        val owl = rule.onNodeWithTag("owl")
        // 31/12: the owl is named Gargouille; asleep (eyelids, candle out) until the radio plays (A-275).
        val flame = rule.onNodeWithTag("gargouille_flame", useUnmergedTree = true)
        val eyelids = rule.onNodeWithTag("gargouille_eyelids", useUnmergedTree = true)
        eyelids.assertExists(); flame.assertDoesNotExist()
        owl.assertContentDescriptionEquals("Gargouille : écouter la radio").performClick()
        flame.assertExists(); eyelids.assertDoesNotExist()
        owl.assertContentDescriptionEquals("Gargouille : mettre la radio en pause").performClick()
        eyelids.assertExists(); flame.assertDoesNotExist()
        owl.assertContentDescriptionEquals("Gargouille : écouter la radio").performClick()
        owl.assertContentDescriptionEquals("Gargouille : mettre la radio en pause")
        assertEquals(1, starts)
        assertEquals(2, toggles)
    }

    @Test fun A265_finishedStoppedOrOtherAudioIsNotARadioInProgress() {
        fun state(playback: Int, id: String = "intro", count: Int = 3, play: Boolean = true) =
            radioUiState(count, playback, id, "Titre", play, 1f)
        assertTrue(state(Player.STATE_READY).playing)
        assertTrue(state(Player.STATE_BUFFERING).loaded)
        assertTrue(state(Player.STATE_READY, play = false).loaded) // paused: the owl resumes
        assertFalse(state(Player.STATE_ENDED).loaded) // finished: the owl starts again
        assertFalse(state(Player.STATE_IDLE).loaded) // stopped
        assertFalse(state(Player.STATE_READY, count = 0).loaded)
        assertFalse(state(Player.STATE_READY, id = RadioService.FILE_MEDIA_ID).loaded) // horoscope
    }
}
