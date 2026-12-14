package com.example.thesuzettetime.ui.settings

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.example.thesuzettetime.settings.PORTRAIT_MAX
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.ui.Steampunk
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** Parsing of the free-text fields of the settings. Blank means "not set". */
object SettingsInput {
    fun number(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()
    fun isDate(text: String): Boolean = runCatching { LocalDate.parse(text.trim()) }.isSuccess
    fun isTime(text: String): Boolean = runCatching { LocalTime.parse(text.trim()) }.isSuccess
}

/**
 * All settings, in sections. Fields are edited in a draft; "Enregistrer" validates it and calls [onSave]
 * (the caller stores it with SettingsRepository.save, then reschedules the alarm and syncs the server).
 * [header] is a slot above the sections (permissions).
 */
@Composable
fun SettingsScreen(
    settings: Settings,
    voices: List<String>,
    onSave: (Settings) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    var draft by remember(settings) { mutableStateOf(settings) }
    var birthLat by remember(settings) { mutableStateOf(settings.birthLatitude?.toString().orEmpty()) }
    var birthLon by remember(settings) { mutableStateOf(settings.birthLongitude?.toString().orEmpty()) }
    var wLat by remember(settings) { mutableStateOf(settings.weatherLatitude.toString()) }
    var wLon by remember(settings) { mutableStateOf(settings.weatherLongitude.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    var voiceMenu by remember { mutableStateOf(false) }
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
        Text("Réglages", style = MaterialTheme.typography.headlineMedium)
        header()

        Section("Heure et jours du réveil")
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

        Section("Radio et réveil")
        SwitchRow("Radio à l'ouverture de la lettre", draft.radioEnabled) { draft = draft.copy(radioEnabled = it) }
        SwitchRow("Mode réveil (musique puis radio)", draft.wakeMode) { draft = draft.copy(wakeMode = it) }
        if (draft.wakeMode) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Musique : " + soundTitle(context, draft.alarmSound), Modifier.weight(1f),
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
            Text("Durée de la musique : ${draft.musicMinutes} min", style = MaterialTheme.typography.bodyLarge)
            Slider(
                value = draft.musicMinutes.toFloat(), onValueChange = { draft = draft.copy(musicMinutes = it.toInt()) },
                valueRange = 0f..15f, steps = 14, modifier = Modifier.testTag("music_slider"),
            )
        }

        Section("Journal")
        SwitchRow("Lettre du journal", draft.letterEnabled) { draft = draft.copy(letterEnabled = it) }
        if (draft.letterEnabled) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Heure de la lettre : %02d:%02d".format(draft.letterHour, draft.letterMinute), style = MaterialTheme.typography.bodyLarge)
                OutlinedButton(onClick = {
                    TimePickerDialog(context, { _, h, m -> draft = draft.copy(letterHour = h, letterMinute = m) }, draft.letterHour, draft.letterMinute, true).show()
                }, modifier = Modifier.testTag("letter_time")) { Text("Changer") }
            }
        }
        Text("Nombre d'articles : ${draft.articleCount}", style = MaterialTheme.typography.bodyLarge)
        Slider(
            value = draft.articleCount.toFloat(), onValueChange = { draft = draft.copy(articleCount = it.toInt().coerceIn(5, 10)) },
            valueRange = 5f..10f, steps = 4, modifier = Modifier.testTag("article_slider"),
        )

        Section("Voix du téléphone")
        Text("Pour l'agenda et les tâches, lus sur le téléphone.", style = MaterialTheme.typography.labelMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Voix : " + (draft.voiceName ?: "par défaut"), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            OutlinedButton(onClick = { voiceMenu = true }) { Text("Choisir") }
            DropdownMenu(expanded = voiceMenu, onDismissRequest = { voiceMenu = false }) {
                DropdownMenuItem(text = { Text("Voix par défaut") }, onClick = { draft = draft.copy(voiceName = null); voiceMenu = false })
                voices.forEach { v ->
                    DropdownMenuItem(text = { Text(v) }, onClick = { draft = draft.copy(voiceName = v); voiceMenu = false })
                }
            }
        }
        if (voices.isEmpty()) Text("Aucune voix française trouvée sur le téléphone.", style = MaterialTheme.typography.labelMedium)
        Text("Débit : %.2f".format(Locale.FRENCH, draft.speechRate), style = MaterialTheme.typography.bodyLarge)
        Slider(
            value = draft.speechRate, onValueChange = { draft = draft.copy(speechRate = (Math.round(it * 20) / 20f)) },
            valueRange = 0.5f..2f, modifier = Modifier.testTag("rate_slider"),
        )

