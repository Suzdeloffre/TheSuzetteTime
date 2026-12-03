package com.example.thesuzettetime.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.thesuzettetime.edition.DemoEdition
import com.example.thesuzettetime.edition.Edition
import com.example.thesuzettetime.edition.EditionEvents
import com.example.thesuzettetime.edition.EditionSources

/**
 * Edition of the day for the front page and the radio tab: the same local source as the letter and the radio
 * (demo, cache or fallback), reloaded when a download ends ([EditionEvents]) and when the app comes back to the foreground.
 */
@Composable
fun rememberTodayEdition(initialEdition: Edition? = null): State<Edition> {
    val context = LocalContext.current
    val version by EditionEvents.version.collectAsState()
    var resumes by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumes++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // The previous edition stays displayed while the new one loads (the bundled demo edition at first).
    val initial = remember { initialEdition ?: DemoEdition.load(context) }
    return produceState(initial, version, resumes) {
        value = runCatching { EditionSources.get(context).loadLocal().edition }.getOrDefault(value)
    }
}
