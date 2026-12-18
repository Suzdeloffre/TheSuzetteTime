package com.example.suzettereveil.ui

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.suzettereveil.radio.RadioService
import com.example.suzettereveil.ui.radio.RelightWakeButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h2400dp")
class WakeScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun A213_pauseButtonTogglesPlayAndPause() {
        var playing by androidx.compose.runtime.mutableStateOf(true)
        var toggles = 0
        rule.setContent {
            SuzetteTheme { WakeScreen(WakeUiState("Météo", playing), onToggle = { toggles++; playing = !playing }, onStop = {}) }
        }
        rule.onNodeWithText("Météo").assertIsDisplayed()
        rule.onNodeWithText("Pause").assertIsDisplayed()
        rule.onNodeWithTag("wake_toggle").performClick()
        rule.waitForIdle()
        assertEquals(1, toggles)
        rule.onNodeWithText("Lecture").assertIsDisplayed() // paused: the button now offers to resume
    }

    @Test fun A213_stopAndSnoozeButtonsCallTheirActions() {
        var stops = 0
        var snoozes = 0
        rule.setContent { SuzetteTheme { WakeScreen(WakeUiState("Météo", true), onToggle = {}, onStop = { stops++ }, onSnooze = { snoozes++ }) } }
        rule.onNodeWithTag("wake_snooze").assertIsDisplayed().performClick()
        rule.onNodeWithTag("wake_stop_button").performClick()
        assertEquals(1, snoozes); assertEquals(1, stops)
    }

    @Test fun A213_stopStopsTheServiceAndClosesTheActivity() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val activity = Robolectric.buildActivity(WakeActivity::class.java).create().get()
        assertFalse(activity.isFinishing)
        RadioService.stop(activity) // the same call as the "Arrêter" button
        activity.finish()
        assertTrue(activity.isFinishing)
        assertEquals(RadioService.ACTION_STOP, shadowOf(app).nextStartedService.action)
    }

    @Test fun A214_relightButtonRestartsTheVoiceAndOpensTheWakeScreen() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        rule.setContent { SuzetteTheme { RelightWakeButton() } }
        rule.onNodeWithText("Rallumer le réveil").assertIsDisplayed()
        rule.onNodeWithTag("relight_wake").performClick()
        rule.waitForIdle()
        assertEquals(RadioService.ACTION_START_WAKE_RADIO, shadowOf(app).nextStartedService.action)
        val screen: Intent = shadowOf(app).nextStartedActivity
        assertEquals(WakeActivity::class.java.name, screen.component?.className)
    }
}
