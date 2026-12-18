package com.example.thesuzettetime.ui

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.thesuzettetime.horoscope.HoroscopeFixture
import com.example.thesuzettetime.horoscope.HoroscopeResult
import com.example.thesuzettetime.ui.horoscope.HOROSCOPE_NOT_YET
import com.example.thesuzettetime.ui.horoscope.HoroscopeScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h2400dp")
class HoroscopeScreenTest {
    @get:Rule val rule = createComposeRule()

    private val loaded = HoroscopeResult.Loaded(HoroscopeFixture.parsed(), audioUri = "file:///tmp/h.mp3", offline = false)

    private fun show(result: HoroscopeResult?, today: LocalDate = LocalDate.of(2026, 12, 23), onListen: (String, String) -> Unit = { _, _ -> }) =
        rule.setContent { SuzetteTheme { HoroscopeScreen(result, today, onListen) } }

    @Test fun A191_sevenCardsAndTheCurrentDayIsHighlighted() {
        show(loaded) // Wednesday 23 December
        for (d in 20..26) rule.onNodeWithTag("day_card_2026-12-$d").assertIsDisplayed()
        val cards = SemanticsMatcher("day card") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("day_card_") == true }
        assertEquals(7, rule.onAllNodes(cards).fetchSemanticsNodes().size)
        // Only the card of the current day carries the marker.
        assertEquals(1, rule.onAllNodes(hasTestTag("today_marker"), useUnmergedTree = true).fetchSemanticsNodes().size)
        rule.onNodeWithTag("day_card_2026-12-23", useUnmergedTree = true).assert(hasAnyDescendant(hasTestTag("today_marker")))
        // Watch icons with their level on the cards that have some (Sunday: travail 2, amour 3).
        rule.onNodeWithTag("watch_2026-12-20_travail", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("watch_2026-12-20_amour", useUnmergedTree = true).assertIsDisplayed()
        // Chronicles, disclaimer and the listen button.
        rule.onNodeWithText("Une semaine de rééquilibrage").assertIsDisplayed()
        rule.onNodeWithTag("chronicle_western").assertExists()
        rule.onNodeWithTag("chronicle_chinese").assertExists()
        rule.onNodeWithTag("disclaimer").assertExists()
        rule.onNodeWithTag("listen").assertExists()
    }

    @Test fun A195_touchingACardShowsTheSummaryAndTheWatchTexts() {
        show(loaded)
        rule.onNodeWithTag("day_summary").assertExists() // current day selected at first
        rule.onNodeWithText("Résumé du mercredi.").assertExists()
        rule.onNodeWithTag("day_card_2026-12-20").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Résumé du dimanche.").assertExists()
        rule.onNodeWithText("Ne vous dispersez pas dimanche.").assertExists()
        rule.onNodeWithText("Une conversation à ne pas remettre.").assertExists()
    }

    @Test fun A191_listenButtonPlaysTheAudio() {
        var played: Pair<String, String>? = null
        show(loaded) { uri, title -> played = uri to title }
        rule.onNodeWithTag("listen").performClick()
        assertEquals("file:///tmp/h.mp3" to "Une semaine de rééquilibrage", played)
    }

    @Test fun A192_notYetShowsTheSundayMessage() {
        show(HoroscopeResult.NotYet)
        rule.onNodeWithText(HOROSCOPE_NOT_YET).assertIsDisplayed()
        assertEquals("La chronique paraît le dimanche", HOROSCOPE_NOT_YET)
        assertEquals(0, rule.onAllNodes(hasTestTag("day_card_2026-12-20")).fetchSemanticsNodes().size)
    }
}
