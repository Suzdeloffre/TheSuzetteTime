package com.example.thesuzettetime.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.thesuzettetime.radio.HomeNetwork
import com.example.thesuzettetime.radio.RadioOutput
import com.example.thesuzettetime.radio.speakerConfigured
import com.example.thesuzettetime.settings.Settings

/** Reading the Wi-Fi name and asking for the right to do so (replaced by a fake in tests). */
interface HomeWifiAccess {
    fun granted(): Boolean
    fun ssid(): String?
    fun request(onResult: (Boolean) -> Unit)
}

@Composable
fun rememberHomeWifiAccess(): HomeWifiAccess {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        pending?.invoke(result[Manifest.permission.ACCESS_FINE_LOCATION] == true)
        pending = null
    }
    val current by rememberUpdatedState(launcher)
    return remember(context) {
        object : HomeWifiAccess {
            override fun granted() = HomeNetwork.hasPermission(context)
            override fun ssid() = HomeNetwork.ssid(context)
            override fun request(onResult: (Boolean) -> Unit) {
                pending = onResult
                current.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
    }
}

/** Radio output: the speaker's player, the output at home and away, and the Wi-Fi of the home. */
@Composable
internal fun SpeakerSettings(draft: Settings, saved: Settings, wifi: HomeWifiAccess, onChange: (Settings) -> Unit) {
    var explain by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val latest by rememberUpdatedState(draft)

    fun remember() {
        val name = wifi.ssid()
        if (name == null) {
            message = "Wi-Fi introuvable : connectez-vous au Wi-Fi et activez la localisation du téléphone."
        } else {
            message = null
            onChange(latest.copy(homeSsid = name))
        }
    }

    Section("Enceinte")
    Field("Adresse du lecteur de l'enceinte", draft.speakerUrl, "speaker_url", KeyboardType.Uri) { onChange(draft.copy(speakerUrl = it)) }
    OutlinedTextField(
        draft.speakerToken, { onChange(draft.copy(speakerToken = it)) }, Modifier.fillMaxWidth().testTag("speaker_token"),
        label = { Text("Jeton du lecteur") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
    )
    if (!draft.speakerConfigured) {
        Text("Sans jeton, la radio joue sur le téléphone.", style = MaterialTheme.typography.labelMedium)
        return
    }
    OutputChoice("À la maison", "home", draft.homeOutput) { onChange(draft.copy(homeOutput = it)) }
    OutputChoice("Ailleurs", "away", draft.awayOutput) { onChange(draft.copy(awayOutput = it)) }
    Text(
        draft.homeSsid?.let { "Wi-Fi de la maison : $it" } ?: "Wi-Fi de la maison : aucun, la radio se croit toujours ailleurs.",
        style = MaterialTheme.typography.bodyLarge,
    )
    if (draft.homeSsid != saved.homeSsid) {
        Text("Touchez « Enregistrer » pour garder ce Wi-Fi.", style = MaterialTheme.typography.labelMedium)
    }
    OutlinedButton(onClick = { if (wifi.granted()) remember() else explain = true }, modifier = Modifier.testTag("remember_wifi")) {
        Text("Ce Wi-Fi est la maison")
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    if (explain) {
        AlertDialog(
            onDismissRequest = { explain = false },
            title = { Text("Localisation") },
            text = {
                Text(
                    "Android ne donne le nom du Wi-Fi qu'aux applications autorisées à connaître la position (précise). " +
                        "The Suzette Time s'en sert seulement pour savoir si le téléphone est à la maison : " +
                        "aucune position n'est lue ni envoyée."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    explain = false
                    wifi.request { granted ->
                        if (granted) remember() else message = "Sans autorisation, la radio se croit toujours ailleurs."
                    }
                }) { Text("Continuer") }
            },
            dismissButton = { TextButton(onClick = { explain = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun OutputChoice(label: String, tag: String, selected: RadioOutput, onSelect: (RadioOutput) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        RadioOutput.values().forEach { output ->
            FilterChip(
                selected = selected == output, onClick = { onSelect(output) },
                label = { Text(if (output == RadioOutput.PHONE) "Téléphone" else "Enceinte") },
                modifier = Modifier.testTag("${tag}_${output.name}"),
            )
        }
    }
}
