package com.example.thesuzettetime.edition

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Daily edition, as defined by docs/contrat-edition.md (schema_version 1 or 2; V2 fields are optional). */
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
    /** V2: 1 = night edition, 2+ = 9:30 update (F31). */
    val revision: Int = 1,
    @SerialName("updated_at") val updatedAt: String? = null,
    /** V2: wake-up sections (weather, horoscope); null in V1 editions (F36). */
    val wake: Radio? = null,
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
    /** Optional AI summary of a paywalled article; absent or null in older editions. */
    val summary: ArticleSummary? = null,
    /** V2: rank of the audio feature (1-3), 0 otherwise (F32). */
    val dossier: Int = 0,
    /** V2: long written version for the front page (F33). */
    @SerialName("long_summary") val longSummary: LongSummary? = null,
    /** V2: same subject already covered in the last month (F29). */
    @SerialName("follow_up") val followUp: FollowUp? = null,
)

@Serializable
data class LongSummary(
    val paragraphs: List<String> = emptyList(),
    val sources: List<String> = emptyList(),
    val author: String? = null,
)

@Serializable
data class FollowUp(val date: String = "", val title: String = "", val url: String = "")

@Serializable
data class ArticleSummary(val text: String = "", val sources: List<String> = emptyList()) {
    /** "Résumé d'après A, B et C" (names joined the French way), or just "Résumé" without sources. */
    fun credit(): String {
        val names = sources.filter { it.isNotBlank() }
        return when (names.size) {
            0 -> "Résumé"
            1 -> "Résumé d'après ${names[0]}"
            else -> "Résumé d'après ${names.dropLast(1).joinToString(", ")} et ${names.last()}"
        }
    }
}

/** The summary to show under a paywalled article, or null (no summary, blank text, or free article). */
fun Article.shownSummary(): ArticleSummary? = summary?.takeIf { paywall && it.text.isNotBlank() }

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
