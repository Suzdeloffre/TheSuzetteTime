package com.example.suzettereveil.data

import com.example.suzettereveil.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

@Serializable private data class ForecastDto(val daily: DailyDto? = null, val hourly: HourlyDto? = null)
@Serializable private data class DailyDto(
    @SerialName("weather_code") val weatherCode: List<Int?> = emptyList(),
    @SerialName("temperature_2m_max") val max: List<Double?> = emptyList(),
    @SerialName("temperature_2m_min") val min: List<Double?> = emptyList(),
)
@Serializable private data class HourlyDto(
    val time: List<String> = emptyList(),
    @SerialName("weather_code") val weatherCode: List<Int?> = emptyList(),
)

/** What the forecast says for one day. [rainy] lists the parts of the day with precipitation, in order. */
data class DayForecast(val min: Int, val max: Int, val dayCode: Int, val rainy: List<Pair<String, Int>>)

/** WMO weather codes in French, and the sentence read by the alarm. Pure functions. */
object WeatherText {
    /** Parts of the day, by hour of the day: [from, to). */
    private val parts = listOf("le matin" to 6..11, "l'après-midi" to 12..17, "le soir" to 18..23)

    /** Sky and weather as a short noun phrase (no article), for the daily summary. */
    fun sky(code: Int): String = when (code) {
        0 -> "ciel dégagé"
        1 -> "ciel plutôt dégagé"
        2 -> "ciel partiellement nuageux"
        3 -> "ciel couvert"
        45, 48 -> "brouillard"
        else -> precipitation(code) ?: "temps variable"
    }

    /** The precipitation of a WMO code, or null for a code without precipitation. */
    fun precipitation(code: Int): String? = when (code) {
        51, 53 -> "bruine"
        55 -> "bruine dense"
        56, 57 -> "bruine verglaçante"
        61 -> "pluie faible"
        63 -> "pluie"
        65 -> "pluie forte"
        66, 67 -> "pluie verglaçante"
        71 -> "neige faible"
        73 -> "neige"
        75 -> "neige abondante"
        77 -> "grains de neige"
        80, 81 -> "averses"
        82 -> "fortes averses"
        85, 86 -> "averses de neige"
        95 -> "orages"
        96, 99 -> "orages avec grêle"
        else -> null
    }

    /** Spoken temperature: "moins 2" for negative values. */
    fun degrees(t: Int): String = if (t < 0) "moins ${-t}" else "$t"

    /** Higher is worse: used to pick the code that stands for a part of the day. */
    private fun severity(code: Int): Int = when (code) {
        in 95..99 -> 5
        in 80..86 -> 4
        in 71..77 -> 4
        in 61..67 -> 3
        in 51..57 -> 2
        else -> 0
    }

    /** "Il fera entre 2 et 8 degrés, averses l'après-midi." (or the sky of the day when it does not rain). */
    fun sentence(f: DayForecast): String {
        val temp = if (f.min == f.max) "Il fera ${degrees(f.max)} degrés"
        else "Il fera entre ${degrees(f.min)} et ${degrees(f.max)} degrés"
        val what = if (f.rainy.isEmpty()) sky(f.dayCode)
        else f.rainy.joinToString(", puis ") { (part, code) -> "${precipitation(code)} $part" }
        return "$temp, $what."
    }

    /** Reads the Open-Meteo answer of [date]. Null when the answer is unusable. */
    fun parse(raw: String, date: LocalDate): DayForecast? = runCatching {
        val j = Json { ignoreUnknownKeys = true; isLenient = true }.decodeFromString<ForecastDto>(raw)
        val d = j.daily ?: return null
        val min = d.min.firstOrNull() ?: return null
        val max = d.max.firstOrNull() ?: return null
        val rainy = ArrayList<Pair<String, Int>>()
        val h = j.hourly
        if (h != null) {
            for ((label, hours) in parts) {
                val worst = h.time.indices
                    .filter { i -> h.time[i].startsWith(date.toString()) && h.time[i].substring(11, 13).toInt() in hours }
                    .mapNotNull { h.weatherCode.getOrNull(it) }
                    .filter { precipitation(it) != null }
                    .maxByOrNull { severity(it) }
                if (worst != null) rainy += label to worst
            }
        }
        DayForecast(min.roundToInt(), max.roundToInt(), d.weatherCode.firstOrNull() ?: 0, rainy)
    }.getOrNull()
}

/** Open-Meteo, directly from the phone (free, no key). */
class WeatherClient(private val fetcher: HttpFetcher = UrlFetcher) {

    fun url(s: Settings): String =
        "https://api.open-meteo.com/v1/forecast?latitude=${coord(s.weatherLatitude)}&longitude=${coord(s.weatherLongitude)}" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min&hourly=weather_code" +
            "&timezone=auto&forecast_days=1"

    private fun coord(v: Double) = String.format(Locale.ROOT, "%.4f", v)

    /** The spoken weather section, or null when the forecast cannot be read (offline, bad answer). */
    suspend fun forecast(s: Settings, date: LocalDate, timeoutMs: Int = 5_000): DayForecast? = withContext(Dispatchers.IO) {
        runCatching { fetcher.get(url(s), emptyMap(), timeoutMs) }.getOrNull()?.let { WeatherText.parse(it, date) }
    }
}
