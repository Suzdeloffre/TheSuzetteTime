package com.example.thesuzettetime.ui.radio

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.thesuzettetime.ui.Steampunk
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * What the radio screen shows. [subtitle] is already resolved from the playback position (see SubtitleTrack).
 * [durationsS] is parallel to [titles] (seconds, 0 or missing = unknown).
 */
data class RadioScreenState(
    val titles: List<String> = emptyList(),
    val index: Int = 0,
    val playing: Boolean = false,
    val speed: Float = 1f,
    val subtitle: String? = null,
    val durationsS: List<Double> = emptyList(),
)

/** Needle angle in degrees for section [index] of [count]: the dial spans -120 to +120 degrees from the top. */
fun needleAngle(index: Int, count: Int): Float =
    if (count <= 1) 0f else -120f + 240f * index.coerceIn(0, count - 1) / (count - 1)

/** "45 s", "3 min", "3 min 20 s" (French, rounded to the second); blank for an unknown duration. */
fun formatDuration(seconds: Double): String {
    val total = Math.round(seconds).toInt()
    if (total <= 0) return ""
    val min = total / 60
    val sec = total % 60
    return when {
        min == 0 -> "$sec s"
        sec == 0 -> "$min min"
        else -> "$min min $sec s"
    }
}

/**
 * Brass radio set. From top to bottom: the player (dial, current rubric, controls), then the synchronised
 * subtitles BELOW the player (never over it), then the list of rubrics with the current one highlighted (F38).
 */
@Composable
fun RadioScreen(
    state: RadioScreenState,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onSpeed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().background(Steampunk.Paper).verticalScroll(rememberScrollState()).padding(16.dp).testTag("radio_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("La radio", style = MaterialTheme.typography.headlineMedium)
        Column(
            Modifier.fillMaxWidth().border(BorderStroke(2.dp, Steampunk.Brass)).padding(12.dp).testTag("radio_player"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RadioDial(state.titles.size, state.index, Modifier.fillMaxWidth(0.9f).aspectRatio(1.5f))
            HorizontalDivider(color = Steampunk.Brass, thickness = 2.dp)
            Text(
                state.titles.getOrNull(state.index) ?: "Radio à l'arrêt",
                style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.testTag("radio_section"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onToggle) { Text(if (state.playing) "Pause" else "Reprendre") }
                Button(onClick = onNext) { Text("Rubrique suivante") }
                OutlinedButton(onClick = onSpeed) { Text("x${state.speed}") }
            }
        }
        // Placed after the player in the column: the subtitles can never overlap it.
        Box(
            Modifier.fillMaxWidth().heightIn(min = 96.dp).background(Steampunk.Ink).padding(12.dp).testTag("subtitle_box"),
            contentAlignment = Alignment.Center,
        ) {
            Text(state.subtitle.orEmpty(), color = Steampunk.Paper, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
        if (state.titles.isNotEmpty()) RubricList(state)
    }
}

/** The rubrics of the broadcast (title and duration); the current one is framed and marked. */
@Composable
private fun RubricList(state: RadioScreenState) {
    Column(Modifier.fillMaxWidth().testTag("rubric_list"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Les rubriques", style = MaterialTheme.typography.titleMedium)
        HorizontalDivider(color = Steampunk.Ink, thickness = 1.dp)
        state.titles.forEachIndexed { i, title ->
            val current = i == state.index
            val duration = state.durationsS.getOrNull(i)?.let(::formatDuration).orEmpty()
            Row(
                Modifier.fillMaxWidth()
                    .background(if (current) Steampunk.AgedPaper else Color.Transparent)
                    .border(BorderStroke(if (current) 2.dp else 0.dp, if (current) Steampunk.Brass else Color.Transparent))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag(if (current) "rubric_current" else "rubric_$i"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    (if (current) "\u25B6 " else "") + title, Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge, fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                    color = if (current) Steampunk.Wax else Steampunk.Ink,
                )
                if (duration.isNotEmpty()) Text(duration, style = MaterialTheme.typography.labelMedium, fontStyle = FontStyle.Italic)
            }
        }
    }
}

/** The dial, drawn with Canvas: brass bezel, graduated arc with one mark per section, and the needle. */
@Composable
fun RadioDial(count: Int, index: Int, modifier: Modifier = Modifier) {
    val angle by animateFloatAsState(needleAngle(index, count), tween(600), label = "needle")
    Canvas(modifier.semantics { contentDescription = "Cadran de la radio, rubrique ${index + 1} sur $count" }) {
        // Half-disc dial: the centre sits near the bottom of the canvas.
        val radius = min(size.width / 2f, size.height * 0.92f)
        val centre = Offset(size.width / 2f, size.height * 0.95f)
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFFE9C873), Steampunk.Brass, Steampunk.DeepBrass), centre, radius),
            radius, centre,
        )
        drawCircle(Steampunk.Ink, radius, centre, style = androidx.compose.ui.graphics.drawscope.Stroke(radius * 0.025f))
        drawCircle(Steampunk.Paper, radius * 0.88f, centre)
        drawCircle(Steampunk.DeepBrass, radius * 0.88f, centre, style = androidx.compose.ui.graphics.drawscope.Stroke(radius * 0.01f))
        // Graduations
        val fine = 24
        for (i in 0..fine) {
            val a = -120f + 240f * i / fine
            tick(centre, a, radius * 0.80f, radius * 0.86f, Steampunk.Ink.copy(alpha = 0.5f), radius * 0.006f)
        }
        // One bold mark per section
        for (i in 0 until count) {
            tick(centre, needleAngle(i, count), radius * 0.70f, radius * 0.86f, if (i == index) Steampunk.Wax else Steampunk.Ink, radius * 0.016f)
        }
        // Needle and hub
        tick(centre, angle, 0f, radius * 0.84f, Steampunk.Wax, radius * 0.02f)
        drawCircle(Steampunk.Brass, radius * 0.07f, centre)
        drawCircle(Steampunk.Ink, radius * 0.07f, centre, style = androidx.compose.ui.graphics.drawscope.Stroke(radius * 0.012f))
    }
}

private fun DrawScope.tick(centre: Offset, degreesFromTop: Float, from: Float, to: Float, color: Color, width: Float) {
    val rad = Math.toRadians(degreesFromTop.toDouble())
    val dx = sin(rad).toFloat()
    val dy = -cos(rad).toFloat()
    drawLine(color, Offset(centre.x + dx * from, centre.y + dy * from), Offset(centre.x + dx * to, centre.y + dy * to), width, StrokeCap.Round)
}
