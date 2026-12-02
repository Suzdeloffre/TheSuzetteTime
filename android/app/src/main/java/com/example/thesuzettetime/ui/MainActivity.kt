package com.example.thesuzettetime.ui

import android.Manifest
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.thesuzettetime.alarm.AlarmScheduler
import com.example.thesuzettetime.alarm.EnvelopeNotification
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.SettingsRepository
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** First launch: one line of explanation per permission, then the settings. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SuzetteTheme { MainScreen() } }
    }
}

private fun granted(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

@Composable
private fun MainScreen() {
    val context = LocalContext.current
    val repo = remember { context.settingsRepository() }
    val scope = rememberCoroutineScope()
    val settings by produceState(Settings()) { repo.settings.collect { value = it } }
    var refresh by remember { mutableIntStateOf(0) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    fun save(s: Settings) = scope.launch {
        repo.save(s)
        AlarmScheduler.schedule(context, s)
    }

    @Suppress("UNUSED_EXPRESSION") refresh // recompose permission rows on resume
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("The Suzette Time", style = MaterialTheme.typography.headlineLarge)

        Text("Autorisations", style = MaterialTheme.typography.titleLarge)
        PermissionRow(
            "Notifications", "Pour déposer l'enveloppe du matin dans vos notifications.",
            Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS),
        ) { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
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
        ) { calendarLauncher.launch(Manifest.permission.READ_CALENDAR) }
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
        HorizontalDivider(color = Steampunk.Brass)

        Text("Réglages", style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Heure : %02d:%02d".format(settings.hour, settings.minute), style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = {
                TimePickerDialog(context, { _, h, m -> save(settings.copy(hour = h, minute = m)) }, settings.hour, settings.minute, true).show()
            }) { Text("Changer") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DayOfWeek.values().forEach { d ->
                FilterChip(
                    selected = d in settings.days,
                    onClick = { save(settings.copy(days = if (d in settings.days) settings.days - d else settings.days + d)) },
                    label = { Text(d.getDisplayName(TextStyle.NARROW, Locale.FRENCH)) },
                )
            }
        }
        SwitchRow("Radio à l'ouverture de la lettre", settings.radioEnabled) { save(settings.copy(radioEnabled = it)) }
        SwitchRow("Mode réveil (musique puis radio)", settings.wakeMode) { save(settings.copy(wakeMode = it)) }
        if (settings.wakeMode) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { save(settings.copy(musicMinutes = settings.musicMinutes - 1)) }) { Text("-") }
                Text("Musique : ${settings.musicMinutes} min", style = MaterialTheme.typography.bodyLarge)
                OutlinedButton(onClick = { save(settings.copy(musicMinutes = settings.musicMinutes + 1)) }) { Text("+") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { save(settings.copy(articleCount = settings.articleCount - 1)) }) { Text("-") }
            Text("Articles : ${settings.articleCount}", style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = { save(settings.copy(articleCount = settings.articleCount + 1)) }) { Text("+") }
        }
        HorizontalDivider(color = Steampunk.Brass)

        Text("Essai", style = MaterialTheme.typography.titleLarge)
        // Simulates the real alarm: envelope, and wake sequence (music then radio) when wake mode is on.
        Button(onClick = { context.sendBroadcast(android.content.Intent(context, com.example.thesuzettetime.alarm.AlarmReceiver::class.java)) }) {
            Text(if (settings.wakeMode) "Simuler le réveil maintenant" else "Envoyer l'enveloppe maintenant")
        }
        OutlinedButton(onClick = { context.startActivity(LetterActivity.intent(context, false)) }) { Text("Ouvrir la lettre") }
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

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
