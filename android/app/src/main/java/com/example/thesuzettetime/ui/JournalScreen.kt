package com.example.thesuzettetime.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.thesuzettetime.edition.Article
import com.example.thesuzettetime.edition.shownSummary
import com.example.thesuzettetime.edition.Edition
import com.example.thesuzettetime.edition.FollowUp
import com.example.thesuzettetime.edition.Horoscope
import com.example.thesuzettetime.edition.Weather
import com.example.thesuzettetime.feedback.FeedbackButtons
import com.example.thesuzettetime.feedback.FeedbackController
import com.example.thesuzettetime.feedback.rememberFeedbackController
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Old-style French date: "Jeudi 3 décembre 2026". Unparsable values are returned as they are. */
fun journalDate(iso: String): String = runCatching {
    DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH).format(LocalDate.parse(iso))
        .replaceFirstChar { it.uppercase() }
}.getOrDefault(iso)

/** "lundi 7 décembre" (no year) for the follow-up mention; unparsable values are returned as they are. */
fun shortFrenchDate(iso: String): String = runCatching {
    DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH).format(LocalDate.parse(iso))
}.getOrDefault(iso)

/** "D'après A, B et C", or null without any named source. */
fun sourcesLine(sources: List<String>): String? {
    val names = sources.filter { it.isNotBlank() }
    return when (names.size) {
        0 -> null
        1 -> "D'après ${names[0]}"
        else -> "D'après ${names.dropLast(1).joinToString(", ")} et ${names.last()}"
    }
}

/** "Suite de l'article du lundi 7 décembre : titre", or null when the article continues nothing. */
fun followUpLine(f: FollowUp?): String? {
    if (f == null || (f.date.isBlank() && f.title.isBlank())) return null
    val day = if (f.date.isBlank()) "" else " du ${shortFrenchDate(f.date)}"
    return "Suite de l'article$day" + if (f.title.isBlank()) "" else " : ${f.title}"
}

/** Long version paragraphs of an article (V2), empty for a V1 article. */
fun Article.longParagraphs(): List<String> = longSummary?.paragraphs?.filter { it.isNotBlank() }.orEmpty()

/** Dossiers (rank 1 to 3) first, in rank order, then the other articles in their original order. V1: unchanged. */
fun orderedForFrontPage(articles: List<Article>): List<Article> =
    articles.filter { it.dossier in 1..3 }.sortedBy { it.dossier } + articles.filter { it.dossier !in 1..3 }

/** "Dossier n° 1" stamp, brass framed, shown above the title of a feature article. */
@Composable
fun DossierBadge(rank: Int, modifier: Modifier = Modifier) {
    Text(
        "Dossier n° $rank", modifier.border(BorderStroke(1.dp, Steampunk.DeepBrass)).padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelLarge, color = Steampunk.Wax,
    )
}

/** Follow-up mention, long paragraphs, author line and sources of a V2 article. */
@Composable
fun LongArticleBody(a: Article, bodyStyle: androidx.compose.ui.text.TextStyle) {
    Column(Modifier.fillMaxWidth().testTag("long_${a.id}"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        followUpLine(a.followUp)?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, fontStyle = FontStyle.Italic, color = Steampunk.Copper, modifier = Modifier.testTag("follow_up_${a.id}"))
        }
        a.longSummary?.author?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, fontStyle = FontStyle.Italic, modifier = Modifier.testTag("author_${a.id}"))
        }
        a.longParagraphs().forEach { Text(it, style = bodyStyle) }
        sourcesLine(a.longSummary?.sources.orEmpty())?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, fontStyle = FontStyle.Italic, modifier = Modifier.testTag("sources_${a.id}"))
        }
    }
}

/** Paper-like background: aged paper with darker edges. */
private fun Modifier.agedPaper(): Modifier = this.background(Steampunk.Paper).drawBehind {
    drawRect(
        Brush.verticalGradient(listOf(Steampunk.AgedPaper.copy(alpha = 0.55f), Steampunk.Paper.copy(alpha = 0f), Steampunk.AgedPaper.copy(alpha = 0.45f))),
        size = Size(size.width, size.height),
    )
    drawRect(Steampunk.DeepBrass.copy(alpha = 0.10f), topLeft = Offset(0f, 0f), size = Size(6f, size.height))
}

/**
 * The front page, as a steampunk paper: masthead, old-style date, rubrics, ruled columns
 * (two columns from 600 dp wide), weather box and horoscope box (entertainment notice).
 * All sizes are in dp/sp and nothing has a fixed height, so it follows the system text size (A-49).
 */
