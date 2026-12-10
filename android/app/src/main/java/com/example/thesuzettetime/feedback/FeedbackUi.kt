package com.example.thesuzettetime.feedback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.thesuzettetime.edition.Article
import com.example.thesuzettetime.settings.feedbackRepository
import kotlinx.coroutines.launch

/** What the screens need to show and change the votes (a fake in tests). */
interface FeedbackController {
    /** Vote of an article: 1, -1 or 0. */
    fun voteOf(articleId: String): Int
    fun toggle(article: Article, vote: Int)
}

/** Controller backed by the DataStore of the phone; each change queues the upload to the server. */
@Composable
fun rememberFeedbackController(): FeedbackController {
    val context = LocalContext.current.applicationContext
    val repo = remember(context) { context.feedbackRepository() }
    val votes = repo.votes.collectAsState(emptyMap()).value
    val scope = rememberCoroutineScope()
    return remember(votes) {
        object : FeedbackController {
            override fun voteOf(articleId: String) = votes[articleId] ?: 0
            override fun toggle(article: Article, vote: Int) {
                scope.launch {
                    repo.toggle(article, vote)
                    runCatching { FeedbackSync.enqueue(context) } // the vote stays pending if the queue is unavailable
                }
            }
        }
    }
}

/** The two thumbs. The chosen one is filled, the other one stays an outline. */
@Composable
fun FeedbackButtons(article: Article, controller: FeedbackController, modifier: Modifier = Modifier) {
    val vote = controller.voteOf(article.id)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Thumb("👍", "J'aime cet article", vote == 1, "vote_up_${article.id}") { controller.toggle(article, 1) }
        Thumb("👎", "Je n'aime pas cet article", vote == -1, "vote_down_${article.id}") { controller.toggle(article, -1) }
    }
}

@Composable
private fun Thumb(label: String, description: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val m = Modifier.testTag(tag).semantics { contentDescription = description }
    if (selected) Button(onClick, m) { Text(label) } else OutlinedButton(onClick, m) { Text(label) }
}
