package com.example.thesuzettetime.ui.reports

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.thesuzettetime.ui.Steampunk

/** Where reports come from. The server-backed implementation is provided by the network layer. */
interface ReportSource {
    /** Report dates (AAAA-MM-JJ), in any order. */
    suspend fun dates(): List<String>

    /** Markdown of the report of [date], or null if unavailable. */
    suspend fun markdown(date: String): String?
}

/** In-memory source, for tests and previews. */
class FakeReportSource(private val reports: Map<String, String>) : ReportSource {
    override suspend fun dates(): List<String> = reports.keys.toList()
    override suspend fun markdown(date: String): String? = reports[date]
}

/** Light Markdown to plain text: no styling, just readable lines. */
object MarkdownPlain {
    fun convert(md: String): String = md.lines().joinToString("\n") { raw ->
        var l = raw.trimEnd()
        l = l.replace(Regex("^#{1,6}\\s*"), "")
        l = l.replace(Regex("^(\\s*)[-*+]\\s+"), "$1• ")
        l = l.replace(Regex("\\*\\*(.+?)\\*\\*"), "$1").replace(Regex("__(.+?)__"), "$1")
        l = l.replace(Regex("`([^`]*)`"), "$1")
        l = l.replace(Regex("\\[([^\\]]+)]\\(([^)]+)\\)"), "$1 ($2)")
        l
    }.trim()
}

/** Opens the Android share sheet with the report text. */
fun shareReport(context: Context, date: String, markdown: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "Rapport The Suzette Time du $date")
        .putExtra(Intent.EXTRA_TEXT, markdown)
    context.startActivity(Intent.createChooser(send, "Partager le rapport").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Reports screen (A-37): list by date (newest first), plain-text reading in Special Elite, share button. */
@Composable
fun ReportsScreen(source: ReportSource, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf<String?>(null) }
    val dates by produceState<List<String>?>(null, source) { value = runCatching { source.dates() }.getOrDefault(emptyList()).sortedDescending() }

    val day = selected
    if (day == null) {
        Column(modifier.fillMaxSize().padding(16.dp).testTag("reports_list")) {
            Text("Rapports", style = MaterialTheme.typography.headlineMedium)
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Steampunk.Brass, thickness = 2.dp)
            when {
                dates == null -> Text("Chargement…", style = MaterialTheme.typography.bodyLarge)
                dates!!.isEmpty() -> Text("Aucun rapport pour le moment.", style = MaterialTheme.typography.bodyLarge)
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(dates!!, key = { it }) { d ->
                        Text(
                            d, Modifier.fillMaxWidth().clickable { selected = d }.padding(vertical = 12.dp),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        HorizontalDivider(color = Steampunk.Brass.copy(alpha = 0.5f))
                    }
                }
            }
        }
    } else {
        val md by produceState<String?>(null, day) {
            value = runCatching { source.markdown(day) }.getOrNull() ?: "Rapport indisponible."
        }
        Column(modifier.fillMaxSize().padding(16.dp).testTag("report_view")) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { selected = null }) { Text("Retour") }
                Button(enabled = md != null, onClick = { md?.let { shareReport(context, day, it) } }) { Text("Partager") }
            }
            Text("Rapport du $day", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 8.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(
                    md?.let(MarkdownPlain::convert) ?: "Chargement…",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Steampunk.ReportFont),
                )
            }
        }
    }
}
