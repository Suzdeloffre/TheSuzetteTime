package com.example.thesuzettetime.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import androidx.datastore.preferences.core.edit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.DayOfWeek

class SettingsRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repo: SettingsRepository

    @Before fun setUp() {
        val store = PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("s.preferences_pb").also { it.delete() } }
        repo = SettingsRepository(store, defaultServerUrl = "", defaultApiToken = "")
    }

    @After fun tearDown() = scope.cancel()

    @Test fun defaultsOnFirstLaunch() = runBlocking { // A-02
        val s = repo.current()
        assertEquals(7, s.hour); assertEquals(0, s.minute)
        assertEquals(DayOfWeek.values().toSet(), s.days)
        assertEquals(6, s.articleCount)
    }

    @Test fun A132_v2SettingsHaveDefaultsAndAreReadBack() = runBlocking {
        val d = repo.current()
        assertEquals(true, d.letterEnabled); assertEquals(10, d.letterHour); assertEquals(0, d.letterMinute)
        // settings saved by V1 never wrote the new keys: they are read with their defaults
        repo.save(d.copy(hour = 6))
        val wanted = d.copy(letterEnabled = false, letterHour = 9, letterMinute = 45)
        repo.save(wanted)
        assertEquals(wanted, repo.current())
    }

    @Test fun savesAndReadsBackSettings() = runBlocking { // A-02
        val wanted = Settings(
            hour = 6, minute = 45, days = setOf(DayOfWeek.MONDAY, DayOfWeek.SATURDAY),
            articleCount = 8,
        )
        repo.save(wanted)
        assertEquals(wanted, repo.current())
    }

    @Test fun storesBirthData() = runBlocking { // A-42
        val wanted = Settings(
            birthDate = "1990-04-12", birthTime = "08:30", birthPlace = "Lieu d'essai",
            birthLatitude = 12.5, birthLongitude = -3.25,
        )
        repo.save(wanted)
        val read = repo.current()
        assertEquals("1990-04-12", read.birthDate)
        assertEquals("08:30", read.birthTime)
        assertEquals("Lieu d'essai", read.birthPlace)
        assertEquals(12.5, read.birthLatitude!!, 0.0)
        assertEquals(-3.25, read.birthLongitude!!, 0.0)
        // Clearing the fields removes them
        repo.save(wanted.copy(birthDate = null, birthTime = null, birthPlace = null, birthLatitude = null, birthLongitude = null))
        assertEquals(Settings(), repo.current())
    }

    @Test fun prefilledServerIsUsedUntilTypedOtherwise() = runBlocking {
        // Server address and token come from the build (local cles folder) so the long token is never typed.
        val store = PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("p.preferences_pb").also { it.delete() } }
        val prefilled = SettingsRepository(store, defaultServerUrl = "https://exemple.run.app", defaultApiToken = "jeton-long")
        assertEquals("https://exemple.run.app", prefilled.current().serverUrl)
        assertEquals("jeton-long", prefilled.current().apiToken)
        // Saving other settings (blank server fields) keeps the prefilled values.
        prefilled.save(prefilled.current().copy(articleCount = 7, serverUrl = "", apiToken = ""))
        assertEquals("jeton-long", prefilled.current().apiToken)
        // A value typed in Settings wins.
        prefilled.save(prefilled.current().copy(serverUrl = "https://autre.run.app"))
        assertEquals("https://autre.run.app", prefilled.current().serverUrl)
    }

    @Test fun A161_readerPortraitIsPersistedAndDefaultsToEmpty() = runBlocking {
        assertEquals("", repo.current().readerPortrait)
        repo.save(repo.current().copy(readerPortrait = "Je lis le matin.\nPas de sport."))
        assertEquals("Je lis le matin.\nPas de sport.", repo.current().readerPortrait)
        repo.save(repo.current().copy(readerPortrait = "x".repeat(5000)))
        assertEquals(PORTRAIT_MAX, repo.current().readerPortrait.length)
    }

    @Test fun A188_wakeModeSettingsAreGoneAndOldKeysAreIgnored() = runBlocking {
        val names = Settings::class.java.declaredFields.map { it.name }
        listOf("wakeMode", "musicMinutes", "alarmSound").forEach { assertEquals(it, false, it in names) }
        // A DataStore written by an older version still holds the wake keys: they are read without error and left alone.
        val store = PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("old.preferences_pb").also { it.delete() } }
        store.edit {
            it[androidx.datastore.preferences.core.booleanPreferencesKey("wake_mode")] = true
            it[androidx.datastore.preferences.core.intPreferencesKey("music_minutes")] = 9
            it[androidx.datastore.preferences.core.stringPreferencesKey("alarm_sound")] = "content://media/internal/audio/media/7"
            it[androidx.datastore.preferences.core.intPreferencesKey("article_count")] = 8
        }
        val old = SettingsRepository(store, defaultServerUrl = "", defaultApiToken = "")
        assertEquals(8, old.current().articleCount)
        old.save(old.current())
        assertEquals(8, old.current().articleCount)
        assertEquals(true, store.data.first()[androidx.datastore.preferences.core.booleanPreferencesKey("wake_mode")])
    }

    @Test fun A270_radioOptionIsGoneAndOldKeyIsIgnored() = runBlocking {
        assertEquals(false, "radioEnabled" in Settings::class.java.declaredFields.map { it.name })
        val key = androidx.datastore.preferences.core.booleanPreferencesKey("radio_enabled")
        val store = PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("radio.preferences_pb").also { it.delete() } }
        store.edit { it[key] = false }
        val old = SettingsRepository(store, defaultServerUrl = "", defaultApiToken = "")
        old.save(old.current().copy(articleCount = 8))
        assertEquals(8, old.current().articleCount)
        assertEquals(false, store.data.first()[key]) // left alone: no destructive migration
    }
}
