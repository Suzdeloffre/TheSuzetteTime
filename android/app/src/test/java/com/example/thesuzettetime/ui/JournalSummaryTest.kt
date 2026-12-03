package com.example.thesuzettetime.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.edition.ArticleSummary
import com.example.thesuzettetime.edition.EditionParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h2400dp")
class JournalSummaryTest {
    @get:Rule val rule = createComposeRule()

    private fun withSummary(summary: ArticleSummary?, paywall: Boolean = true) = TestEdition.sample().let { e ->
        e.copy(articles = e.articles.mapIndexed { i, a -> if (i == 0) a.copy(paywall = paywall, summary = summary) else a })
    }

    @Test fun A70_paywalledArticleShowsSummaryWithItsSources() {
        val e = withSummary(ArticleSummary("Le train relie Paris à Berlin trois fois par semaine.", listOf("franceinfo", "20 Minutes")))
        rule.setContent { SuzetteTheme { JournalScreen(e) } }
        rule.onNodeWithText("Le train relie Paris à Berlin trois fois par semaine.").assertIsDisplayed()
        rule.onNodeWithText("Résumé d'après franceinfo et 20 Minutes").assertIsDisplayed()
    }

    @Test fun A70_sourcesAreJoinedTheFrenchWay() {
        assertEquals("Résumé d'après franceinfo", ArticleSummary("t", listOf("franceinfo")).credit())
        assertEquals("Résumé d'après A et B", ArticleSummary("t", listOf("A", "B")).credit())
        assertEquals("Résumé d'après A, B et C", ArticleSummary("t", listOf("A", "B", "C")).credit())
        assertEquals("Résumé", ArticleSummary("t", emptyList()).credit())
    }

    @Test fun A70_summaryIsShownInTheLetterToo() {
        val e = withSummary(ArticleSummary("Résumé du train.", listOf("franceinfo")))
        rule.setContent { SuzetteTheme { LetterScreen(e, 6, false, false, {}) } }
        rule.onNodeWithTag("seal").performClickAndWait(rule)
        rule.onNodeWithText("Résumé du train.").assertIsDisplayed()
    }

    @Test fun A71_noSummaryLeavesDisplayUnchanged() {
        rule.setContent { SuzetteTheme { JournalScreen(withSummary(null)) } }
        rule.onNodeWithTag("summary_a1").assertDoesNotExist()
        rule.onNodeWithTag("summary_credit_a1").assertDoesNotExist()
        rule.onNodeWithText("Le Figaro Voyages · payant").assertIsDisplayed()
    }

    @Test fun A71_summaryOnFreeArticleIsNotShown() {
        rule.setContent { SuzetteTheme { JournalScreen(withSummary(ArticleSummary("x", listOf("A")), paywall = false)) } }
        rule.onNodeWithTag("summary_a1").assertDoesNotExist()
    }

    @Test fun A71_oldEditionWithoutSummaryFieldParses() {
        // The shared sample has no "summary" key at all (old edition).
        assertNull(TestEdition.sample().articles[0].summary)
        val withNull = EditionParser.parse(
            """{"schema_version":1,"date":"2026-12-03","generated_at":"x","articles":[{"id":"z","title":"t","excerpt":"e",
            "source":"s","theme":"th","url":"u","paywall":true,"summary":null}]}"""
        )
        assertNull(withNull.articles[0].summary)
        val withValue = EditionParser.parse(
            """{"schema_version":1,"date":"2026-12-03","generated_at":"x","articles":[{"id":"z","title":"t","excerpt":"e",
            "source":"s","theme":"th","url":"u","paywall":true,"summary":{"text":"R","sources":["franceinfo"]}}]}"""
        )
        assertEquals(listOf("franceinfo"), withValue.articles[0].summary!!.sources)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.performClickAndWait(
    rule: androidx.compose.ui.test.junit4.ComposeContentTestRule,
) { performClick(); rule.waitForIdle() }

