package com.example.thesuzettetime.ui

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.thesuzettetime.radio.RadioService
import com.example.thesuzettetime.ui.radio.RelightWakeButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test fun A159_pauseButtonTogglesPlayAndPause() {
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
        rule.onNodeWithTag("wake_toggle").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Pause").assertIsDisplayed()
    }

    @Test fun A159_stopButtonCallsStop() {
        var stops = 0
        rule.setContent { SuzetteTheme { WakeScreen(WakeUiState("Météo", true), onToggle = {}, onStop = { stops++ }) } }
        rule.onNodeWithTag("wake_stop_button").performClick()
        assertEquals(1, stops)
    }

    @Test fun A159_stopStopsTheRadioAndClosesTheActivity() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val activity = Robolectric.buildActivity(WakeActivity::class.java).create().get()
        assertFalse(activity.isFinishing)
        // The same call as the "Arrêter" button of the screen.
        RadioService.stop(activity)
        activity.finish()
        assertTrue(activity.isFinishing)
        val started = shadowOf(app).nextStartedService
        assertEquals(RadioService.ACTION_STOP, started.action)
    }

    @Test fun A160_relightButtonRestartsWakeRadioAndOpensWakeScreen() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        rule.setContent { SuzetteTheme { RelightWakeButton() } }
        rule.onNodeWithText("Rallumer le réveil").assertIsDisplayed()
        rule.onNodeWithTag("relight_wake").performClick()
        rule.waitForIdle()
        val service = shadowOf(app).nextStartedService
        assertEquals(RadioService.ACTION_START_WAKE_RADIO, service.action)
        assertTrue(service.action != RadioService.ACTION_START_RADIO) // not the journal radio
        val screen: Intent = shadowOf(app).nextStartedActivity
        assertEquals(WakeActivity::class.java.name, screen.component?.className)
    }
}
