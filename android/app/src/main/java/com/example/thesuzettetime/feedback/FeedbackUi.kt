package com.example.thesuzettetime.feedback

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.example.thesuzettetime.edition.Article
import com.example.thesuzettetime.settings.feedbackRepository
import com.example.thesuzettetime.ui.Steampunk
import kotlinx.coroutines.launch

/** What the screens need to show and change the votes (a fake in tests). */
interface FeedbackController {
    /** Vote of an article: 1, -1 or 0. */
    fun voteOf(articleId: String): Int
    fun toggle(article: Article, vote: Int)

    /** Reason of the current vote, or null. */
    fun reasonOf(articleId: String): Reason?
    fun setReason(article: Article, vote: Int, reason: Reason?)
}

/** Controller backed by the DataStore of the phone; each change queues the upload to the server. */
@Composable
fun rememberFeedbackController(): FeedbackController {
    val context = LocalContext.current.applicationContext
    val repo = remember(context) { context.feedbackRepository() }
    val votes = repo.votes.collectAsState(emptyMap()).value
    val reasons = repo.reasons.collectAsState(emptyMap()).value
    val scope = rememberCoroutineScope()
    return remember(votes, reasons) {
        object : FeedbackController {
            override fun voteOf(articleId: String) = votes[articleId] ?: 0
            override fun toggle(article: Article, vote: Int) {
                scope.launch {
                    repo.toggle(article, vote)
                    runCatching { FeedbackSync.enqueue(context) } // the vote stays pending if the queue is unavailable
                }
            }
            override fun reasonOf(articleId: String) = reasons[articleId]
            override fun setReason(article: Article, vote: Int, reason: Reason?) {
                scope.launch {
                    if (repo.setReason(article.id, vote, reason)) runCatching { FeedbackSync.enqueue(context) }
                }
            }
        }
    }
}

/**
 * The two thumbs. The chosen one is filled, the other one stays an outline.
 * A new vote is saved at once and opens the drop-down list of reasons; closing it keeps the vote without reason.
 */
@Composable
fun FeedbackButtons(article: Article, controller: FeedbackController, modifier: Modifier = Modifier) {
    val vote = controller.voteOf(article.id)
    // Sense (1 or -1) the list is open for, 0 when closed
    var asking by remember(article.id) { mutableIntStateOf(0) }
    fun press(thumb: Int) {
        asking = if (controller.voteOf(article.id) == thumb) 0 else thumb // the same thumb again cancels
        controller.toggle(article, thumb)
    }
    Column(modifier) {
        Box {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Thumb("👍", "J'aime cet article", vote == 1, "vote_up_${article.id}") { press(1) }
                Thumb("👎", "Je n'aime pas cet article", vote == -1, "vote_down_${article.id}") { press(-1) }
            }
            if (asking != 0) {
                ReasonMenu(article.id, asking, onDismiss = { asking = 0 }) { reason ->
                    controller.setReason(article, asking, reason)
                    asking = 0
                }
            }
        }
        controller.reasonOf(article.id)?.takeIf { it.vote == vote }?.let { reason ->
            Text(
                "${if (vote > 0) "👍" else "👎"} · ${reason.label}", Modifier.testTag("reason_label_${article.id}"),
                style = MaterialTheme.typography.labelMedium, fontStyle = FontStyle.Italic, color = Steampunk.Copper,
            )
            reason.note?.let {
                Text(
                    it, Modifier.testTag("reason_note_${article.id}"),
                    style = MaterialTheme.typography.labelMedium, fontStyle = FontStyle.Italic,
                )
            }
        }
    }
}

/** Drop-down list of the reasons of one sense: pick one (or none), then "Valider". */
@Composable
private fun ReasonMenu(articleId: String, vote: Int, onDismiss: () -> Unit, onValidate: (Reason?) -> Unit) {
    var chosen by remember(vote) { mutableStateOf<Reason?>(null) }
    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismiss,
        modifier = Modifier.background(Steampunk.Paper).border(1.dp, Steampunk.Brass).testTag("reason_menu_$articleId"),
    ) {
        Text(
            "Pourquoi ? (facultatif)", Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        HorizontalDivider(color = Steampunk.Brass)
        (Reason.forVote(vote) + null).forEach { reason ->
            DropdownMenuItem(
                text = { Text(reason?.label ?: "Sans raison", style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = { RadioButton(selected = chosen == reason, onClick = null) },
                onClick = { chosen = reason },
                modifier = Modifier.testTag("reason_${articleId}_${reason?.id ?: "none"}").semantics { selected = chosen == reason },
            )
        }
        HorizontalDivider(color = Steampunk.Brass)
        Button(
            onClick = { onValidate(chosen) },
            modifier = Modifier.align(Alignment.End).padding(horizontal = 12.dp, vertical = 4.dp).testTag("reason_ok_$articleId"),
        ) { Text("Valider") }
    }
}

@Composable
private fun Thumb(label: String, description: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val m = Modifier.testTag(tag).semantics { contentDescription = description }
    if (selected) Button(onClick, m) { Text(label) } else OutlinedButton(onClick, m) { Text(label) }
}
