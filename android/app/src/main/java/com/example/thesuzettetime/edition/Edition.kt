package com.example.thesuzettetime.edition

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Daily edition, as defined by docs/contrat-edition.md (schema_version 1). */
@Serializable
data class Edition(
    @SerialName("schema_version") val schemaVersion: Int,
    val date: String,
    @SerialName("generated_at") val generatedAt: String,
    val fallback: Boolean = false,
    val articles: List<Article> = emptyList(),
    val weather: Weather? = null,
    val horoscope: Horoscope? = null,
    val radio: Radio = Radio(),
    val report: Report? = null,
    val alerts: List<String> = emptyList(),
)

@Serializable
data class Article(
    val id: String,
    val title: String,
    val excerpt: String,
    val source: String,
    val theme: String,
    val url: String,
    val lang: String = "fr",
    @SerialName("published_at") val publishedAt: String? = null,
    val paywall: Boolean = false,
    val score: Double = 0.0,
    @SerialName("also_covered_by") val alsoCoveredBy: List<String> = emptyList(),
)

@Serializable
data class Weather(
    val place: String,
    @SerialName("summary_fr") val summaryFr: String,
    @SerialName("t_min") val tMin: Double,
    @SerialName("t_max") val tMax: Double,
    @SerialName("precip_mm") val precipMm: Double = 0.0,
    @SerialName("weather_code") val weatherCode: Int = 0,
)

@Serializable
data class Horoscope(val western: String = "", val chinese: String = "", val disclaimer: String = "")

@Serializable
data class Radio(val segments: List<Segment> = emptyList())

@Serializable
data class Segment(
    val id: String,
    val title: String,
    val audio: String,
    @SerialName("duration_s") val durationS: Double = 0.0,
    val subtitles: List<Subtitle> = emptyList(),
)

@Serializable
data class Subtitle(@SerialName("start_s") val startS: Double, @SerialName("end_s") val endS: Double, val text: String)

@Serializable
data class Report(val json: String = "", val markdown: String = "")

object EditionParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): Edition = json.decodeFromString(Edition.serializer(), text)
}
