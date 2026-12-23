package com.example.suzettereveil.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek

/** Settings of the alarm. Days are ISO numbers (1 = Monday ... 7 = Sunday). */
data class Settings(
    /** Alarm on or off (off by default: nothing rings until the user turns it on). */
    val enabled: Boolean = false,
    val hour: Int = 7,
    val minute: Int = 0,
    val days: Set<DayOfWeek> = DayOfWeek.values().toSet(),
    /** Seconds of alarm sound (fading in) before the voice starts; 0 = the voice starts at once. */
    val musicSeconds: Int = 120,
    /** Alarm sound (URI string); null = the phone's default alarm sound. */
    val alarmSound: String? = null,
    /** Pace of the voice (0.5 to 2.0); 0.9 is the pace of the journal's voice. */
    val speechRate: Float = 0.9f,
    /** LifeQuest (read only): base address of the BFF and device token. Blank = the phone's own agenda and tasks. */
    val lifequestUrl: String = "",
    val deviceToken: String = "",
    /** Weather place (Open-Meteo, no key). Defaults are the server's weather place (serveur/config/reglages.yaml). */
    val weatherPlace: String = "Besançon",
    val weatherLatitude: Double = 47.2378,
    val weatherLongitude: Double = 6.0241,
) {
    val lifequestConfigured: Boolean get() = lifequestUrl.isNotBlank() && deviceToken.isNotBlank()
}

class SettingsRepository(private val store: DataStore<Preferences>) {

    private object Keys {
        val ENABLED = booleanPreferencesKey("enabled")
        val HOUR = intPreferencesKey("hour")
        val MINUTE = intPreferencesKey("minute")
        val DAYS = intPreferencesKey("days_mask")
        /** Old setting in minutes: only read, when [MUSIC_S] was never written. */
        val MUSIC_MIN = intPreferencesKey("music_minutes")
        val MUSIC_S = intPreferencesKey("music_seconds")
        val ALARM_SOUND = stringPreferencesKey("alarm_sound")
        val RATE = floatPreferencesKey("speech_rate")
        val LQ_URL = stringPreferencesKey("lifequest_url")
        val LQ_TOKEN = stringPreferencesKey("device_token")
        val W_PLACE = stringPreferencesKey("weather_place")
        val W_LAT = doublePreferencesKey("weather_lat")
        val W_LON = doublePreferencesKey("weather_lon")
    }

    val settings: Flow<Settings> = store.data.map { p ->
        val d = Settings()
        Settings(
            enabled = p[Keys.ENABLED] ?: d.enabled,
            hour = p[Keys.HOUR] ?: d.hour,
            minute = p[Keys.MINUTE] ?: d.minute,
            days = p[Keys.DAYS]?.let(::maskToDays) ?: d.days,
            musicSeconds = p[Keys.MUSIC_S] ?: p[Keys.MUSIC_MIN]?.let { it * 60 } ?: d.musicSeconds,
            alarmSound = p[Keys.ALARM_SOUND]?.takeIf { it.isNotBlank() },
            speechRate = p[Keys.RATE] ?: d.speechRate,
            lifequestUrl = p[Keys.LQ_URL] ?: d.lifequestUrl,
            deviceToken = p[Keys.LQ_TOKEN] ?: d.deviceToken,
            weatherPlace = p[Keys.W_PLACE] ?: d.weatherPlace,
            weatherLatitude = p[Keys.W_LAT] ?: d.weatherLatitude,
            weatherLongitude = p[Keys.W_LON] ?: d.weatherLongitude,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun save(s: Settings) {
        store.edit { p ->
            p[Keys.ENABLED] = s.enabled
            p[Keys.HOUR] = s.hour.coerceIn(0, 23)
            p[Keys.MINUTE] = s.minute.coerceIn(0, 59)
            p[Keys.DAYS] = daysToMask(s.days)
            p[Keys.MUSIC_S] = clampMusicSeconds(s.musicSeconds)
            p[Keys.ALARM_SOUND] = s.alarmSound.orEmpty()
            p[Keys.RATE] = s.speechRate.coerceIn(0.5f, 2.0f)
            p[Keys.LQ_URL] = s.lifequestUrl.trim().trimEnd('/')
            p[Keys.LQ_TOKEN] = s.deviceToken.trim()
            p[Keys.W_PLACE] = s.weatherPlace.trim()
            p[Keys.W_LAT] = s.weatherLatitude
            p[Keys.W_LON] = s.weatherLongitude
        }
    }

    companion object {
        const val MIN_MUSIC_SECONDS = 10
        const val MAX_MUSIC_SECONDS = 3600

        /** 0 (no music) stays 0; any other duration is kept between 10 seconds and 60 minutes. */
        fun clampMusicSeconds(seconds: Int): Int =
            if (seconds <= 0) 0 else seconds.coerceIn(MIN_MUSIC_SECONDS, MAX_MUSIC_SECONDS)

        fun daysToMask(days: Set<DayOfWeek>): Int = days.fold(0) { acc, d -> acc or (1 shl (d.value - 1)) }
        fun maskToDays(mask: Int): Set<DayOfWeek> =
            DayOfWeek.values().filter { mask and (1 shl (it.value - 1)) != 0 }.toSet()
    }
}

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Application-wide access to the settings. */
fun Context.settingsRepository(): SettingsRepository = SettingsRepository(applicationContext.settingsStore)
