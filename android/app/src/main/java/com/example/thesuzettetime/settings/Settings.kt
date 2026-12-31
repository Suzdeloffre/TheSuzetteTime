package com.example.thesuzettetime.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.thesuzettetime.radio.RadioOutput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek

/** Maximum length of the reader portrait accepted by the server (docs/contrat-edition.md). */
const val PORTRAIT_MAX = 4000

/** The speaker's player on the home server, reached through Tailscale. */
const val DEFAULT_SPEAKER_URL = "https://lifequest.tail06bb9b.ts.net:8444"

/** User settings. Days are ISO numbers (1 = Monday ... 7 = Sunday). Shared contract of V1: see docs/contrat-edition.md. */
data class Settings(
    // Kept only to time the edition downloads (30 min before this hour); the wake-up itself moved to "Suzette Réveil".
    // The old wake_mode, music_minutes, alarm_sound and radio_enabled keys stay in the DataStore, ignored.
    val hour: Int = 7,
    val minute: Int = 0,
    val days: Set<DayOfWeek> = DayOfWeek.values().toSet(),
    val articleCount: Int = 6,
    // V1: phone voice for local sections (null = system default) and speech rate (0.5 to 2.0).
    val voiceName: String? = null,
    val speechRate: Float = 0.9f,
    // V1: server access (base URL and personal bearer token), empty = demo edition only.
    val serverUrl: String = "",
    val apiToken: String = "",
    // V1 (F23): birth data, stored on the phone and sent only to the private server. Never in git.
    val birthDate: String? = null, // AAAA-MM-JJ
    val birthTime: String? = null, // HH:MM local time
    val birthPlace: String? = null,
    val birthLatitude: Double? = null,
    val birthLongitude: Double? = null,
    // V1 (F20): weather place.
    val weatherPlace: String = "Besançon",
    val weatherLatitude: Double = 47.24,
    val weatherLongitude: Double = 6.02,
    // V2 (F32): the "letter" (10 o'clock journal) alarm, every day by default.
    val letterEnabled: Boolean = true,
    val letterHour: Int = 10,
    val letterMinute: Int = 0,
    // Reader portrait (free text, max [PORTRAIT_MAX] characters), sent to the server in PUT /v1/profil.
    val readerPortrait: String = "",
    // Radio output: the speaker's player (token typed by the user, never built in), the output at home and away,
    // and the Wi-Fi remembered as home.
    val speakerUrl: String = DEFAULT_SPEAKER_URL,
    val speakerToken: String = "",
    val homeOutput: RadioOutput = RadioOutput.SPEAKER,
    val awayOutput: RadioOutput = RadioOutput.PHONE,
    val homeSsid: String? = null,
)

/**
 * [defaultServerUrl] and [defaultApiToken] are prefilled at build time from the local `cles` folder
 * (BuildConfig); a blank stored value falls back to them, so the long token never has to be typed.
 */
