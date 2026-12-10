package com.example.thesuzettetime.ui.article

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.thesuzettetime.edition.Article
import com.example.thesuzettetime.feedback.FeedbackButtons
import com.example.thesuzettetime.feedback.FeedbackController
import com.example.thesuzettetime.feedback.rememberFeedbackController
import com.example.thesuzettetime.ui.DossierBadge
import com.example.thesuzettetime.ui.LongArticleBody
import com.example.thesuzettetime.ui.Steampunk
import com.example.thesuzettetime.ui.longParagraphs
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Opens [url] in the browser. Only http(s) links are accepted. */
fun openInBrowser(context: Context, url: String) {
    val uri = Uri.parse(url)
    if (uri.scheme != "http" && uri.scheme != "https") return
    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

object ArticleDates {
    private val fmt = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH)

    /** "2026-12-02T18:00:00+01:00" -> "mercredi 2 décembre 2026"; unparsable values are returned as they are. */
    fun format(iso: String?, zone: ZoneId = ZoneId.of("Europe/Paris")): String? {
        if (iso.isNullOrBlank()) return null
        return runCatching { fmt.format(OffsetDateTime.parse(iso).atZoneSameInstant(zone)) }.getOrDefault(iso)
    }
}

/** Article page (F10, F11): excerpt, source, date, paywall badge and the "Lire l'original" button. */
@Composable
fun ArticleScreen(
    article: Article,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    onOpenOriginal: (String) -> Unit = {},
    feedback: FeedbackController = rememberFeedbackController(),
) {
    val context = LocalContext.current
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("article"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedButton(onClick = onBack) { Text("Retour à la une") }
        Text(article.theme.replace('_', ' ').uppercase(), style = MaterialTheme.typography.labelMedium, color = Steampunk.Copper)
        Text(article.title, style = MaterialTheme.typography.headlineMedium)
        HorizontalDivider(color = Steampunk.Brass, thickness = 2.dp)
        val date = ArticleDates.format(article.publishedAt)
        Text(listOfNotNull(article.source, date).joinToString(" · "), style = MaterialTheme.typography.labelLarge)
        if (article.paywall) {
            Text("Article payant", style = MaterialTheme.typography.labelLarge, color = Steampunk.Wax, modifier = Modifier.testTag("paywall_badge"))
        }
        if (article.dossier in 1..3) DossierBadge(article.dossier, Modifier.testTag("dossier_${article.id}"))
        if (article.longParagraphs().isNotEmpty()) LongArticleBody(article, MaterialTheme.typography.bodyLarge)
        else Text(article.excerpt, style = MaterialTheme.typography.bodyLarge)
        if (article.alsoCoveredBy.isNotEmpty()) {
            Text("Aussi traité par : " + article.alsoCoveredBy.joinToString(", "), style = MaterialTheme.typography.labelMedium)
        }
        Button(onClick = {
            openInBrowser(context, article.url)
            onOpenOriginal(article.url)
        }) { Text("Lire l'original") }
        FeedbackButtons(article, feedback)
    }
}
