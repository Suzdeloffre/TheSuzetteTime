package com.example.thesuzettetime.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.thesuzettetime.ui.radio.RadioScreen
import com.example.thesuzettetime.ui.radio.RadioScreenState
import com.example.thesuzettetime.ui.radio.needleAngle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h2400dp")
class RadioScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun showsSectionSubtitleAndControls() { // A-13
        var next = 0
        var toggled = 0
        val state = RadioScreenState(listOf("Intro", "Météo"), 1, playing = true, subtitle = "Ciel couvert.")
        rule.setContent { SuzetteTheme { RadioScreen(state, { toggled++ }, { next++ }, {}) } }
        rule.onNodeWithText("Météo").assertIsDisplayed()
        rule.onNodeWithText("Ciel couvert.").assertIsDisplayed()
        rule.onNodeWithText("Pause").performClick()
        rule.onNodeWithText("Rubrique suivante").performClick()
        assertEquals(1, next)
        assertEquals(1, toggled)
    }

    @Test fun needleMovesFromSectionToSection() {
        assertEquals(-120f, needleAngle(0, 7), 0.01f)
        assertEquals(120f, needleAngle(6, 7), 0.01f)
        assertEquals(0f, needleAngle(0, 1), 0.01f)
    }
}
