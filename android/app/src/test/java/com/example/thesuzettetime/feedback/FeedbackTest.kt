package com.example.thesuzettetime.feedback

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.thesuzettetime.FakeServer
import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.edition.Article
import com.example.thesuzettetime.network.ApiClient
import com.example.thesuzettetime.ui.JournalScreen
import com.example.thesuzettetime.ui.SuzetteTheme
import com.example.thesuzettetime.ui.article.ArticleScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** A-94 and A-95: thumbs up/down on articles (F28), kept on the phone and sent to the server. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h2400dp")
class FeedbackTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repo: FeedbackRepository
    private val article: Article = TestEdition.sample().articles.first()
    private val day = LocalDate.of(2026, 12, 3)

    @Before fun setUp() {
        val store = PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("f.preferences_pb").also { it.delete() } }
        repo = FeedbackRepository(store)
    }

    @After fun tearDown() = scope.cancel()

    private class FakeController(val votes: MutableMap<String, Int> = mutableMapOf()) : FeedbackController {
        val calls = mutableListOf<Pair<String, Int>>()
        override fun voteOf(articleId: String) = votes[articleId] ?: 0
        override fun toggle(article: Article, vote: Int) { calls += article.id to vote }
        override fun reasonOf(articleId: String): Reason? = null
        override fun setReason(article: Article, vote: Int, reason: Reason?) = Unit
    }

    @Test fun A94_voteIsKeptAndTogglesOff() = runBlocking {
        assertEquals(1, repo.toggle(article, 1, day))
        assertEquals(mapOf(article.id to 1), repo.votes.first())
        assertEquals(-1, repo.toggle(article, -1, day)) // changing mind
        assertEquals(0, repo.toggle(article, -1, day)) // same thumb again cancels
        assertTrue(repo.votes.first().isEmpty())
        val cancelled = repo.pending().single() // the cancellation still has to reach the server
        assertEquals(0, cancelled.vote)
        assertEquals(article.theme, cancelled.theme)
    }

    @Test fun A94_pendingVoteIsSentWithTokenThenForgotten() = runBlocking {
        repo.toggle(article, 1, day)
        val server = FakeServer { 200 to "{}".toByteArray() }
        try {
            FeedbackSync.sendPending(repo, ApiClient(server.url, "tok"))
            val r = server.requests.single()
            assertEquals("PUT", r.method)
            assertEquals("/v1/retours/${article.id}", r.path)
            assertEquals("Bearer tok", r.authorization)
            val b = Json.parseToJsonElement(r.body).jsonObject
            assertEquals(1, b["vote"]!!.jsonPrimitive.int)
            assertEquals("2026-12-03", b["date"]!!.jsonPrimitive.content)
            assertEquals(article.theme, b["theme"]!!.jsonPrimitive.content)
            assertEquals(article.source, b["source"]!!.jsonPrimitive.content)
            assertTrue(repo.pending().isEmpty())
            assertEquals(1, repo.votes.first()[article.id]) // a sent vote stays shown
            repo.toggle(article, 1, day) // cancel, then send the 0
            FeedbackSync.sendPending(repo, ApiClient(server.url, "tok"))
            assertEquals(0, Json.parseToJsonElement(server.requests.last().body).jsonObject["vote"]!!.jsonPrimitive.int)
            assertTrue(repo.pending().isEmpty() && repo.votes.first().isEmpty())
        } finally { server.stop() }
    }

    @Test fun A94_failedUploadStaysPendingForALaterRetry() = runBlocking {
        repo.toggle(article, -1, day)
        val server = FakeServer { 503 to ByteArray(0) }
        try {
            FeedbackSync.sendPending(repo, ApiClient(server.url, "tok"))
            fail("expected exception")
        } catch (e: java.io.IOException) {
            assertEquals(1, repo.pending().size)
        } finally { server.stop() }
        val ok = FakeServer { 200 to "{}".toByteArray() }
        try {
            FeedbackSync.sendPending(repo, ApiClient(ok.url, "tok"))
            assertTrue(repo.pending().isEmpty())
        } finally { ok.stop() }
    }

    @Test fun A95_articleScreenShowsThumbsAndReportsClicks() {
        val fake = FakeController()
        rule.setContent { SuzetteTheme { ArticleScreen(article, feedback = fake) } }
        rule.onNodeWithTag("vote_up_${article.id}").assertIsDisplayed().performClick()
        rule.onNodeWithTag("vote_down_${article.id}").performClick()
        assertEquals(listOf(article.id to 1, article.id to -1), fake.calls)
    }

    @Test fun A95_journalListShowsThumbsOnEveryArticle() {
        val edition = TestEdition.sample()
        val fake = FakeController()
        rule.setContent { SuzetteTheme { JournalScreen(edition, feedback = fake) } }
        edition.articles.take(2).forEach { rule.onNodeWithTag("vote_up_${it.id}").assertExists() }
        rule.onNodeWithTag("vote_down_${edition.articles.first().id}").performClick()
        assertEquals(listOf(edition.articles.first().id to -1), fake.calls)
    }
}
