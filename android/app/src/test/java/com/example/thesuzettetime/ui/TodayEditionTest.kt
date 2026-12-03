package com.example.thesuzettetime.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.example.thesuzettetime.edition.Edition
import com.example.thesuzettetime.edition.EditionEvents
import com.example.thesuzettetime.edition.EditionOrigin
import com.example.thesuzettetime.edition.EditionParser
import com.example.thesuzettetime.edition.EditionSource
import com.example.thesuzettetime.edition.EditionSources
import com.example.thesuzettetime.edition.LoadedEdition
import com.example.thesuzettetime.sampleEditionText
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Non-regression (phone, 2026-12-03): the letter opened before the download ended stayed on the empty
 * fallback edition. The letter now starts from the edition it opened with and follows the downloads.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TodayEditionTest {
    @get:Rule val rule = createComposeRule()

    private class FakeSource(var edition: Edition) : EditionSource {
        override suspend fun loadToday() = LoadedEdition(edition, EditionOrigin.CACHE)
        override suspend fun loadLocal() = LoadedEdition(edition, EditionOrigin.CACHE)
        override fun markRead(date: String) {}
    }

    private val saved = EditionSources.factory

    @After fun restore() { EditionSources.factory = saved }

    private fun waitForText(text: String) =
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test fun letterOpenedTooEarly_followsTheDownload() { // A-56
        val opened = EditionParser.parse(sampleEditionText("2026-12-02"))
        val source = FakeSource(opened)
        EditionSources.factory = { source }
        rule.setContent {
            val edition by rememberTodayEdition(opened)
            Text(edition.date)
        }
        waitForText("2026-12-02")
        // The download ends after the letter was opened.
        source.edition = EditionParser.parse(sampleEditionText("2026-12-03"))
        EditionEvents.notifyChanged()
        waitForText("2026-12-03")
    }
}