        Section("Mon portrait de lectrice")
        OutlinedTextField(
            draft.readerPortrait, { draft = draft.copy(readerPortrait = it.take(PORTRAIT_MAX)) },
            Modifier.fillMaxWidth().testTag("reader_portrait"),
            label = { Text("Mon portrait de lectrice") }, minLines = 4, maxLines = 12,
            supportingText = {
                Text(
                    "Qui je suis, ce qui m'intéresse, ce que je ne veux plus entendre, ce que j'attends d'un article, " +
                        "les sources que j'aime ou non (${draft.readerPortrait.length}/$PORTRAIT_MAX)"
                )
            },
        )

        Section("Serveur")
        Field("Adresse du serveur", draft.serverUrl, "server_url", KeyboardType.Uri) { draft = draft.copy(serverUrl = it) }
        OutlinedTextField(
            draft.apiToken, { draft = draft.copy(apiToken = it) }, Modifier.fillMaxWidth().testTag("api_token"),
            label = { Text("Jeton") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
        )

        Section("Météo")
        Field("Lieu de la météo", draft.weatherPlace, "weather_place") { draft = draft.copy(weatherPlace = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Latitude", wLat, "weather_lat", KeyboardType.Decimal, Modifier.weight(1f)) { wLat = it }
            Field("Longitude", wLon, "weather_lon", KeyboardType.Decimal, Modifier.weight(1f)) { wLon = it }
        }

        Section("Données de naissance")
        Text("Stockées sur ton téléphone et sur ton serveur privé uniquement", style = MaterialTheme.typography.labelMedium, color = Steampunk.Wax)
        Field("Date (AAAA-MM-JJ)", draft.birthDate.orEmpty(), "birth_date") { draft = draft.copy(birthDate = it) }
        Field("Heure (HH:MM)", draft.birthTime.orEmpty(), "birth_time") { draft = draft.copy(birthTime = it) }
        Field("Lieu", draft.birthPlace.orEmpty(), "birth_place") { draft = draft.copy(birthPlace = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Latitude", birthLat, "birth_lat", KeyboardType.Decimal, Modifier.weight(1f)) { birthLat = it }
            Field("Longitude", birthLon, "birth_lon", KeyboardType.Decimal, Modifier.weight(1f)) { birthLon = it }
        }

        error?.let { Text(it, color = Steampunk.Wax, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("settings_error")) }
        Button(onClick = {
            val msg = validate(draft, birthLat, birthLon, wLat, wLon)
            error = msg
            if (msg == null) {
                onSave(
                    draft.copy(
                        birthDate = draft.birthDate?.trim()?.ifBlank { null },
                        birthTime = draft.birthTime?.trim()?.ifBlank { null },
                        birthPlace = draft.birthPlace?.trim()?.ifBlank { null },
                        birthLatitude = SettingsInput.number(birthLat),
                        birthLongitude = SettingsInput.number(birthLon),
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

private fun validate(d: Settings, bLat: String, bLon: String, wLat: String, wLon: String): String? {
    if (!d.birthDate.isNullOrBlank() && !SettingsInput.isDate(d.birthDate)) return "Date de naissance : format AAAA-MM-JJ attendu."
    if (!d.birthTime.isNullOrBlank() && !SettingsInput.isTime(d.birthTime)) return "Heure de naissance : format HH:MM attendu."
    if (bLat.isNotBlank() && SettingsInput.number(bLat)?.let { it in -90.0..90.0 } != true) return "Latitude de naissance invalide."
    if (bLon.isNotBlank() && SettingsInput.number(bLon)?.let { it in -180.0..180.0 } != true) return "Longitude de naissance invalide."
    if (SettingsInput.number(wLat)?.let { it in -90.0..90.0 } != true) return "Latitude de la météo invalide."
    if (SettingsInput.number(wLon)?.let { it in -180.0..180.0 } != true) return "Longitude de la météo invalide."
    return null
}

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
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
