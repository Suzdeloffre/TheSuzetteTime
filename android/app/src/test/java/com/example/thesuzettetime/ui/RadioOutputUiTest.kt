package com.example.thesuzettetime.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.radio.RadioOutput
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.ui.settings.HomeWifiAccess
import com.example.thesuzettetime.ui.settings.SettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h2400dp")
class RadioOutputUiTest {
    @get:Rule val rule = createComposeRule()

    private class FakeWifi(var allowed: Boolean = false) : HomeWifiAccess {
        var requests = 0
        override fun granted() = allowed
        override fun ssid() = if (allowed) "Maison" else null
        override fun request(onResult: (Boolean) -> Unit) {
            requests++
            allowed = true
            onResult(true)
        }
    }

    @Test fun A302_homeWifiIsRememberedAfterAnExplanation() {
        val wifi = FakeWifi()
        var saved: Settings? = null
        rule.setContent { SuzetteTheme { SettingsScreen(Settings(speakerToken = "t"), emptyList(), { saved = it }, homeWifi = wifi) } }
        rule.onNodeWithTag("remember_wifi").performScrollTo().performClick()
        assertEquals(0, wifi.requests) // the explanation first
        rule.onNodeWithText("Continuer").performClick()
        assertEquals(1, wifi.requests)
        rule.onNodeWithText("Wi-Fi de la maison : Maison").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("away_SPEAKER").performScrollTo().performClick()
        rule.onNodeWithTag("save_settings").performScrollTo().performClick()
        assertEquals("Maison", saved!!.homeSsid)
        assertEquals(RadioOutput.SPEAKER, saved!!.awayOutput)
    }

    @Test fun A302_speakerIsNotOfferedWithoutToken() {
        rule.setContent { SuzetteTheme { SettingsScreen(Settings(), emptyList(), {}, homeWifi = FakeWifi()) } }
        rule.onNodeWithTag("speaker_token").assertExists()
        rule.onNodeWithTag("remember_wifi").assertDoesNotExist()
        rule.onNodeWithTag("home_SPEAKER").assertDoesNotExist()
    }

    @Test fun A312_lineUnderTheOwlTellsTheOutputAndOffersToPlayHere() {
        var switches = 0
        var here = 0
        rule.setContent {
            SuzetteTheme {
                LetterScreen(
                    TestEdition.sample(), 6, onStartRadio = {},
                    radio = RadioUiState("Météo", playing = true, loaded = true),
                    output = OutputUi(RadioOutput.SPEAKER, "L'enceinte est éteinte."),
                    onSwitchOutput = { switches++ }, onPlayHere = { here++ },
                )
            }
        }
        rule.onNodeWithTag("seal").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Sur l'enceinte ▾").assertIsDisplayed()
        rule.onNodeWithText("L'enceinte est éteinte.").assertIsDisplayed()
        rule.onNodeWithText("Suivante").assertDoesNotExist()
        rule.onNodeWithTag("output").performClick()
        rule.onNodeWithText("Jouer ici").performClick()
        assertEquals(1, switches)
        assertEquals(1, here)
    }
}
