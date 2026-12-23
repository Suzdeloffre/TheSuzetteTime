package com.example.suzettereveil.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.example.suzettereveil.ui.settings.MusicDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MusicDurationTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After fun tearDown() = scope.cancel()

    private fun store() =
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("m.preferences_pb").also { it.delete() } }

    @Test fun A223_oldSettingInMinutesBecomesSeconds() = runBlocking {
        val store = store()
        val repo = SettingsRepository(store)
        store.edit { it[intPreferencesKey("music_minutes")] = 3 }
        assertEquals(180, repo.current().musicSeconds)
        repo.save(repo.current().copy(hour = 8)) // saving something else keeps the duration
        assertEquals(180, repo.current().musicSeconds)
        repo.save(repo.current().copy(musicSeconds = 20)) // the new value wins over the old one
        assertEquals(20, repo.current().musicSeconds)
    }

    @Test fun A223_oldZeroMinutesStaysNoMusic() = runBlocking {
        val store = store()
        store.edit { it[intPreferencesKey("music_minutes")] = 0 }
        assertEquals(0, SettingsRepository(store).current().musicSeconds)
    }

    @Test fun A224_secondsAreBounded() = runBlocking {
        val repo = SettingsRepository(store())
        for ((asked, kept) in listOf(-4 to 0, 0 to 0, 3 to 10, 10 to 10, 45 to 45, 600 to 600, 99_999 to 3600)) {
            repo.save(Settings(musicSeconds = asked))
            assertEquals("asked $asked", kept, repo.current().musicSeconds)
        }
    }

    @Test fun A224_stepsAndFineAdjustmentOfTheSettingsScreen() {
        assertEquals(listOf(0, 10, 15), MusicDuration.STEPS.take(3))
        for (minutes in 1..15) assertEquals(minutes * 60, MusicDuration.STEPS[MusicDuration.index(minutes * 60)])
        assertEquals(10, MusicDuration.nudge(0, 5))
        assertEquals(0, MusicDuration.nudge(10, -5))
        assertEquals(65, MusicDuration.nudge(60, 5))
        assertEquals("10 s", MusicDuration.label(10))
        assertEquals("1 min 5 s", MusicDuration.label(65))
        assertEquals("2 min", MusicDuration.label(120))
    }
}