class SettingsRepository(
    private val store: DataStore<Preferences>,
    private val defaultServerUrl: String = com.example.thesuzettetime.BuildConfig.DEFAULT_SERVER_URL,
    private val defaultApiToken: String = com.example.thesuzettetime.BuildConfig.DEFAULT_API_TOKEN,
) {

    private object Keys {
        val HOUR = intPreferencesKey("hour")
        val MINUTE = intPreferencesKey("minute")
        val DAYS = intPreferencesKey("days_mask")
        val ARTICLES = intPreferencesKey("article_count")
        val VOICE = stringPreferencesKey("voice_name")
        val RATE = floatPreferencesKey("speech_rate")
        val SERVER = stringPreferencesKey("server_url")
        val TOKEN = stringPreferencesKey("api_token")
        val BIRTH_DATE = stringPreferencesKey("birth_date")
        val BIRTH_TIME = stringPreferencesKey("birth_time")
        val BIRTH_PLACE = stringPreferencesKey("birth_place")
        val BIRTH_LAT = doublePreferencesKey("birth_lat")
        val BIRTH_LON = doublePreferencesKey("birth_lon")
        val W_PLACE = stringPreferencesKey("weather_place")
        val W_LAT = doublePreferencesKey("weather_lat")
        val W_LON = doublePreferencesKey("weather_lon")
        val LETTER_ON = booleanPreferencesKey("letter_enabled")
        val LETTER_HOUR = intPreferencesKey("letter_hour")
        val LETTER_MINUTE = intPreferencesKey("letter_minute")
        val PORTRAIT = stringPreferencesKey("reader_portrait")
        val SPEAKER_URL = stringPreferencesKey("speaker_url")
        val SPEAKER_TOKEN = stringPreferencesKey("speaker_token")
        val HOME_OUTPUT = stringPreferencesKey("home_output")
        val AWAY_OUTPUT = stringPreferencesKey("away_output")
        val HOME_SSID = stringPreferencesKey("home_ssid")
    }

    val settings: Flow<Settings> = store.data.map { p ->
        val d = Settings()
        Settings(
            hour = p[Keys.HOUR] ?: d.hour,
            minute = p[Keys.MINUTE] ?: d.minute,
            days = p[Keys.DAYS]?.let(::maskToDays) ?: d.days,
            articleCount = p[Keys.ARTICLES] ?: d.articleCount,
            voiceName = p[Keys.VOICE]?.takeIf { it.isNotBlank() },
            speechRate = p[Keys.RATE] ?: d.speechRate,
            serverUrl = p[Keys.SERVER]?.takeIf { it.isNotBlank() } ?: defaultServerUrl,
            apiToken = p[Keys.TOKEN]?.takeIf { it.isNotBlank() } ?: defaultApiToken,
            birthDate = p[Keys.BIRTH_DATE]?.takeIf { it.isNotBlank() },
            birthTime = p[Keys.BIRTH_TIME]?.takeIf { it.isNotBlank() },
            birthPlace = p[Keys.BIRTH_PLACE]?.takeIf { it.isNotBlank() },
            birthLatitude = p[Keys.BIRTH_LAT],
            birthLongitude = p[Keys.BIRTH_LON],
            weatherPlace = p[Keys.W_PLACE] ?: d.weatherPlace,
            weatherLatitude = p[Keys.W_LAT] ?: d.weatherLatitude,
            weatherLongitude = p[Keys.W_LON] ?: d.weatherLongitude,
            letterEnabled = p[Keys.LETTER_ON] ?: d.letterEnabled,
            letterHour = p[Keys.LETTER_HOUR] ?: d.letterHour,
            letterMinute = p[Keys.LETTER_MINUTE] ?: d.letterMinute,
            readerPortrait = p[Keys.PORTRAIT] ?: d.readerPortrait,
            speakerUrl = p[Keys.SPEAKER_URL]?.takeIf { it.isNotBlank() } ?: d.speakerUrl,
            speakerToken = p[Keys.SPEAKER_TOKEN].orEmpty(),
            homeOutput = output(p[Keys.HOME_OUTPUT]) ?: d.homeOutput,
            awayOutput = output(p[Keys.AWAY_OUTPUT]) ?: d.awayOutput,
            homeSsid = p[Keys.HOME_SSID]?.takeIf { it.isNotBlank() },
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun save(s: Settings) {
        store.edit { p ->
            p[Keys.HOUR] = s.hour.coerceIn(0, 23)
            p[Keys.MINUTE] = s.minute.coerceIn(0, 59)
            p[Keys.DAYS] = daysToMask(s.days)
            p[Keys.ARTICLES] = s.articleCount.coerceIn(5, 10)
            p[Keys.VOICE] = s.voiceName.orEmpty()
            p[Keys.RATE] = s.speechRate.coerceIn(0.5f, 2.0f)
            p[Keys.SERVER] = s.serverUrl.trim().trimEnd('/')
            p[Keys.TOKEN] = s.apiToken.trim()
            p[Keys.BIRTH_DATE] = s.birthDate.orEmpty()
            p[Keys.BIRTH_TIME] = s.birthTime.orEmpty()
            p[Keys.BIRTH_PLACE] = s.birthPlace.orEmpty()
            s.birthLatitude?.let { p[Keys.BIRTH_LAT] = it } ?: p.remove(Keys.BIRTH_LAT)
            s.birthLongitude?.let { p[Keys.BIRTH_LON] = it } ?: p.remove(Keys.BIRTH_LON)
            p[Keys.W_PLACE] = s.weatherPlace
            p[Keys.W_LAT] = s.weatherLatitude
            p[Keys.W_LON] = s.weatherLongitude
            p[Keys.LETTER_ON] = s.letterEnabled
            p[Keys.LETTER_HOUR] = s.letterHour.coerceIn(0, 23)
            p[Keys.LETTER_MINUTE] = s.letterMinute.coerceIn(0, 59)
            p[Keys.PORTRAIT] = s.readerPortrait.take(PORTRAIT_MAX)
            p[Keys.SPEAKER_URL] = s.speakerUrl.trim().trimEnd('/')
            p[Keys.SPEAKER_TOKEN] = s.speakerToken.trim()
            p[Keys.HOME_OUTPUT] = s.homeOutput.name
            p[Keys.AWAY_OUTPUT] = s.awayOutput.name
            p[Keys.HOME_SSID] = s.homeSsid.orEmpty()
        }
    }

    private fun output(name: String?): RadioOutput? = RadioOutput.values().firstOrNull { it.name == name }

    companion object {
        fun daysToMask(days: Set<DayOfWeek>): Int = days.fold(0) { acc, d -> acc or (1 shl (d.value - 1)) }
        fun maskToDays(mask: Int): Set<DayOfWeek> =
            DayOfWeek.values().filter { mask and (1 shl (it.value - 1)) != 0 }.toSet()
    }
}
