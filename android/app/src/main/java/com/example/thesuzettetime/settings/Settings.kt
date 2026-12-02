package com.example.thesuzettetime.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek

/** User settings of V0a. Days are ISO numbers (1 = Monday ... 7 = Sunday). */
data class Settings(
    val hour: Int = 7,
    val minute: Int = 0,
    val days: Set<DayOfWeek> = DayOfWeek.values().toSet(),
    val radioEnabled: Boolean = true,
    val wakeMode: Boolean = false,
    val musicMinutes: Int = 2,
    val articleCount: Int = 6,
)

class SettingsRepository(private val store: DataStore<Preferences>) {

    private object Keys {
        val HOUR = intPreferencesKey("hour")
        val MINUTE = intPreferencesKey("minute")
        val DAYS = intPreferencesKey("days_mask")
        val RADIO = booleanPreferencesKey("radio_enabled")
        val WAKE = booleanPreferencesKey("wake_mode")
        val MUSIC = intPreferencesKey("music_minutes")
        val ARTICLES = intPreferencesKey("article_count")
    }

    val settings: Flow<Settings> = store.data.map { p ->
        val d = Settings()
        Settings(
            hour = p[Keys.HOUR] ?: d.hour,
            minute = p[Keys.MINUTE] ?: d.minute,
            days = p[Keys.DAYS]?.let(::maskToDays) ?: d.days,
            radioEnabled = p[Keys.RADIO] ?: d.radioEnabled,
            wakeMode = p[Keys.WAKE] ?: d.wakeMode,
            musicMinutes = p[Keys.MUSIC] ?: d.musicMinutes,
            articleCount = p[Keys.ARTICLES] ?: d.articleCount,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun save(s: Settings) {
        store.edit { p ->
            p[Keys.HOUR] = s.hour.coerceIn(0, 23)
            p[Keys.MINUTE] = s.minute.coerceIn(0, 59)
            p[Keys.DAYS] = daysToMask(s.days)
            p[Keys.RADIO] = s.radioEnabled
            p[Keys.WAKE] = s.wakeMode
            p[Keys.MUSIC] = s.musicMinutes.coerceIn(0, 60)
            p[Keys.ARTICLES] = s.articleCount.coerceIn(5, 10)
        }
    }

    companion object {
        fun daysToMask(days: Set<DayOfWeek>): Int = days.fold(0) { acc, d -> acc or (1 shl (d.value - 1)) }
        fun maskToDays(mask: Int): Set<DayOfWeek> =
            DayOfWeek.values().filter { mask and (1 shl (it.value - 1)) != 0 }.toSet()
    }
}
