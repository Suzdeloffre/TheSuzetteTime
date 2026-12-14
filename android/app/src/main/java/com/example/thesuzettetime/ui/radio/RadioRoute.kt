package com.example.thesuzettetime.ui.radio

import android.content.ComponentName
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.thesuzettetime.data.CalendarReader
import com.example.thesuzettetime.data.TodoTodayReader
import com.example.thesuzettetime.edition.Edition
import com.example.thesuzettetime.radio.RadioController
import com.example.thesuzettetime.radio.RadioPlaylist
import com.example.thesuzettetime.radio.RadioService
import com.example.thesuzettetime.radio.SubtitleTrack
import com.example.thesuzettetime.radio.SubtitleTracks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Connects [RadioScreen] to the radio service: state from a MediaController, polled for the subtitle position. */
@Composable
fun RadioRoute(edition: Edition, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var state by remember { mutableStateOf(RadioScreenState()) }

    // Same playlist as the service, to get the subtitles (agenda and tasks: the text of the section).
    val tracks by produceState<Map<String, SubtitleTrack>>(emptyMap(), edition) {
        value = withContext(Dispatchers.IO) {
            val events = runCatching { CalendarReader(context).readToday() }.getOrDefault(emptyList())
            val tasks = runCatching { TodoTodayReader(context).readTop(3) }.getOrDefault(emptyList())
            SubtitleTracks.build(edition, RadioPlaylist.build(edition, events, tasks))
        }
    }

    DisposableEffect(Unit) {
        val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, RadioService::class.java))).buildAsync()
        future.addListener({ controller = runCatching { future.get() }.getOrNull() }, ContextCompat.getMainExecutor(context))
        onDispose { MediaController.releaseFuture(future); controller = null }
    }

    // Rubric durations announced by the edition (segment id -> seconds); local rubrics have none.
    val durations = remember(edition) { (edition.radio.segments + edition.wake?.segments.orEmpty()).associate { it.id to it.durationS } }

    LaunchedEffect(controller, tracks) {
        val mc = controller ?: return@LaunchedEffect
        while (true) {
            val titles = (0 until mc.mediaItemCount).map { mc.getMediaItemAt(it).mediaMetadata.title?.toString().orEmpty() }
            val id = mc.currentMediaItem?.mediaId
            state = RadioScreenState(
                titles = titles,
                index = mc.currentMediaItemIndex,
                playing = mc.playWhenReady,
                speed = mc.playbackParameters.speed,
                subtitle = id?.let { tracks[it]?.textAt(mc.currentPosition) },
                durationsS = (0 until mc.mediaItemCount).map { durations[mc.getMediaItemAt(it).mediaId] ?: 0.0 },
            )
            delay(250)
        }
    }

    val rc = controller?.let { RadioController(it) }
    Column(modifier) {
        RadioScreen(
            state = state,
            onToggle = { rc?.toggle() },
            onNext = { rc?.next() },
            onSpeed = { rc?.let { it.setSpeed(if (it.speed < 1.25f) 1.25f else if (it.speed < 1.5f) 1.5f else 1f) } },
            modifier = Modifier.weight(1f),
        )
        RelightWakeButton(Modifier.padding(bottom = 8.dp))
        if (state.titles.isEmpty()) {
            Button(onClick = { RadioService.startRadio(context) }, Modifier.padding(16.dp)) { Text("Lancer la radio") }
        }
    }
}
