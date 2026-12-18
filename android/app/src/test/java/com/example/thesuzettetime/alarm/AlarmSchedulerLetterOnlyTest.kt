package com.example.thesuzettetime.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.settings.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AlarmSchedulerLetterOnlyTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val am = app.getSystemService(AlarmManager::class.java)
    private val now = ZonedDateTime.of(2026, 12, 18, 6, 0, 0, 0, ZoneId.of("Europe/Paris"))

    @Test fun A189_onlyTheLetterAlarmIsScheduled() {
        val next = AlarmScheduler.schedule(app, Settings(), now)
        assertEquals(ZonedDateTime.of(2026, 12, 18, 10, 0, 0, 0, now.zone), next)
        assertEquals(1, shadowOf(am).scheduledAlarms.size)
        val alarm = shadowOf(am).scheduledAlarms.single()
        assertEquals(LetterAlarmReceiver::class.java.name, shadowOf(alarm.operation).savedIntent.component!!.className)
        assertNull(am.nextAlarmClock) // no setAlarmClock: nothing rings as a wake-up
        // Letter off: nothing at all.
        assertNull(AlarmScheduler.schedule(app, Settings(letterEnabled = false), now))
        assertEquals(0, shadowOf(am).scheduledAlarms.size)
    }

    @Test fun A189_aWakeAlarmLeftByAnOlderVersionIsCancelled() {
        val legacy = PendingIntent.getBroadcast(
            app, 100,
            Intent().setComponent(ComponentName(app, "com.example.thesuzettetime.alarm.AlarmReceiver")).setAction("com.example.thesuzettetime.ACTION_ALARM"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.setAlarmClock(AlarmManager.AlarmClockInfo(now.plusHours(1).toInstant().toEpochMilli(), legacy), legacy)
        assertTrue(shadowOf(am).scheduledAlarms.size == 1)
        AlarmScheduler.schedule(app, Settings(), now)
        val targets = shadowOf(am).scheduledAlarms.map { shadowOf(it.operation).savedIntent.component!!.className }
        assertEquals(listOf(LetterAlarmReceiver::class.java.name), targets)
    }
}
