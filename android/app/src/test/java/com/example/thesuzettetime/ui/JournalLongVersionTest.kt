package com.example.thesuzettetime.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.edition.Article
import com.example.thesuzettetime.edition.Edition
import com.example.thesuzettetime.edition.FollowUp
import com.example.thesuzettetime.edition.LongSummary
import com.example.thesuzettetime.ui.article.ArticleScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** V2 front page and article page: long version, dossiers, follow-up mention (F29, F32, F33). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h2400dp")
class JournalLongVersionTest {
    @get:Rule val rule = createComposeRule()

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)

    private fun long(i: Int) = LongSummary(
        paragraphs = listOf("Premier paragraphe de l'article $i.", "Deuxième paragraphe de l'article $i."),
        sources = listOf("franceinfo", "Le Monde"),
        author = if (i == 1) "Par Jeanne Dupont, spécialiste du rail" else null,
    )

    /** Six articles ("b1".."b6"), the first three being dossiers 1 to 3 (given in a shuffled order), all with a long version. */
    private fun v2Edition(): Edition {
        val base = TestEdition.sample().articles.first()
        val arts = (1..6).map { i ->
            base.copy(
                id = "b$i", title = "Titre $i", excerpt = "Extrait $i", paywall = false, summary = null,
                dossier = if (i <= 3) 4 - i else 0, longSummary = long(i),
                followUp = if (i == 2) FollowUp("2026-12-07", "Les élections se préparent", "https://example.org/old") else null,
            )
        }
        return TestEdition.sample().copy(schemaVersion = 2, articles = arts)
    }

    @Test fun A133_sixArticlesShowTheirLongVersionWithAuthorAndSources() {
        rule.setContent { SuzetteTheme { JournalScreen(v2Edition()) } }
        (1..6).forEach { i ->
            tag("long_b$i").assertExists()
            rule.onNodeWithText("Premier paragraphe de l'article $i.").assertExists()
            rule.onNodeWithText("Deuxième paragraphe de l'article $i.").assertExists()
            rule.onNodeWithText("Extrait $i").assertDoesNotExist()
            tag("sources_b$i").assertExists()
        }
        rule.onNodeWithText("Par Jeanne Dupont, spécialiste du rail").assertIsDisplayed()
        tag("sources_b1").assertTextEquals("D'après franceinfo et Le Monde")
        tag("author_b2").assertDoesNotExist()
    }

    @Test fun A133_articlePageShowsTheLongVersion() {
        val a = v2Edition().articles[0]
        rule.setContent { SuzetteTheme { ArticleScreen(a) } }
        rule.onNodeWithText("Premier paragraphe de l'article 1.").assertIsDisplayed()
        rule.onNodeWithText("Deuxième paragraphe de l'article 1.").assertIsDisplayed()
        rule.onNodeWithText("Par Jeanne Dupont, spécialiste du rail").assertIsDisplayed()
        rule.onNodeWithText("D'après franceinfo et Le Monde").assertIsDisplayed()
        rule.onNodeWithText("Dossier n° 3").assertIsDisplayed()
        tag("vote_up_b1").assertExists() // feedback buttons are kept
    }

    @Test fun A134_dossiersAreMarkedAndComeFirst() {
        val e = v2Edition()
        assertEquals(listOf("b3", "b2", "b1", "b4", "b5", "b6"), orderedForFrontPage(e.articles).map { it.id })
        rule.setContent { SuzetteTheme { JournalScreen(e) } }
        rule.onNodeWithText("Dossier n° 1").assertIsDisplayed()
        rule.onNodeWithText("Dossier n° 2").assertExists()
        rule.onNodeWithText("Dossier n° 3").assertExists()
        tag("dossier_b4").assertDoesNotExist()
        // The dossier 1 sits above dossier 2, which sits above dossier 3.
        val y1 = tag("dossier_b3").getBoundsInRoot().top
        val y2 = tag("dossier_b2").getBoundsInRoot().top
        val y3 = tag("dossier_b1").getBoundsInRoot().top
        assertTrue(y1 < y2 && y2 < y3)
    }

    @Test fun A135_followUpMentionIsShownInFrench() {
        assertEquals("Suite de l'article du lundi 7 décembre : Les élections se préparent", followUpLine(FollowUp("2026-12-07", "Les élections se préparent", "u")))
        assertNull(followUpLine(null))
        rule.setContent { SuzetteTheme { JournalScreen(v2Edition()) } }
        rule.onNodeWithText("Suite de l'article du lundi 7 décembre : Les élections se préparent").assertIsDisplayed()
        tag("follow_up_b1").assertDoesNotExist()
    }

    @Test fun A136_v1EditionIsDisplayedAsBefore() {
        val e = TestEdition.sample()
        assertEquals(e.articles.map { it.id }, orderedForFrontPage(e.articles).map { it.id })
        rule.setContent { SuzetteTheme { JournalScreen(e) } }
        rule.onNodeWithText(e.articles[0].excerpt).assertIsDisplayed()
        tag("long_${e.articles[0].id}").assertDoesNotExist()
        tag("dossier_${e.articles[0].id}").assertDoesNotExist()
        tag("follow_up_${e.articles[0].id}").assertDoesNotExist()
    }

    @Test fun A136_emptyLongSummaryFallsBackToTheExcerpt() {
        val a: Article = TestEdition.sample().articles[0].copy(longSummary = LongSummary())
        rule.setContent { SuzetteTheme { ArticleScreen(a) } }
        rule.onNodeWithText(a.excerpt).assertIsDisplayed()
    }

    @Test fun A133_sourcesLineIsJoinedTheFrenchWay() {
        assertNull(sourcesLine(emptyList()))
        assertEquals("D'après A", sourcesLine(listOf("A")))
        assertEquals("D'après A, B et C", sourcesLine(listOf("A", "B", "C")))
    }
}
