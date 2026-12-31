package com.example.thesuzettetime.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.ui.settings.SettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h2400dp")
class SettingsScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun birthDataIsEnteredValidatedAndSaved() { // A-42
        var saved: Settings? = null
        rule.setContent { SuzetteTheme { SettingsScreen(Settings(), listOf("fr-fr-x-aaa"), { saved = it }) } }
        rule.onNodeWithText("Stockées sur ton téléphone et sur ton serveur privé uniquement").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("birth_date").performScrollTo().performTextInput("1990-04-12")
        rule.onNodeWithTag("birth_time").performScrollTo().performTextInput("25:99")
        rule.onNodeWithTag("save_settings").performScrollTo().performClick()
        rule.onNodeWithTag("settings_error").assertIsDisplayed()
        assertNull(saved) // invalid time: nothing saved
    }

    @Test fun validDataIsSaved() { // A-42
        var saved: Settings? = null
        rule.setContent { SuzetteTheme { SettingsScreen(Settings(), emptyList(), { saved = it }) } }
        rule.onNodeWithTag("birth_date").performScrollTo().performTextInput("1990-04-12")
        rule.onNodeWithTag("birth_time").performScrollTo().performTextInput("08:30")
        rule.onNodeWithTag("birth_lat").performScrollTo().performTextInput("12,5")
        rule.onNodeWithTag("birth_lon").performScrollTo().performTextInput("-3.25")
        rule.onNodeWithTag("save_settings").performScrollTo().performClick()
        assertEquals("1990-04-12", saved?.birthDate)
        assertEquals("08:30", saved?.birthTime)
        assertEquals(12.5, saved?.birthLatitude!!, 0.0)
        assertEquals(-3.25, saved?.birthLongitude!!, 0.0)
    }

    @Test fun A161_portraitFieldIsSaved() {
        var saved: Settings? = null
        rule.setContent { SuzetteTheme { SettingsScreen(Settings(), emptyList(), { saved = it }) } }
        rule.onNodeWithText("Qui je suis", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("reader_portrait").performScrollTo().performTextInput("J'aime la nature.")
        rule.onNodeWithTag("save_settings").performScrollTo().performClick()
        assertEquals("J'aime la nature.", saved?.readerPortrait)
    }

    @Test fun A269_noRadioOptionOnScreen() {
        rule.setContent { SuzetteTheme { SettingsScreen(Settings(), emptyList(), {}) } }
        rule.onNodeWithText("Radio à l'ouverture", substring = true).assertDoesNotExist()
    }
}
