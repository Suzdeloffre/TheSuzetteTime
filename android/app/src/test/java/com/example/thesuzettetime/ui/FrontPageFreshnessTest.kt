package com.example.thesuzettetime.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

/** Non-regression: the front page showed the bundled demo edition instead of the edition of the day. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h2400dp")
class FrontPageFreshnessTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private class FakeSource(var edition: Edition) : EditionSource {
        override suspend fun loadToday() = LoadedEdition(edition, EditionOrigin.CACHE)
        override suspend fun loadLocal() = LoadedEdition(edition, EditionOrigin.CACHE)
        override fun markRead(date: String) {}
    }

    private val saved = EditionSources.factory

    @org.junit.Before fun initWorkManager() {
        // MainActivity asks WorkManager for the edition of the day when it is missing.
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(
            androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }

    @After fun restore() { EditionSources.factory = saved }

    private fun waitForText(text: String) =
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun frontPage_showsDownloadedEdition_andFollowsNewDownloads() { // A-56
        val source = FakeSource(EditionParser.parse(sampleEditionText("2026-12-04")))
        EditionSources.factory = { source }
        // MainActivity is already created by the rule: reload through the same signal as a finished download.
        EditionEvents.notifyChanged()
        waitForText("Vendredi 4 décembre 2026")

        // A new edition arrives while the app is open: the front page follows without restart.
        source.edition = EditionParser.parse(sampleEditionText("2026-12-05"))
        EditionEvents.notifyChanged()
        waitForText("Samedi 5 décembre 2026")
    }
}
