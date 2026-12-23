package com.example.suzettereveil.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        repo = SettingsRepository(store)
    }

    @After fun tearDown() = scope.cancel()

    @Test fun A212_defaultsOnFirstLaunch() = runBlocking {
        val s = repo.current()
        assertFalse("nothing rings until the user turns the alarm on", s.enabled)
        assertEquals(7, s.hour); assertEquals(0, s.minute)
        assertEquals(DayOfWeek.values().toSet(), s.days)
        assertEquals(120, s.musicSeconds)
        assertEquals("", s.lifequestUrl); assertEquals("", s.deviceToken)
        assertFalse(s.lifequestConfigured)
        // default weather place = the server's (serveur/config/reglages.yaml: Besançon 47.2378, 6.0241)
        assertEquals("Besançon", s.weatherPlace)
        assertEquals(47.2378, s.weatherLatitude, 0.0); assertEquals(6.0241, s.weatherLongitude, 0.0)
    }

    @Test fun A212_everySettingIsStoredAndReadBack() = runBlocking {
        val wanted = Settings(
            enabled = true, hour = 6, minute = 45, days = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), musicSeconds = 300,
            alarmSound = "content://media/internal/audio/media/7", speechRate = 1.1f,
            lifequestUrl = "http://100.64.0.1:8080", deviceToken = "lqd_abc",
            weatherPlace = "Dijon", weatherLatitude = 47.32, weatherLongitude = 5.04,
        )
        repo.save(wanted)
        assertEquals(wanted, repo.current())
        assertTrue(repo.current().lifequestConfigured)
        // clearing the sound goes back to the phone's default alarm sound
        repo.save(wanted.copy(alarmSound = null))
        assertEquals(null, repo.current().alarmSound)
    }

    @Test fun A212_addressIsTrimmedAndLimitsAreEnforced() = runBlocking {
        repo.save(Settings(lifequestUrl = " http://lq:8080/ ", deviceToken = " lqd_x ", musicSeconds = 5940, hour = 30))
        val s = repo.current()
        assertEquals("http://lq:8080", s.lifequestUrl)
        assertEquals("lqd_x", s.deviceToken)
        assertEquals(3600, s.musicSeconds)
        assertEquals(23, s.hour)
    }
}
