package com.example.suzettereveil.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** What the wake-up screen shows: the section being read and whether playback is running. */
data class WakeUiState(val title: String? = null, val playing: Boolean = false)

/** Full-screen wake-up screen: big buttons: Pause (toggles Lecture/Pause), Rappel (snooze) and Arrêter. */
@Composable
fun WakeScreen(state: WakeUiState, onToggle: () -> Unit, onStop: () -> Unit, onSnooze: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().background(Steampunk.Paper).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Le jour se lève.", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(
            state.title ?: "La radio du réveil se prépare…",
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            modifier = Modifier.testTag("wake_title"),
        )
        Button(onClick = onToggle, Modifier.fillMaxWidth().height(96.dp).testTag("wake_toggle")) {
            Text(if (state.playing) "Pause" else "Lecture", style = MaterialTheme.typography.headlineMedium)
        }
        OutlinedButton(onClick = onSnooze, Modifier.fillMaxWidth().height(72.dp).testTag("wake_snooze")) {
            Text("Rappel dans 9 minutes", style = MaterialTheme.typography.titleLarge)
        }
        OutlinedButton(onClick = onStop, Modifier.fillMaxWidth().height(96.dp).testTag("wake_stop_button")) {
            Text("Arrêter", style = MaterialTheme.typography.headlineMedium)
        }
    }
}
