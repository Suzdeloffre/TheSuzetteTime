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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.thesuzettetime.R
import com.example.thesuzettetime.edition.Edition

/** State of the radio bar, fed by the MediaController. */
data class RadioUiState(val title: String? = null, val playing: Boolean = false, val speed: Float = 1f)

/**
 * Envelope with a wax seal. Touching the seal opens the letter, then shows the front page.
 * The radio starts (via [onStartRadio]) only when [radioEnabled] is true.
 */
@Composable
fun LetterScreen(
    edition: Edition,
    maxArticles: Int,
    radioEnabled: Boolean,
    wakeMode: Boolean,
    onStartRadio: () -> Unit,
    radio: RadioUiState = RadioUiState(),
    onToggle: () -> Unit = {},
    onNext: () -> Unit = {},
    onSpeed: () -> Unit = {},
    onWakeStop: () -> Unit = {},
    onWakeSnooze: () -> Unit = {},
) {
    var opened by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Steampunk.Paper)) {
        if (wakeMode) {
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onWakeStop, Modifier.testTag("wake_stop")) { Text("Arrêt") }
                OutlinedButton(onClick = onWakeSnooze, Modifier.testTag("wake_snooze")) { Text("Reporter") }
            }
        }
        Crossfade(opened, modifier = Modifier.weight(1f), label = "letter") { isOpen ->
            if (!isOpen) {
                Envelope(onSealTouched = {
                    opened = true
                    if (radioEnabled) onStartRadio()
                })
            } else {
                AnimatedVisibility(visible = true, enter = fadeIn()) {
                    JournalScreen(edition, maxArticles)
                }
            }
        }
        if (opened && radioEnabled) RadioBar(radio, onToggle, onNext, onSpeed)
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

@Composable
fun RadioBar(state: RadioUiState, onToggle: () -> Unit, onNext: () -> Unit, onSpeed: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Steampunk.Ink).padding(8.dp).testTag("radio_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(state.title ?: "Radio", color = Steampunk.Paper, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Button(onClick = onToggle) { Text(if (state.playing) "Pause" else "Reprendre") }
        Button(onClick = onNext) { Text("Suivante") }
        OutlinedButton(onClick = onSpeed) { Text("x${state.speed}") }
    }
}