@Composable
fun JournalScreen(
    edition: Edition,
    maxArticles: Int = 6,
    modifier: Modifier = Modifier,
    onArticleClick: (Article) -> Unit = {},
    feedback: FeedbackController = rememberFeedbackController(),
) {
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val articles = orderedForFrontPage(edition.articles).take(maxArticles)
    LazyColumn(
        modifier = modifier.fillMaxWidth().agedPaper().testTag("journal"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Masthead(edition.date) }
        articles.firstOrNull()?.let { lead -> item(key = lead.id) { ArticleBlock(lead, true, onArticleClick, feedback) } }
        val rest = articles.drop(1)
        if (wide) {
            items2(rest.chunked(2)) { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEachIndexed { i, a ->
                        if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Steampunk.Brass))
                        Box(Modifier.weight(1f)) { ArticleBlock(a, false, onArticleClick, feedback) }
                    }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
        } else {
            items2(rest) { a -> ArticleBlock(a, false, onArticleClick, feedback) }
        }
        if (edition.weather != null || edition.horoscope != null) {
            item {
                if (wide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        edition.weather?.let { Box(Modifier.weight(1f)) { WeatherBox(it) } }
                        edition.horoscope?.let { Box(Modifier.weight(1f)) { HoroscopeBox(it) } }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        edition.weather?.let { WeatherBox(it) }
                        edition.horoscope?.let { HoroscopeBox(it) }
                    }
                }
            }
        }
    }
}

private fun <T> LazyListScope.items2(list: List<T>, content: @Composable (T) -> Unit) {
    items(list.size) { content(list[it]) }
}

@Composable
private fun Masthead(date: String) {
    Column(Modifier.fillMaxWidth().testTag("masthead")) {
        HorizontalDivider(color = Steampunk.Ink, thickness = 3.dp)
        Text(
            "The Suzette Time", Modifier.fillMaxWidth().padding(vertical = 4.dp),
            style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center,
        )
        HorizontalDivider(color = Steampunk.Ink, thickness = 1.dp)
        Text(
            "${journalDate(date)}  ·  Édition du matin", Modifier.fillMaxWidth().padding(vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, fontStyle = FontStyle.Italic,
        )
        HorizontalDivider(color = Steampunk.Brass, thickness = 2.dp)
    }
}

@Composable
private fun ArticleBlock(a: Article, lead: Boolean, onClick: (Article) -> Unit, feedback: FeedbackController) {
    Column(Modifier.fillMaxWidth().clickable { onClick(a) }.testTag("article_${a.id}")) {
        if (a.dossier in 1..3) DossierBadge(a.dossier, Modifier.testTag("dossier_${a.id}"))
        Text(a.theme.replace('_', ' ').uppercase(), style = MaterialTheme.typography.labelMedium, color = Steampunk.Copper)
        Text(a.title, style = if (lead) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge)
        if (a.longParagraphs().isNotEmpty()) LongArticleBody(a, MaterialTheme.typography.bodyLarge)
        else Text(a.excerpt, style = MaterialTheme.typography.bodyLarge)
        a.shownSummary()?.let { sum ->
            Text(sum.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp).testTag("summary_${a.id}"))
            Text(
                sum.credit(), style = MaterialTheme.typography.labelSmall, fontStyle = FontStyle.Italic,
                modifier = Modifier.testTag("summary_credit_${a.id}"),
            )
        }
        Text(a.source + if (a.paywall) " · payant" else "", style = MaterialTheme.typography.labelMedium, fontStyle = FontStyle.Italic)
        FeedbackButtons(a, feedback, Modifier.padding(top = 4.dp))
        HorizontalDivider(Modifier.padding(top = 8.dp), color = Steampunk.Brass.copy(alpha = 0.6f))
    }
}

@Composable
private fun Box2(content: @Composable () -> Unit) = Box(Modifier.border(BorderStroke(2.dp, Steampunk.Brass)).padding(12.dp)) { content() }

@Composable
private fun WeatherBox(w: Weather) {
    Box2 {
        Column(Modifier.fillMaxWidth().testTag("weather_box")) {
            Text("Météo · ${w.place}", style = MaterialTheme.typography.titleMedium)
            Text(w.summaryFr, style = MaterialTheme.typography.bodyMedium)
            Text(
                "De %.0f° à %.0f°".format(Locale.FRENCH, w.tMin, w.tMax) +
                    if (w.precipMm > 0) ", pluie %.1f mm".format(Locale.FRENCH, w.precipMm) else "",
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun HoroscopeBox(h: Horoscope) {
    Box2 {
        Column(Modifier.fillMaxWidth().testTag("horoscope_box")) {
            Text("Horoscope", style = MaterialTheme.typography.titleMedium)
            if (h.western.isNotBlank()) Text(h.western, style = MaterialTheme.typography.bodyMedium)
            if (h.chinese.isNotBlank()) Text(h.chinese, style = MaterialTheme.typography.bodyMedium)
            Text(
                h.disclaimer.ifBlank { "Divertissement, rédigé par l'IA" },
                style = MaterialTheme.typography.labelMedium, fontStyle = FontStyle.Italic,
            )
        }
    }
}
