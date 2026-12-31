package com.example.thesuzettetime.radio

import com.example.thesuzettetime.settings.Settings

/** Where the radio plays: the phone itself (speaker or headphones), or the home speaker driven by the server. */
enum class RadioOutput(val label: String) { PHONE("Sur le téléphone"), SPEAKER("Sur l'enceinte") }

/** A point of the broadcast: section title and seconds into it. Common ground between the phone and the speaker. */
data class RadioPosition(val title: String, val seconds: Double)

/** The speaker is only offered once its player's address and token are known. */
val Settings.speakerConfigured: Boolean get() = speakerUrl.isNotBlank() && speakerToken.isNotBlank()

/** At home means: connected to the Wi-Fi remembered as home. An unknown network is "away". */
fun defaultOutput(settings: Settings, ssid: String?): RadioOutput = when {
    !settings.speakerConfigured -> RadioOutput.PHONE
    ssid != null && ssid == settings.homeSsid -> settings.homeOutput
    else -> settings.awayOutput
}
