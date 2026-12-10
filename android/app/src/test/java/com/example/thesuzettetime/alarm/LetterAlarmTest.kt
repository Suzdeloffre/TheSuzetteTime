package com.example.thesuzettetime.alarm

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LetterAlarmTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val paris = ZoneId.of("Europe/Paris")

    @Before fun grant() {
        shadowOf(app as android.app.Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun posted() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications

    @Test fun A129_nextLetterTriggerIsTenOClockThenTomorrow() {
        val s = Settings()
        assertEquals(10, s.letterHour); assertEquals(0, s.letterMinute); assertTrue(s.letterEnabled)
        val morning = ZonedDateTime.of(2026, 12, 9, 7, 0, 0, 0, paris)
        assertEquals(ZonedDateTime.of(2026, 12, 9, 10, 0, 0, 0, paris), AlarmScheduler.nextLetterTrigger(morning, s))
        val after = ZonedDateTime.of(2026, 12, 9, 10, 0, 1, 0, paris)
        assertEquals(ZonedDateTime.of(2026, 12, 10, 10, 0, 0, 0, paris), AlarmScheduler.nextLetterTrigger(after, s))
        assertEquals(ZonedDateTime.of(2026, 12, 9, 18, 30, 0, 0, paris),
            AlarmScheduler.nextLetterTrigger(morning, s.copy(letterHour = 18, letterMinute = 30)))
        assertNull(AlarmScheduler.nextLetterTrigger(morning, s.copy(letterEnabled = false)))
    }

    @Test fun A130_wakeAlarmDoesNotPostTheLetter() {
        // wake mode off: the alarm does nothing (and never the letter)
        AlarmReceiver().onReceive(app, Intent(AlarmScheduler.ACTION_ALARM))
        assertEquals(0, posted().size)
    }

    @Test fun A131_letterAlarmPostsTheLetter() {
        runBlocking { LetterAlarmReceiver.handle(app) }
        assertEquals(1, posted().size)
    }

    @Test fun A131_letterAlarmDownloadsThenPostsEvenIfDownloadFails() {
        val worker = com.example.thesuzettetime.edition.EditionDownloadWorker
        val saved = worker.repositoryFactory
        var called = false
        worker.repositoryFactory = { called = true; throw java.io.IOException("réseau coupé") }
        try {
            runBlocking {
                app.settingsRepository().save(Settings(serverUrl = "http://serveur.test", apiToken = "t"))
                LetterAlarmReceiver.handle(app)
            }
            assertTrue("download attempted", called)
            assertEquals(1, posted().size) // the letter comes anyway, from the cached edition
        } finally {
            worker.repositoryFactory = saved
        }
    }

    @Test fun A129_bootSchedulesBothAlarms() {
        val am = app.getSystemService(android.app.AlarmManager::class.java)
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        // default settings: wake mode off, letter on => exactly the letter alarm
        assertEquals(1, shadowOf(am).scheduledAlarms.size)
        val s = Settings(wakeMode = true)
        AlarmScheduler.schedule(app, s)
        assertEquals(2, shadowOf(am).scheduledAlarms.size)
    }
}
