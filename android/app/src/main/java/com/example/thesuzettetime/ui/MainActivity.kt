package com.example.thesuzettetime.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.thesuzettetime.alarm.AlarmReceiver
import com.example.thesuzettetime.alarm.AlarmScheduler
import com.example.thesuzettetime.alarm.EnvelopeNotification
import com.example.thesuzettetime.edition.Article
import com.example.thesuzettetime.radio.LocalSpeech
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository
import com.example.thesuzettetime.ui.article.ArticleScreen
import com.example.thesuzettetime.ui.radio.RadioRoute
import com.example.thesuzettetime.ui.reports.ReportsScreen
import com.example.thesuzettetime.ui.settings.SettingsScreen
import kotlinx.coroutines.launch

/** Main app: front page, radio, reports and settings, in a bottom bar. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SuzetteTheme { MainScreen() } }
    }
}

private fun granted(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

private enum class Tab(val label: String) { JOURNAL("Une"), RADIO("Radio"), REPORTS("Rapports"), SETTINGS("Réglages") }

@Composable
private fun MainScreen() {
    val context = LocalContext.current
    val repo = remember { context.settingsRepository() }
    val scope = rememberCoroutineScope()
    val settings by produceState(Settings()) { repo.settings.collect { value = it } }
    val edition by rememberTodayEdition()
    // No edition of the day on the phone (first launch, history cleared): fetch it now instead of waiting for tomorrow.
    LaunchedEffect(settings.serverUrl, edition.date) {
        com.example.thesuzettetime.edition.EditionDownloadScheduler.downloadNowIfMissing(context, settings, edition.date)
    }
    val voices by produceState(emptyList<String>()) { value = LocalSpeech.frenchVoices(context) }
    var tab by rememberSaveable { mutableStateOf(Tab.JOURNAL) }
    var article by remember { mutableStateOf<Article?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    Column(Modifier.fillMaxSize().background(Steampunk.Paper)) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                Tab.JOURNAL -> {
                    val open = article
                    if (open == null) JournalScreen(edition, settings.articleCount, onArticleClick = { article = it })
                    else {
                        BackHandler { article = null }
                        ArticleScreen(open, onBack = { article = null })
                    }
                }
                Tab.RADIO -> RadioRoute(edition)
                Tab.REPORTS -> ReportsScreen(UiHooks.reportSource)
                Tab.SETTINGS -> SettingsScreen(
                    settings = settings,
                    voices = voices,
                    onSave = { s ->
                        scope.launch {
                            repo.save(s)
                            AlarmScheduler.schedule(context, s)
                            UiHooks.onSettingsSaved(context, s)
                        }
                    },
                    header = {
                        @Suppress("UNUSED_EXPRESSION") refresh // recompose permission rows on resume
                        Permissions(context, notifLauncher::launch, calendarLauncher::launch)
                        HorizontalDivider(color = Steampunk.Brass)
                        Text("Essai", style = MaterialTheme.typography.titleLarge)
                        // Simulates the real alarm: envelope, and wake sequence (music then radio) when wake mode is on.
                        Button(onClick = { context.sendBroadcast(Intent(context, AlarmReceiver::class.java)) }) {
                            Text(if (settings.wakeMode) "Simuler le réveil maintenant" else "Envoyer l'enveloppe maintenant")
                        }
                        OutlinedButton(onClick = { context.startActivity(LetterActivity.intent(context, false)) }) { Text("Ouvrir la lettre") }
                    },
                )
            }
        }
        NavigationBar(containerColor = Steampunk.Ink) {
            Tab.values().forEach { t ->
                NavigationBarItem(
                    selected = tab == t, onClick = { tab = t; article = null },
                    icon = {}, alwaysShowLabel = true,
                    label = { Text(t.label, color = Steampunk.Paper) },
                )
            }
        }
    }
}

@Composable
private fun Permissions(context: Context, requestNotif: (String) -> Unit, requestCalendar: (String) -> Unit) {
    Text("Autorisations", style = MaterialTheme.typography.titleLarge)
    PermissionRow(
        "Notifications", "Pour déposer l'enveloppe du matin dans vos notifications.",
        Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS),
    ) { requestNotif(Manifest.permission.POST_NOTIFICATIONS) }
    PermissionRow(
        "Alarmes exactes", "Pour que l'enveloppe arrive à la minute choisie, même téléphone verrouillé.",
        AlarmScheduler.canScheduleExact(context),
    ) {
        context.startActivity(
            Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
        )
    }
    PermissionRow(
        "Agenda", "Pour lire à la radio les événements de votre journée. Ils restent sur le téléphone.",
        granted(context, Manifest.permission.READ_CALENDAR),
    ) { requestCalendar(Manifest.permission.READ_CALENDAR) }
    PermissionRow(
        "Tâches ToDoToday", "Pour lire à la radio vos tâches du jour. Accordée à l'installation si ToDoToday est déjà installée ; sinon, réinstaller cette application.",
        granted(context, "com.example.todotoday.permission.READ_TASKS"),
    ) {
        context.startActivity(
            Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        )
    }
    PermissionRow(
        "Plein écran", "Pour afficher la lettre par-dessus l'écran de verrouillage en mode réveil.",
        EnvelopeNotification.canUseFullScreen(context),
    ) {
        if (Build.VERSION.SDK_INT >= 34) context.startActivity(
            Intent(AndroidSettings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
        )
    }
}

@Composable
private fun PermissionRow(name: String, why: String, isGranted: Boolean, onRequest: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(why, style = MaterialTheme.typography.bodyMedium)
        }
        if (isGranted) Text("Accordée", style = MaterialTheme.typography.labelLarge, color = Steampunk.Brass)
        else Button(onClick = onRequest) { Text("Autoriser") }
    }
}
