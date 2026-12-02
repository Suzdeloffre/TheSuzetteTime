package com.example.thesuzettetime.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.example.thesuzettetime.edition.Edition

/** The front page: up to [maxArticles] articles (title, excerpt, source, theme) and the horoscope box. */
@Composable
fun JournalScreen(edition: Edition, maxArticles: Int = 6, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxWidth().testTag("journal"),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("The Suzette Time", style = MaterialTheme.typography.headlineLarge)
            Text(edition.date, style = MaterialTheme.typography.labelMedium)
            HorizontalDivider(Modifier.padding(top = 8.dp), color = Steampunk.Brass, thickness = 2.dp)
        }
        items(edition.articles.take(maxArticles), key = { it.id }) { a ->
            Column(Modifier.fillMaxWidth()) {
                Text(a.theme.replace('_', ' ').uppercase(), style = MaterialTheme.typography.labelMedium, color = Steampunk.Copper)
                Text(a.title, style = MaterialTheme.typography.titleLarge)
                Text(a.excerpt, style = MaterialTheme.typography.bodyLarge)
                Text(a.source, style = MaterialTheme.typography.labelMedium)
                HorizontalDivider(Modifier.padding(top = 8.dp), color = Steampunk.Brass.copy(alpha = 0.5f))
            }
        }
        edition.horoscope?.let { h ->
            item {
                OutlinedCard(border = BorderStroke(2.dp, Steampunk.Brass)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Horoscope", style = MaterialTheme.typography.titleMedium)
                        if (h.western.isNotBlank()) Text(h.western, style = MaterialTheme.typography.bodyMedium)
                        if (h.chinese.isNotBlank()) Text(h.chinese, style = MaterialTheme.typography.bodyMedium)
                        Text(h.disclaimer, style = MaterialTheme.typography.labelMedium, fontStyle = FontStyle.Italic)
                    }
                }
            }
        }
    }
}
