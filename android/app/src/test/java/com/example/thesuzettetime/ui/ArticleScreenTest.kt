package com.example.thesuzettetime.ui

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.ui.article.ArticleDates
import com.example.thesuzettetime.ui.article.ArticleScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h2400dp")
class ArticleScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun openOriginalLaunchesBrowser() { // A-19
        val article = TestEdition.sample().articles.first()
        rule.setContent { SuzetteTheme { ArticleScreen(article) } }
        rule.onNodeWithText(article.excerpt).assertIsDisplayed()
        rule.onNodeWithText("Lire l'original").performClick()
        val started = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertNotNull(started)
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(article.url, started.dataString)
    }

    @Test fun showsSourceDateAndPaywallBadge() { // A-19
        val article = TestEdition.sample().articles.first().copy(paywall = true)
        rule.setContent { SuzetteTheme { ArticleScreen(article) } }
        rule.onNodeWithText("Le Figaro Voyages · mercredi 2 décembre 2026").assertIsDisplayed()
        rule.onNodeWithTag("paywall_badge").assertIsDisplayed()
    }

    @Test fun noBadgeWithoutPaywall() { // A-19
        val article = TestEdition.sample().articles.first()
        rule.setContent { SuzetteTheme { ArticleScreen(article) } }
        rule.onNodeWithTag("paywall_badge").assertDoesNotExist()
    }

    @Test fun datesAreFormattedInFrench() {
        assertEquals("mardi 1 décembre 2026", ArticleDates.format("2026-12-01T16:00:00Z"))
        assertEquals("n'importe quoi", ArticleDates.format("n'importe quoi"))
    }
}
