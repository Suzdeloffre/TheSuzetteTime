package com.example.suzettereveil.ui

import android.Manifest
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.suzettereveil.alarm.AlarmReceiver
import com.example.suzettereveil.alarm.AlarmScheduler
import com.example.suzettereveil.data.TodoTodayReader
import com.example.suzettereveil.settings.Settings
import com.example.suzettereveil.settings.settingsRepository
import com.example.suzettereveil.ui.radio.RelightWakeButton
import com.example.suzettereveil.ui.settings.SettingsScreen
import kotlinx.coroutines.launch

/** The only screen of the application: the alarm settings. The wake-up screen is [WakeActivity]. */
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

    Column(Modifier.fillMaxSize().background(Steampunk.Paper)) {
        SettingsScreen(
            settings = settings,
            onSave = { s -> scope.launch { repo.save(s); AlarmScheduler.schedule(context, s) } },
            header = {
                @Suppress("UNUSED_EXPRESSION") refresh // recompose the permission rows on resume
                Permissions(context, notifLauncher::launch, calendarLauncher::launch)
                Text("Essai", style = MaterialTheme.typography.titleLarge)
                // Simulates the real alarm (sound, then voice), even when the alarm is off.
                Button(onClick = { context.sendBroadcast(Intent(context, AlarmReceiver::class.java)) }) {
                    Text("Essai : simuler le réveil maintenant")
                }
                RelightWakeButton(Modifier)
            },
        )
    }
}

@Composable
private fun Permissions(context: Context, requestNotif: (String) -> Unit, requestCalendar: (String) -> Unit) {
    Text("Autorisations", style = MaterialTheme.typography.titleLarge)
    PermissionRow(
        "Notifications", "Pour afficher l'écran du réveil et ses boutons.",
        Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS),
    ) { requestNotif(Manifest.permission.POST_NOTIFICATIONS) }
    PermissionRow(
        "Alarmes exactes", "Pour que le réveil sonne à la minute choisie, même téléphone verrouillé.",
        AlarmScheduler.canScheduleExact(context),
    ) {
        context.startActivity(
            Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
        )
    }
    PermissionRow(
        "Plein écran", "Pour afficher le réveil par-dessus l'écran de verrouillage.",
        Build.VERSION.SDK_INT < 34 || context.getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent(),
    ) {
        if (Build.VERSION.SDK_INT >= 34) context.startActivity(
            Intent(AndroidSettings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
        )
    }
    PermissionRow(
        "Agenda du téléphone", "Repli quand LifeQuest n'est pas réglé ou injoignable. Les événements restent sur le téléphone.",
        granted(context, Manifest.permission.READ_CALENDAR),
    ) { requestCalendar(Manifest.permission.READ_CALENDAR) }
    PermissionRow(
        "Tâches ToDoToday", "Repli pour les tâches. Accordée à l'installation si ToDoToday est déjà installée ; sinon, réinstaller cette application.",
        granted(context, TodoTodayReader.PERMISSION),
    ) {
        context.startActivity(
            Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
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
