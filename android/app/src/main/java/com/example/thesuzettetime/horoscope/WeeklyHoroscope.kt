package com.example.thesuzettetime.horoscope

import com.example.thesuzettetime.edition.Subtitle
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Weekly horoscope, as defined by "Version 3 du contrat" in docs/contrat-edition.md (`GET /v1/horoscope/latest`). */
@Serializable
data class WeeklyHoroscope(
    @SerialName("week_start") val weekStart: String,
    @SerialName("generated_at") val generatedAt: String = "",
    val title: String = "",
    val chronicle: Chronicle = Chronicle(),
    val days: List<HoroscopeDay> = emptyList(),
    val audio: HoroscopeAudio? = null,
    val disclaimer: String = "",
    /** false when the chronicle was not written by a model (quota used up). */
    val ai: Boolean = true,
)

@Serializable
data class Chronicle(val western: String = "", val chinese: String = "")

@Serializable
data class HoroscopeDay(
    val date: String,
    val weekday: String = "",
    /** `favorable`, `neutre` or `delicat`. */
    val mood: String = "neutre",
    val summary: String = "",
    val watch: List<WatchItem> = emptyList(),
)

/** One point of attention: [domain] (travail, argent, amour, relations, sante, energie, creativite, voyage), [level] 1 to 3. */
@Serializable
data class WatchItem(val domain: String, val level: Int = 1, val text: String = "")

/** Same shape as a radio segment of an edition. An empty [audio] means the server's synthesis failed. */
@Serializable
data class HoroscopeAudio(
    val audio: String = "",
    @SerialName("duration_s") val durationS: Double = 0.0,
    val subtitles: List<Subtitle> = emptyList(),
)

object HoroscopeParser {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    fun parse(text: String): WeeklyHoroscope = json.decodeFromString(WeeklyHoroscope.serializer(), text)
}
