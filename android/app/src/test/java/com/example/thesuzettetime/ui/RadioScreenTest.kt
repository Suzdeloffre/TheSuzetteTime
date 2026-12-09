package com.example.thesuzettetime.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.thesuzettetime.ui.radio.RadioScreen
import com.example.thesuzettetime.ui.radio.RadioScreenState
import com.example.thesuzettetime.ui.radio.needleAngle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.example.thesuzettetime.ui.radio.formatDuration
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
        rule.onNodeWithTag("radio_section").assertTextEquals("Météo")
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

/** F38: subtitles below the player, rubric list with the current one highlighted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h2400dp")
class RadioScreenLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val state = RadioScreenState(
        titles = listOf("Introduction", "Premier dossier", "En bref"), index = 1, playing = true,
        subtitle = "Mesdames et messieurs.", durationsS = listOf(20.0, 180.0, 95.0),
    )

    @Test fun A137_subtitlesAreBelowThePlayerNeverOverIt() {
        rule.setContent { SuzetteTheme { RadioScreen(state, {}, {}, {}) } }
        val player = rule.onNodeWithTag("radio_player").getBoundsInRoot()
        val subtitles = rule.onNodeWithTag("subtitle_box").getBoundsInRoot()
        val rubrics = rule.onNodeWithTag("rubric_list").getBoundsInRoot()
        assertTrue("subtitles must start below the player", subtitles.top >= player.bottom)
        assertTrue("rubrics must start below the subtitles", rubrics.top >= subtitles.bottom)
        rule.onNodeWithText("Mesdames et messieurs.").assertIsDisplayed()
    }

    @Test fun A138_rubricsAreListedWithTheCurrentOneHighlighted() {
        rule.setContent { SuzetteTheme { RadioScreen(state, {}, {}, {}) } }
        rule.onNodeWithTag("rubric_0").assertIsDisplayed()
        rule.onNodeWithTag("rubric_2").assertIsDisplayed()
        rule.onNodeWithTag("rubric_current").assertIsDisplayed()
        rule.onNodeWithTag("rubric_1").assertDoesNotExist()
        rule.onNodeWithText("▶ Premier dossier").assertIsDisplayed()
        rule.onNodeWithText("3 min").assertIsDisplayed()
        rule.onNodeWithText("1 min 35 s").assertIsDisplayed()
    }

    @Test fun A138_formatDuration() {
        assertEquals("45 s", formatDuration(45.0))
        assertEquals("3 min", formatDuration(180.0))
        assertEquals("3 min 20 s", formatDuration(200.0))
        assertEquals("", formatDuration(0.0))
    }
}
