package com.example.thesuzettetime.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.example.thesuzettetime.R
import com.example.thesuzettetime.edition.Edition
import com.example.thesuzettetime.radio.RadioOutput
import com.example.thesuzettetime.radio.RadioService

/** State of the radio bar, fed by the MediaController. [loaded]: the journal radio can be paused or resumed. */
data class RadioUiState(val title: String? = null, val playing: Boolean = false, val speed: Float = 1f, val loaded: Boolean = false)

/** A finished or stopped queue, or a single file (horoscope), is not a radio in progress: the owl then starts the radio. */
fun radioUiState(count: Int, playbackState: Int, mediaId: String?, title: String?, playWhenReady: Boolean, speed: Float): RadioUiState {
    val loaded = count > 0 && mediaId != RadioService.FILE_MEDIA_ID &&
        (playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_READY)
    return RadioUiState(title.takeIf { loaded }, loaded && playWhenReady, speed, loaded)
}

/** Where the radio goes, shown under Gargouille; null while the speaker is not set up. */
data class OutputUi(val output: RadioOutput, val problem: String? = null)

/**
 * Envelope with a wax seal. Touching the seal opens the letter, then shows the front page.
 * Nothing starts the radio but the owl of the opened letter (via [onStartRadio]); it then pauses and resumes it.
 */
@Composable
fun LetterScreen(
    edition: Edition,
    maxArticles: Int,
    onStartRadio: () -> Unit,
    radio: RadioUiState = RadioUiState(),
    onToggle: () -> Unit = {},
    onNext: () -> Unit = {},
    onSpeed: () -> Unit = {},
    output: OutputUi? = null,
    onSwitchOutput: () -> Unit = {},
    onPlayHere: () -> Unit = {},
) {
    var opened by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Steampunk.Paper)) {
        Crossfade(opened, modifier = Modifier.weight(1f), label = "letter") { isOpen ->
            if (!isOpen) {
                Envelope(onSealTouched = { opened = true })
            } else {
                AnimatedVisibility(visible = true, enter = fadeIn()) {
                    JournalScreen(edition, maxArticles)
                }
            }
        }
        if (opened) RadioBar(radio, onStartRadio, onToggle, onNext, onSpeed, output, onSwitchOutput, onPlayHere)
    }
}

@Composable
private fun Envelope(onSealTouched: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Une lettre vous attend", style = MaterialTheme.typography.headlineMedium)
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(400f / 260f).padding(top = 16.dp)) {
            Image(painterResource(R.drawable.envelope), contentDescription = "Enveloppe", modifier = Modifier.fillMaxSize())
            val seal = maxWidth * (68f / 400f)
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = maxWidth * (166f / 400f), y = maxHeight * (81f / 260f))
                    .size(seal)
                    .testTag("seal")
                    .semantics { contentDescription = "Sceau de cire : ouvrir la lettre" }
                    .clickable(onClick = onSealTouched)
            )
        }
        Text("Touchez le sceau pour ouvrir.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Bottom bar of the letter: Gargouille the owl starts, pauses and resumes the radio (she reads by candlelight while it plays). */
@Composable
fun RadioBar(
    state: RadioUiState,
    onStart: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onSpeed: () -> Unit,
    output: OutputUi? = null,
    onSwitchOutput: () -> Unit = {},
    onPlayHere: () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().background(Steampunk.Ink).padding(8.dp).testTag("radio_bar")) {
        output?.problem?.let { problem ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(problem, Modifier.weight(1f).testTag("output_problem"), color = Steampunk.Paper, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onPlayHere) { Text("Jouer ici") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val label = if (state.playing) "Gargouille : mettre la radio en pause" else "Gargouille : écouter la radio"
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Gargouille(
                    reading = state.playing,
                    modifier = Modifier
                        .height(80.dp)
                        .testTag("owl")
                        .semantics { contentDescription = label }
                        .clickable(role = Role.Button, onClick = { if (state.loaded) onToggle() else onStart() }),
                )
                if (output != null) {
                    TextButton(
                        onClick = onSwitchOutput,
                        modifier = Modifier.testTag("output").semantics { contentDescription = "${output.output.label}, toucher pour changer" },
                    ) { Text(output.output.label + " ▾", color = Steampunk.Paper, style = MaterialTheme.typography.labelMedium) }
                }
            }
            // Title on its own line: next to the buttons it was squeezed to a few letters per line on a phone.
            Column(Modifier.weight(1f)) {
                Text(
                    if (state.loaded) state.title ?: "Radio" else "Touchez Gargouille pour écouter la radio.",
                    color = Steampunk.Paper, style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                // The speaker's player has neither "next" nor speed.
                if (state.loaded && output?.output != RadioOutput.SPEAKER) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onNext) { Text("Suivante") }
                        OutlinedButton(onClick = onSpeed) { Text("x${state.speed}") }
                    }
                }
            }
        }
    }
}
