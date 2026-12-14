package com.example.thesuzettetime.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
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
        assertEquals(true, s.radioEnabled)
        assertEquals(false, s.wakeMode)
        assertEquals(6, s.articleCount)
        assertEquals(2, s.musicMinutes)
    }

    @Test fun A132_v2SettingsHaveDefaultsAndAreReadBack() = runBlocking {
        val d = repo.current()
        assertEquals(true, d.letterEnabled); assertEquals(10, d.letterHour); assertEquals(0, d.letterMinute)
        assertEquals(null, d.alarmSound)
        // settings saved by V1 never wrote the new keys: they are read with their defaults
        repo.save(d.copy(hour = 6))
        val wanted = d.copy(letterEnabled = false, letterHour = 9, letterMinute = 45, alarmSound = "content://media/internal/audio/media/7")
        repo.save(wanted)
        assertEquals(wanted, repo.current())
        // clearing the sound goes back to the phone's default
        repo.save(wanted.copy(alarmSound = null))
        assertEquals(null, repo.current().alarmSound)
    }

    @Test fun savesAndReadsBackSettings() = runBlocking { // A-02
        val wanted = Settings(
            hour = 6, minute = 45, days = setOf(DayOfWeek.MONDAY, DayOfWeek.SATURDAY),
            radioEnabled = false, wakeMode = true, musicMinutes = 5, articleCount = 8,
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
        prefilled.save(prefilled.current().copy(wakeMode = true, serverUrl = "", apiToken = ""))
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
}
