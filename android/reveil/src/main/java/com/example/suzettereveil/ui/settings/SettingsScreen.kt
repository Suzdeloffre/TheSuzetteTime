package com.example.suzettereveil.ui.settings

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.suzettereveil.settings.Settings
import com.example.suzettereveil.settings.SettingsRepository
import com.example.suzettereveil.ui.Steampunk
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** Parsing of the free-text fields of the settings. Blank means "not set". */
object SettingsInput {
    fun number(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

    /** An error message for the weather position, or null when it is valid. */
    fun validatePosition(lat: String, lon: String): String? {
        if (number(lat)?.let { it in -90.0..90.0 } != true) return "Latitude de la météo invalide."
        if (number(lon)?.let { it in -180.0..180.0 } != true) return "Longitude de la météo invalide."
        return null
    }
}

/** Duration of the music on the settings screen: slider steps, fine adjustment and French label. */
object MusicDuration {
    /** 0 (voice at once), short durations, then every minute up to 15 (the values of the old slider). */
    val STEPS: List<Int> = listOf(0, 10, 15, 20, 30, 45, 60, 90, 120, 150) + (3..15).map { it * 60 }

    fun index(seconds: Int): Int = STEPS.indices.minBy { kotlin.math.abs(STEPS[it] - seconds) }

    /** Adds [delta] seconds; below the minimum the music is off, and from off "+" gives the minimum. */
    fun nudge(seconds: Int, delta: Int): Int {
        val next = seconds + delta
        return when {
            next >= SettingsRepository.MIN_MUSIC_SECONDS -> SettingsRepository.clampMusicSeconds(next)
            delta > 0 -> SettingsRepository.MIN_MUSIC_SECONDS
            else -> 0
        }
    }

    fun label(seconds: Int): String = when {
        seconds <= 0 -> "aucune (la voix tout de suite)"
        seconds < 60 -> "$seconds s"
        seconds % 60 == 0 -> "${seconds / 60} min"
        else -> "${seconds / 60} min ${seconds % 60} s"
    }
}

/**
 * All settings of the alarm. Fields are edited in a draft; "Enregistrer" validates it and calls [onSave]
 * (the caller stores it, then reschedules the alarm). [header] is a slot above the sections (permissions, test).
 */
@Composable
fun SettingsScreen(
    settings: Settings,
    onSave: (Settings) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    var draft by remember(settings) { mutableStateOf(settings) }
    var wLat by remember(settings) { mutableStateOf(settings.weatherLatitude.toString()) }
    var wLon by remember(settings) { mutableStateOf(settings.weatherLongitude.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    val soundPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val picked = r.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            draft = draft.copy(alarmSound = picked?.toString()) // none picked = the phone's default alarm sound
        }
    }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp).testTag("settings"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Suzette Réveil", style = MaterialTheme.typography.headlineMedium)
        header()

        Section("Réveil")
        SwitchRow("Réveil activé", draft.enabled, "enabled_switch") { draft = draft.copy(enabled = it) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Heure : %02d:%02d".format(draft.hour, draft.minute), style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = {
                TimePickerDialog(context, { _, h, m -> draft = draft.copy(hour = h, minute = m) }, draft.hour, draft.minute, true).show()
            }) { Text("Changer") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DayOfWeek.values().forEach { d ->
                FilterChip(
                    selected = d in draft.days,
                    onClick = { draft = draft.copy(days = if (d in draft.days) draft.days - d else draft.days + d) },
                    label = { Text(d.getDisplayName(TextStyle.NARROW, Locale.FRENCH)) },
                )
            }
        }

        Section("Son et voix")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Son : " + soundTitle(context, draft.alarmSound), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            OutlinedButton(onClick = {
                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, draft.alarmSound?.let(Uri::parse))
                runCatching { soundPicker.launch(intent) }
            }, modifier = Modifier.testTag("pick_sound")) { Text("Choisir") }
        }
        Text("Durée de la musique : ${MusicDuration.label(draft.musicSeconds)}", style = MaterialTheme.typography.bodyLarge)
        Slider(
            value = MusicDuration.index(draft.musicSeconds).toFloat(),
            onValueChange = { draft = draft.copy(musicSeconds = MusicDuration.STEPS[Math.round(it)]) },
            valueRange = 0f..MusicDuration.STEPS.lastIndex.toFloat(), steps = MusicDuration.STEPS.size - 2,
            modifier = Modifier.testTag("music_slider"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { draft = draft.copy(musicSeconds = MusicDuration.nudge(draft.musicSeconds, -5)) },
                modifier = Modifier.testTag("music_minus"),
            ) { Text("− 5 s") }
            OutlinedButton(
                onClick = { draft = draft.copy(musicSeconds = MusicDuration.nudge(draft.musicSeconds, 5)) },
                modifier = Modifier.testTag("music_plus"),
            ) { Text("+ 5 s") }
        }
        Text("Débit de la voix : %.2f".format(Locale.FRENCH, draft.speechRate), style = MaterialTheme.typography.bodyLarge)
        Slider(
            value = draft.speechRate, onValueChange = { draft = draft.copy(speechRate = (Math.round(it * 20) / 20f)) },
            valueRange = 0.5f..2f, modifier = Modifier.testTag("rate_slider"),
        )

        Section("LifeQuest")
        Text(
            "Agenda et tâches du jour, lus sur LifeQuest (lecture seule). Sans adresse ni jeton, le téléphone est utilisé.",
            style = MaterialTheme.typography.labelMedium,
        )
        Field("Adresse de LifeQuest", draft.lifequestUrl, "lifequest_url", KeyboardType.Uri) { draft = draft.copy(lifequestUrl = it) }
        OutlinedTextField(
            draft.deviceToken, { draft = draft.copy(deviceToken = it) }, Modifier.fillMaxWidth().testTag("device_token"),
            label = { Text("Jeton d'appareil") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
        )

        Section("Météo")
        Field("Lieu de la météo", draft.weatherPlace, "weather_place") { draft = draft.copy(weatherPlace = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Latitude", wLat, "weather_lat", KeyboardType.Decimal, Modifier.weight(1f)) { wLat = it }
            Field("Longitude", wLon, "weather_lon", KeyboardType.Decimal, Modifier.weight(1f)) { wLon = it }
        }

        error?.let { Text(it, color = Steampunk.Wax, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("settings_error")) }
        Button(onClick = {
            val msg = SettingsInput.validatePosition(wLat, wLon)
            error = msg
            if (msg == null) {
                onSave(
                    draft.copy(
                        weatherLatitude = SettingsInput.number(wLat) ?: draft.weatherLatitude,
                        weatherLongitude = SettingsInput.number(wLon) ?: draft.weatherLongitude,
                    )
                )
            }
        }, Modifier.fillMaxWidth().testTag("save_settings")) { Text("Enregistrer") }
    }
}

/** Name of the chosen alarm sound, "par défaut" when none (or unreadable). */
private fun soundTitle(context: android.content.Context, uri: String?): String =
    uri?.let { runCatching { RingtoneManager.getRingtone(context, Uri.parse(it))?.getTitle(context) }.getOrNull() } ?: "son d'alarme par défaut"

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 8.dp), color = Steampunk.Brass, thickness = 2.dp)
    Text(title, style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun Field(
    label: String, value: String, tag: String, keyboard: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value, onChange, modifier.testTag(tag), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}
