package com.example.suzettereveil.alarm

import android.app.AlarmManager
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.suzettereveil.settings.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AlarmSchedulerTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

    @Test fun A196_nextTriggerSkipsDisabledDays() {
        val fridayAt8 = ZonedDateTime.of(2026, 12, 4, 8, 0, 0, 0, paris)
        val next = AlarmScheduler.nextTrigger(fridayAt8, 7, 0, weekdays)!!
        assertEquals(DayOfWeek.MONDAY, next.dayOfWeek)
        assertEquals(ZonedDateTime.of(2026, 12, 7, 7, 0, 0, 0, paris), next)
        // Same day when the time is still ahead
        assertEquals(ZonedDateTime.of(2026, 12, 4, 9, 0, 0, 0, paris), AlarmScheduler.nextTrigger(fridayAt8, 9, 0, weekdays))
        assertNull(AlarmScheduler.nextTrigger(fridayAt8, 7, 0, emptySet()))
    }

    @Test fun A196_nextTriggerKeepsLocalTimeAcrossDst() {
        // Europe/Paris switches to summer time on 2027-03-28 at 02:00.
        val eve = ZonedDateTime.of(2027, 3, 27, 20, 0, 0, 0, paris)
        val next = AlarmScheduler.nextTrigger(eve, 7, 0, DayOfWeek.values().toSet())!!
        assertEquals(7, next.hour)
        assertEquals(28, next.dayOfMonth)
        assertEquals(7200, next.offset.totalSeconds)
        assertEquals(Duration.ofHours(10), Duration.between(eve, next))
    }

    @Test fun A196_enabledAlarmIsRegisteredAsAnAlarmClockAtTheChosenTime() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val now = ZonedDateTime.of(2026, 12, 4, 20, 0, 0, 0, paris)
        val next = AlarmScheduler.schedule(app, Settings(enabled = true, hour = 6, minute = 45), now)!!
        assertEquals(ZonedDateTime.of(2026, 12, 5, 6, 45, 0, 0, paris), next)
        // The preparation alarm is earlier: look for the alarm clock itself.
        val scheduled = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
            .singleOrNull { it.alarmClockInfo != null }
        assertNotNull(scheduled)
        assertEquals(next.toInstant().toEpochMilli(), scheduled!!.triggerAtTime)
    }

    @Test fun A197_disabledAlarmRegistersNothingAndCancelsTheOld() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val am = shadowOf(app.getSystemService(AlarmManager::class.java))
        AlarmScheduler.schedule(app, Settings(enabled = true))
        assertNotNull(am.nextScheduledAlarm)
        assertNull(AlarmScheduler.schedule(app, Settings(enabled = false)))
        assertNull(am.nextScheduledAlarm)
    }

    @Test fun A198_snoozeRingsAgainInNineMinutes() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val now = 1_800_000_000_000L
        assertTrue(AlarmScheduler.snooze(app, nowMillis = now))
        val scheduled = shadowOf(app.getSystemService(AlarmManager::class.java)).nextScheduledAlarm!!
        assertEquals(now + Duration.ofMinutes(9).toMillis(), scheduled.triggerAtTime)
        assertEquals(9L, AlarmScheduler.SNOOZE_MINUTES)
    }
}
