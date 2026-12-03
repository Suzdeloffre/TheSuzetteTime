package com.example.thesuzettetime.edition

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.thesuzettetime.FakeServer
import com.example.thesuzettetime.sampleEditionText
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EditionDownloadWorkerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var latestStatus = 200
    private lateinit var server: FakeServer

    @Before fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        server = FakeServer { req ->
            when {
                req.path == "/v1/editions/latest" -> latestStatus to (if (latestStatus == 200) sampleEditionText().toByteArray() else ByteArray(0))
                req.path.startsWith("/v1/editions/2026-12-03/fichiers/audio/") -> 200 to "AUDIO".toByteArray()
                else -> 404 to ByteArray(0)
            }
        }
        runBlocking { context.settingsRepository().save(Settings(serverUrl = server.url, apiToken = "tok")) }
        File(context.cacheDir, "editions").deleteRecursively()
    }

    @After fun tearDown() = server.stop()

    private fun run() = runBlocking { TestListenableWorkerBuilder<EditionDownloadWorker>(context).build().doWork() }

    @Test fun downloadsEditionAndAudioToCache() { // A-14
        assertEquals(ListenableWorker.Result.success(), run())
        val dir = File(context.cacheDir, "editions/2026-12-03")
        assertTrue(File(dir, "edition.json").isFile)
        listOf("intro", "meteo", "actualites", "horoscope", "cloture").forEach {
            assertEquals("AUDIO", File(dir, "audio/$it.mp3").readText())
        }
        assertTrue(server.requests.all { it.authorization == "Bearer tok" })
    }

    @Test fun serverErrorLeadsToRetry() {
        latestStatus = 500
        assertEquals(ListenableWorker.Result.retry(), run())
        assertFalse(File(context.cacheDir, "editions/2026-12-03/edition.json").exists())
    }

    @Test fun wrongTokenIsNotRetried() {
        latestStatus = 401
        assertEquals(ListenableWorker.Result.failure(), run())
    }

    @Test fun schedule_isFiveAmAndThirtyMinutesBeforeAlarm() {
        val zone = ZoneId.of("Europe/Paris")
        val s = Settings(hour = 7, minute = 0, days = setOf(DayOfWeek.MONDAY))
        // Friday 4 Dec 2026, 10:00: next 5:00 is Saturday; alarm only on Monday -> Monday 6:30
        val times = EditionDownloadScheduler.nextTimes(ZonedDateTime.of(2026, 12, 4, 10, 0, 0, 0, zone), s)
        assertEquals(listOf(ZonedDateTime.of(2026, 12, 5, 5, 0, 0, 0, zone), ZonedDateTime.of(2026, 12, 7, 6, 30, 0, 0, zone)), times)
        // Alarm at 0:10 on Monday: download Sunday 23:40
        val night = EditionDownloadScheduler.nextTimes(ZonedDateTime.of(2026, 12, 4, 10, 0, 0, 0, zone), s.copy(hour = 0, minute = 10))
        assertTrue(night.contains(ZonedDateTime.of(2026, 12, 6, 23, 40, 0, 0, zone)))
    }

    @Test fun missingEditionOfTheDay_isDownloadedNow() { // A-56
        val wm = androidx.work.WorkManager.getInstance(context)
        val today = java.time.LocalDate.of(2026, 12, 3)
        val s = Settings(serverUrl = "https://exemple.run.app", apiToken = "t")
        // Today's edition already on the phone: nothing to do.
        EditionDownloadScheduler.downloadNowIfMissing(context, s, "2026-12-03", today)
        assertTrue(wm.getWorkInfosForUniqueWork(EditionDownloadScheduler.NOW_WORK).get().isEmpty())
        // No server: nothing to do.
        EditionDownloadScheduler.downloadNowIfMissing(context, Settings(serverUrl = ""), "2026-12-02", today)
        assertTrue(wm.getWorkInfosForUniqueWork(EditionDownloadScheduler.NOW_WORK).get().isEmpty())
        // Yesterday's edition (or none): one immediate download, queued once even if asked twice.
        EditionDownloadScheduler.downloadNowIfMissing(context, s, "2026-12-02", today)
        EditionDownloadScheduler.downloadNowIfMissing(context, s, null, today)
        assertEquals(1, wm.getWorkInfosForUniqueWork(EditionDownloadScheduler.NOW_WORK).get().size)
    }
}
