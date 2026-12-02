package com.example.thesuzettetime.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.example.thesuzettetime.TestEdition
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h2400dp")
class JournalScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun showsTitleExcerptSourceTheme() { // A-18
        rule.setContent { SuzetteTheme { JournalScreen(TestEdition.sample()) } }
        rule.onNodeWithText("Un train de nuit relie Paris à Berlin").assertIsDisplayed()
        rule.onNodeWithText("La ligne rouvre trois fois par semaine.").assertIsDisplayed()
        rule.onNodeWithText("Le Figaro Voyages").assertIsDisplayed()
        rule.onNodeWithText("VOYAGE").assertIsDisplayed()
        // English articles keep their original title and excerpt
        rule.onNodeWithText("Coral reefs recover faster than expected").assertIsDisplayed()
    }

    @Test fun showsAtMostConfiguredArticleCount() { // A-18
        rule.setContent { SuzetteTheme { JournalScreen(TestEdition.sample(), maxArticles = 2) } }
        rule.onNodeWithText("Besançon : la Citadelle prépare sa saison").assertIsDisplayed()
        rule.onNodeWithText("Coral reefs recover faster than expected").assertDoesNotExist()
    }
}
