package com.example.thesuzettetime.ui

import android.app.Application
import android.content.Intent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.ui.reports.FakeReportSource
import com.example.thesuzettetime.ui.reports.MarkdownPlain
import com.example.thesuzettetime.ui.reports.ReportsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h2400dp")
class ReportsScreenTest {
    @get:Rule val rule = createComposeRule()

    private val source = FakeReportSource(
        mapOf("2026-11-30" to "# Rapport\n- ancien", "2026-12-02" to "# Rapport du jour\n- **Article** retenu")
    )

    private fun ComposeContentTestRule.count(t: String) = onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().size

    @Test fun listsReportsByDateAndShares() { // A-37
        rule.setContent { SuzetteTheme { ReportsScreen(source) } }
        rule.waitUntil(3000) { rule.count("2026-12-02") > 0 }
        rule.onNodeWithText("2026-12-02").assertIsDisplayed()
        rule.onNodeWithText("2026-11-30").assertIsDisplayed()
        rule.onNodeWithText("2026-12-02").performClick()
        rule.waitUntil(3000) { rule.count("• Article retenu") > 0 }
        rule.onNodeWithText("Partager").performClick()
        val chooser = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertTrue(send.getStringExtra(Intent.EXTRA_TEXT)!!.contains("Rapport du jour"))
    }

    @Test fun newestDateComesFirst() { // A-37
        rule.setContent { SuzetteTheme { ReportsScreen(source) } }
        rule.waitUntil(3000) { rule.count("2026-12-02") > 0 }
        val tops = listOf("2026-12-02", "2026-11-30").map { rule.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertTrue(tops[0] < tops[1])
    }

    @Test fun markdownBecomesPlainText() {
        assertEquals("Titre\n• un x", MarkdownPlain.convert("## Titre\n- un **x**"))
    }
}
