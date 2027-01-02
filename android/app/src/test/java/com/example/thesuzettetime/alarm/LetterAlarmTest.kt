package com.example.thesuzettetime.alarm

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.thesuzettetime.edition.EditionDownloadScheduler
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun A131_letterAlarmPostsTheLetter() {
        runBlocking { LetterAlarmReceiver.handle(app) }
        assertEquals(1, posted().size)
    }

    /** On 2 January 2027 the letter never came: the receiver was downloading the 9:30 update before posting it. */
    @Test fun A131_letterIsPostedWithoutWaitingForTheDownload() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app) // network constraint not met: the download waits
        val worker = com.example.thesuzettetime.edition.EditionDownloadWorker
        val saved = worker.repositoryFactory
        var called = false
        worker.repositoryFactory = { called = true; throw java.io.IOException("réseau coupé") }
        try {
            runBlocking {
                app.settingsRepository().save(Settings(serverUrl = "http://serveur.test", apiToken = "t"))
                LetterAlarmReceiver.handle(app)
            }
            assertEquals(1, posted().size)
            assertFalse("no download inside the receiver", called)
            val queued = WorkManager.getInstance(app).getWorkInfosForUniqueWork(EditionDownloadScheduler.NOW_WORK).get()
            assertEquals(1, queued.size)
        } finally {
            worker.repositoryFactory = saved
        }
    }

    @Test fun A129_bootSchedulesTheLetterAlarm() {
        val am = app.getSystemService(android.app.AlarmManager::class.java)
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(1, shadowOf(am).scheduledAlarms.size)
    }
}
