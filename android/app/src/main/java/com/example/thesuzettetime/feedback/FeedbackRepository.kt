package com.example.thesuzettetime.feedback

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.thesuzettetime.edition.Article
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

/**
 * A thumbs up (1) or thumbs down (-1) on an article (F28). 0 cancels a vote already sent to the server.
 * [pending] is true until the server has acknowledged it (the upload is retried when offline).
 */
@Serializable
data class Vote(
    val articleId: String,
    val vote: Int,
    val date: String,
    val theme: String,
    val source: String,
    val pending: Boolean = true,
    /** Identifier of the optional [Reason]; votes stored before the reasons have none. */
    val raison: String? = null,
    /** Title of the article, at most [TITLE_MAX] characters. */
    val titre: String = "",
)

const val TITLE_MAX = 200

/** Cuts a title to [TITLE_MAX] characters without splitting a surrogate pair. */
private fun shortTitle(title: String): String {
    val cut = title.take(TITLE_MAX)
    return if (cut.isNotEmpty() && cut.last().isHighSurrogate()) cut.dropLast(1) else cut
}

/**
 * Votes kept on the phone in a preferences DataStore (no Room table, no migration).
 * Pressing the same thumb again cancels the vote.
 */
class FeedbackRepository(private val store: DataStore<Preferences>) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun decode(p: Preferences): Map<String, Vote> =
        p[KEY]?.let { runCatching { json.decodeFromString<Map<String, Vote>>(it) }.getOrNull() } ?: emptyMap()

    /** Current vote (1, -1) of each article; cancelled votes are left out. */
    val votes: Flow<Map<String, Int>> =
        store.data.map { p -> decode(p).filterValues { it.vote != 0 }.mapValues { it.value.vote } }

    /** Reason of each voted article that has one. */
    val reasons: Flow<Map<String, Reason>> = store.data.map { p ->
        decode(p).mapNotNull { (id, v) -> Reason.byId(v.raison)?.let { id to it } }.toMap()
    }

    /** Sets or toggles the vote of [article]; returns the new vote (0 = none). */
    suspend fun toggle(article: Article, vote: Int, today: LocalDate = LocalDate.now()): Int {
        require(vote == 1 || vote == -1)
        var result = 0
        store.edit { p ->
            val all = decode(p).toMutableMap()
            val old = all[article.id]?.vote ?: 0
            result = if (old == vote) 0 else vote
            all[article.id] = Vote(
                article.id, result, today.toString(), article.theme, article.source,
                pending = true, titre = shortTitle(article.title),
            )
            p[KEY] = json.encodeToString(all)
        }
        return result
    }

    /**
     * Sets (or removes, with null) the reason of the current vote of [articleId], if that vote is still [vote].
     * Returns true when something changed and has to be sent again.
     */
    suspend fun setReason(articleId: String, vote: Int, reason: Reason?): Boolean {
        require(reason == null || reason.vote == vote)
        var changed = false
        store.edit { p ->
            val all = decode(p).toMutableMap()
            val now = all[articleId] ?: return@edit
            if (vote == 0 || now.vote != vote || now.raison == reason?.id) return@edit
            all[articleId] = now.copy(raison = reason?.id, pending = true)
            p[KEY] = json.encodeToString(all)
            changed = true
        }
        return changed
    }

    suspend fun pending(): List<Vote> = decode(store.data.first()).values.filter { it.pending }

    /** Marks [sent] as acknowledged, unless the user changed the vote or its reason meanwhile. Cancelled votes are then forgotten. */
    suspend fun markSent(sent: Vote) {
        store.edit { p ->
            val all = decode(p).toMutableMap()
            val now = all[sent.articleId] ?: return@edit
            if (now.vote != sent.vote || now.raison != sent.raison) return@edit
            if (now.vote == 0) all.remove(sent.articleId) else all[sent.articleId] = now.copy(pending = false)
            p[KEY] = json.encodeToString(all)
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("votes")
    }
}
