package com.example.thesuzettetime.feedback

import android.app.Application
import android.view.KeyEvent
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** A-330 to A-337: optional reason of a vote (drop-down list, storage, upload). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h2400dp")
class FeedbackReasonTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("r.preferences_pb").also { it.delete() } }
    }
    private lateinit var repo: FeedbackRepository
    private val article: Article = TestEdition.sample().articles.first()
    private val id = article.id
    private val day = LocalDate.of(2026, 12, 31)

    @Before fun setUp() {
        repo = FeedbackRepository(store)
    }

    @After fun tearDown() = scope.cancel()

    /** Same rules as the real controller, kept in Compose state. */
    private class StateController : FeedbackController {
        val votes = mutableStateMapOf<String, Int>()
        val reasons = mutableStateMapOf<String, Reason>()
        override fun voteOf(articleId: String) = votes[articleId] ?: 0
        override fun reasonOf(articleId: String) = reasons[articleId]
        override fun toggle(article: Article, vote: Int) {
            votes[article.id] = if (votes[article.id] == vote) 0 else vote
            reasons.remove(article.id)
        }
        override fun setReason(article: Article, vote: Int, reason: Reason?) {
            if (reason == null) reasons.remove(article.id) else reasons[article.id] = reason
        }
    }

    private fun showArticle(c: FeedbackController) = rule.setContent { SuzetteTheme { ArticleScreen(article, feedback = c) } }
    private fun tap(tag: String) = rule.onNodeWithTag(tag).performScrollTo().performClick()
    private fun thumb(name: String) = rule.onNodeWithTag("vote_${name}_$id").performScrollTo().performClick()
    private fun menuOpen() = rule.onNodeWithTag("reason_menu_$id")

    /** Back key on the popup window of the list, as the user closing it. */
    private fun pressBack() {
        val view = (menuOpen().fetchSemanticsNode().root as ViewRootForTest).view.rootView
        rule.runOnUiThread {
            view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        rule.waitForIdle()
    }

    @Test fun A330_reasonsMatchTheContract() {
        assertEquals(
            listOf(
                "pas_mon_sujet=pas mon sujet", "trop_court=trop court", "manque_contexte=pas assez de contexte",
                "superficiel=superficiel", "confus=confus ou mal expliqué", "partial=partial", "liste=liste", "pub=pub",
                "deja_vu=déjà vu", "trop_loin=trop loin de moi",
            ),
            Reason.forVote(-1).map { "${it.id}=${it.label}" },
        )
        assertEquals(
            listOf(
                "bon_sujet=bon sujet", "interessant=intéressant", "complet=complet", "original=original",
                "instructif=instructif", "bien_raconte=bien raconté", "utile=utile au quotidien", "leger=léger",
            ),
            Reason.forVote(1).map { "${it.id}=${it.label}" },
        )
    }

    @Test fun A330_eachThumbOpensItsOwnList() {
        val c = StateController()
        showArticle(c)
        menuOpen().assertDoesNotExist()
        thumb("down")
        assertEquals(-1, c.voteOf(id)) // saved at once
        menuOpen().assertExists()
        Reason.forVote(-1).forEach { rule.onNodeWithTag("reason_${id}_${it.id}").assertExists() }
        Reason.forVote(1).forEach { rule.onNodeWithTag("reason_${id}_${it.id}").assertDoesNotExist() }
        rule.onNodeWithTag("reason_${id}_none").assertIsSelected()
        pressBack()
        thumb("up")
        Reason.forVote(1).forEach { rule.onNodeWithTag("reason_${id}_${it.id}").assertExists() }
        rule.onNodeWithTag("reason_${id}_liste").assertDoesNotExist()
        rule.onNodeWithTag("reason_${id}_none").assertExists()
    }

    @Test fun A331_reasonIsKeptOnlyAfterValider() {
        val c = StateController()
        showArticle(c)
        thumb("down")
        tap("reason_${id}_pub")
        tap("reason_${id}_liste") // one reason only
        rule.onNodeWithTag("reason_${id}_liste").assertIsSelected()
        assertNull(c.reasonOf(id)) // nothing before "Valider"
        tap("reason_ok_$id")
        menuOpen().assertDoesNotExist()
        assertEquals(Reason.LIST, c.reasonOf(id))
        rule.onNodeWithText("👎 · liste").assertExists()
    }

    @Test fun A331_closingTheListKeepsTheVoteWithoutReason() {
        val c = StateController()
        showArticle(c)
        thumb("up")
        tap("reason_${id}_complet")
        pressBack()
        menuOpen().assertDoesNotExist()
        assertEquals(1, c.voteOf(id))
        assertNull(c.reasonOf(id))
        rule.onNodeWithTag("reason_label_$id").assertDoesNotExist()
    }

    @Test fun A332_sameThumbCancelsWithoutListAndChangingThumbErasesTheReason() {
        val c = StateController()
        showArticle(c)
        thumb("down")
        tap("reason_${id}_pub")
        tap("reason_ok_$id")
        thumb("up")
        rule.onNodeWithTag("reason_label_$id").assertDoesNotExist()
        pressBack()
        thumb("up")
        menuOpen().assertDoesNotExist()
        assertEquals(0, c.voteOf(id))
    }

    @Test fun A332_repositoryDropsTheReasonWithTheVote() = runBlocking {
        repo.toggle(article, -1, day)
        assertTrue(repo.setReason(id, -1, Reason.LIST))
        assertEquals(mapOf(id to Reason.LIST), repo.reasons.first())
        repo.toggle(article, 1, day)
        assertTrue(repo.reasons.first().isEmpty())
        assertNull(repo.pending().single().raison)
        assertFalse(repo.setReason(id, -1, Reason.AD)) // the vote is no longer a thumbs down
        repo.setReason(id, 1, Reason.LIGHT)
        repo.toggle(article, 1, day) // cancel
        assertNull(repo.pending().single().raison)
        assertFalse(repo.setReason(id, 1, Reason.LIGHT))
    }

    @Test fun A333_noteTellsWhatTheReasonChanges() {
        val c = StateController()
        showArticle(c)
        fun choose(sense: String, reason: Reason) {
            thumb(sense)
            tap("reason_${id}_${reason.id}")
            tap("reason_ok_$id")
        }
        choose("down", Reason.LIST)
        rule.onNodeWithText("Noté : la forme, pas le sujet. La rubrique ne baisse pas.").assertExists()
        choose("up", Reason.COMPLETE)
        rule.onNodeWithText("Noté : la forme, pas le sujet. La rubrique ne monte pas.").assertExists()
        choose("down", Reason.ALREADY_SEEN)
        rule.onNodeWithText("Noté, sans effet sur les rubriques.").assertExists()
        rule.onNodeWithText("👎 · déjà vu").assertExists()
        choose("up", Reason.GOOD_TOPIC)
        rule.onNodeWithText("👍 · bon sujet").assertExists()
        rule.onNodeWithTag("reason_note_$id").assertDoesNotExist()
        assertEquals("Noté, sans effet sur les rubriques.", Reason.TOO_FAR.note)
    }

    @Test fun A334_reasonAndShortTitleAreSent() = runBlocking {
        val long = article.copy(title = "a".repeat(199) + "😀" + "b".repeat(50))
        val server = FakeServer { 200 to "{}".toByteArray() }
        fun lastBody() = Json.parseToJsonElement(server.requests.last().body).jsonObject
        try {
            val client = ApiClient(server.url, "tok")
            repo.toggle(long, -1, day)
            FeedbackSync.sendPending(repo, client)
            assertFalse("raison" in lastBody())
            assertEquals("a".repeat(199), lastBody()["titre"]!!.jsonPrimitive.content)
            assertTrue(repo.setReason(id, -1, Reason.LACKS_CONTEXT))
            FeedbackSync.sendPending(repo, client) // the reason is sent in turn
            assertEquals("manque_contexte", lastBody()["raison"]!!.jsonPrimitive.content)
            assertTrue(repo.pending().isEmpty())
            assertFalse(repo.setReason(id, -1, Reason.LACKS_CONTEXT)) // unchanged: nothing to send
        } finally { server.stop() }
    }

    @Test fun A335_reasonAddedDuringAnUploadIsNotLost() = runBlocking {
        repo.toggle(article, -1, day)
        val inFlight = repo.pending().single()
        repo.setReason(id, -1, Reason.LIST) // chosen while the vote without reason is being sent
        repo.markSent(inFlight)
        assertEquals("liste", repo.pending().single().raison)
    }

    @Test fun A336_votesStoredBeforeTheReasonsAreStillRead() = runBlocking {
        val old = """{"$id":{"articleId":"$id","vote":1,"date":"2026-12-20","theme":"t","source":"s","pending":true}}"""
        store.edit { it[stringPreferencesKey("votes")] = old }
        assertEquals(mapOf(id to 1), repo.votes.first())
        assertTrue(repo.reasons.first().isEmpty())
        val body = FeedbackSync.body(repo.pending().single())
        assertFalse("raison" in body || "titre" in body)
    }

    @Test fun A337_frontPageOpensTheSameList() {
        val c = StateController()
        rule.setContent { SuzetteTheme { JournalScreen(TestEdition.sample(), feedback = c) } }
        rule.onNodeWithTag("vote_down_$id").performClick()
        tap("reason_${id}_trop_court")
        tap("reason_ok_$id")
        assertEquals(Reason.TOO_SHORT, c.reasonOf(id))
        rule.onNodeWithTag("reason_label_$id", useUnmergedTree = true).assertExists()
    }
}
