package com.example.thesuzettetime.ui.horoscope

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import com.example.thesuzettetime.horoscope.HoroscopeDay
import com.example.thesuzettetime.horoscope.HoroscopeResult
import com.example.thesuzettetime.horoscope.HoroscopeSources
import com.example.thesuzettetime.horoscope.WatchItem
import com.example.thesuzettetime.horoscope.WeeklyHoroscope
import com.example.thesuzettetime.radio.RadioService
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.ui.Steampunk
import java.time.LocalDate

/** Shown when the server has no weekly horoscope yet (HTTP 404). */
const val HOROSCOPE_NOT_YET = "La chronique paraît le dimanche"

/** Colour of a day card by mood: sage (favorable), brass (neutre), terracotta (delicat). */
fun moodColor(mood: String): Color = when (mood) {
    "favorable" -> Color(0xFFA9B77A)
    "delicat" -> Color(0xFFD08A62)
    else -> Color(0xFFDCC48C)
}

fun moodLabel(mood: String): String = when (mood) {
    "favorable" -> "Favorable"
    "delicat" -> "Délicat"
    else -> "Neutre"
}

/** Symbol and French name of a domain to watch. */
fun domainSymbol(domain: String): String = when (domain) {
    "travail" -> "⚙"
    "argent" -> "¤"
    "amour" -> "♥"
    "relations" -> "☻"
    "sante" -> "✚"
    "energie" -> "⚡"
    "creativite" -> "✎"
    "voyage" -> "➶"
    else -> "•"
}

fun domainName(domain: String): String = when (domain) {
    "travail" -> "Travail"
    "argent" -> "Argent"
    "amour" -> "Amour"
    "relations" -> "Relations"
    "sante" -> "Santé"
    "energie" -> "Énergie"
    "creativite" -> "Créativité"
    "voyage" -> "Voyage"
    else -> domain.replaceFirstChar { it.uppercase() }
}

private fun levelDots(level: Int): String = "●".repeat(level.coerceIn(1, 3)) + "○".repeat(3 - level.coerceIn(1, 3))

/** Connects [HoroscopeScreen] to the source (server, then the copy kept on the phone) and to the radio player. */
@Composable
fun HoroscopeRoute(settings: Settings, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val result by produceState<HoroscopeResult?>(null, settings.serverUrl, settings.apiToken) {
        value = HoroscopeSources.get(context).load()
    }
    HoroscopeScreen(
        result = result,
        today = LocalDate.now(),
        onListen = { uri, title -> RadioService.playFile(context, uri, title) },
        modifier = modifier,
    )
}

/** The "Horoscope" tab: week of seven day cards, detail of the touched day, then the full chronicle. */
@Composable
fun HoroscopeScreen(
    result: HoroscopeResult?,
    today: LocalDate,
    onListen: (uri: String, title: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("horoscope"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Horoscope de la semaine", style = MaterialTheme.typography.headlineMedium)
        when (result) {
            null -> Text("Chargement de la chronique…", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("horoscope_loading"))
            is HoroscopeResult.NotYet -> Text(HOROSCOPE_NOT_YET, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("horoscope_message"))
            is HoroscopeResult.Unavailable -> Text(result.message, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("horoscope_message"))
            is HoroscopeResult.Loaded -> Week(result, today, onListen)
        }
    }
}

@Composable
private fun Week(result: HoroscopeResult.Loaded, today: LocalDate, onListen: (String, String) -> Unit) {
    val h = result.horoscope
    var selected by rememberSaveable(h.weekStart) {
        mutableStateOf(h.days.firstOrNull { it.date == today.toString() }?.date ?: h.days.firstOrNull()?.date)
    }
    if (h.title.isNotBlank()) Text(h.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("horoscope_title"))
    if (result.offline) Text("Hors ligne : dernière chronique enregistrée.", style = MaterialTheme.typography.labelMedium)

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        h.days.forEach { day ->
            DayCard(day, isToday = day.date == today.toString(), isSelected = day.date == selected, modifier = Modifier.weight(1f)) { selected = day.date }
        }
    }
    h.days.firstOrNull { it.date == selected }?.let { DayDetail(it) }

    HorizontalDivider(color = Steampunk.Brass)
    Chronicle("Chronique occidentale", h.chronicle.western, "chronicle_western")
    Chronicle("Chronique chinoise", h.chronicle.chinese, "chronicle_chinese")
    if (h.disclaimer.isNotBlank()) Text(h.disclaimer, style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("disclaimer"))

    if (result.audioUri != null) {
        Button(onClick = { onListen(result.audioUri, h.title.ifBlank { "Horoscope de la semaine" }) }, Modifier.testTag("listen")) {
            Text("Écouter la chronique")
        }
    } else {
        Text("Audio indisponible pour cette semaine.", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun DayCard(day: HoroscopeDay, isToday: Boolean, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val description = "${day.weekday} ${day.date.takeLast(2)}, ${moodLabel(day.mood)}" + if (isToday) ", aujourd'hui" else ""
    Card(
        modifier = modifier.testTag("day_card_${day.date}").semantics { contentDescription = description }.clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = moodColor(day.mood), contentColor = Steampunk.Ink),
        // The current day is framed in thick ink; a touched day gets a brass frame.
        border = when {
            isToday -> BorderStroke(3.dp, Steampunk.Ink)
            isSelected -> BorderStroke(2.dp, Steampunk.DeepBrass)
            else -> null
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(day.weekday.take(3), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            Text(day.date.takeLast(2), style = MaterialTheme.typography.titleMedium)
            if (isToday) Text("Auj.", style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("today_marker"))
            day.watch.take(3).forEach { w ->
                Text("${domainSymbol(w.domain)}${w.level.coerceIn(1, 3)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("watch_${day.date}_${w.domain}"))
            }
        }
    }
}

@Composable
private fun DayDetail(day: HoroscopeDay) {
    Column(
        Modifier.fillMaxWidth().background(moodColor(day.mood).copy(alpha = 0.35f)).padding(12.dp).testTag("day_detail"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("${day.weekday.replaceFirstChar { it.uppercase() }} ${day.date.takeLast(2)} : ${moodLabel(day.mood)}", style = MaterialTheme.typography.titleMedium)
        if (day.summary.isNotBlank()) Text(day.summary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("day_summary"))
        day.watch.forEach { w -> WatchLine(w) }
    }
}

@Composable
private fun WatchLine(w: WatchItem) {
    Column {
        Text("${domainSymbol(w.domain)} ${domainName(w.domain)}  ${levelDots(w.level)}", style = MaterialTheme.typography.labelLarge)
        if (w.text.isNotBlank()) Text(w.text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Chronicle(title: String, text: String, tag: String) {
    if (text.isBlank()) return
    Column(Modifier.testTag(tag), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        text.split("\n\n").filter { it.isNotBlank() }.forEach { Text(it.trim(), style = MaterialTheme.typography.bodyLarge) }
    }
}
