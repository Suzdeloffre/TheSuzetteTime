package com.example.suzettereveil.alarm

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.suzettereveil.settings.Settings
import com.example.suzettereveil.work.LifeQuestPrefetchWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PrefetchTest {
    private val paris = ZoneId.of("Europe/Paris")

    @Test fun A215_theEveningBeforeTheAlarmIsWhenLifeQuestIsRead() {
        val trigger = ZonedDateTime.of(2026, 12, 10, 7, 0, 0, 0, paris)
        // at 8 pm the day before: wait for 9 pm
        assertEquals(Duration.ofHours(1), AlarmScheduler.prefetchDelay(ZonedDateTime.of(2026, 12, 9, 20, 0, 0, 0, paris), trigger))
        // in the morning of the day before: wait until the evening
        assertEquals(Duration.ofHours(13), AlarmScheduler.prefetchDelay(ZonedDateTime.of(2026, 12, 9, 8, 0, 0, 0, paris), trigger))
        // after 9 pm: right away
        assertEquals(Duration.ZERO, AlarmScheduler.prefetchDelay(ZonedDateTime.of(2026, 12, 9, 23, 30, 0, 0, paris), trigger))
    }

    @Test fun A215_schedulingTheAlarmQueuesTheFetchOnlyWhenLifeQuestIsSetUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().build())
        val wm = WorkManager.getInstance(app)
        val now = ZonedDateTime.of(2026, 12, 9, 12, 0, 0, 0, paris)

        AlarmScheduler.schedule(app, Settings(enabled = true), now) // no LifeQuest: nothing to fetch
        assertTrue(wm.getWorkInfosForUniqueWork(LifeQuestPrefetchWorker.WORK_NAME).get().isEmpty())

        AlarmScheduler.schedule(app, Settings(enabled = true, lifequestUrl = "http://lq", deviceToken = "lqd_x"), now)
        val infos = wm.getWorkInfosForUniqueWork(LifeQuestPrefetchWorker.WORK_NAME).get()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.ENQUEUED, infos[0].state)

        AlarmScheduler.schedule(app, Settings(enabled = false), now) // alarm off: the fetch is cancelled
        assertEquals(WorkInfo.State.CANCELLED, wm.getWorkInfosForUniqueWork(LifeQuestPrefetchWorker.WORK_NAME).get()[0].state)
    }
}
