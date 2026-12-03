package com.example.thesuzettetime.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmSchedulerTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

    @Test fun nextTrigger_skipsDisabledDays() { // A-01
        val fridayAt8 = ZonedDateTime.of(2026, 12, 4, 8, 0, 0, 0, paris)
        val next = AlarmScheduler.nextTrigger(fridayAt8, 7, 0, weekdays)!!
        assertEquals(DayOfWeek.MONDAY, next.dayOfWeek)
        assertEquals(ZonedDateTime.of(2026, 12, 7, 7, 0, 0, 0, paris), next)
        // Same day when the time is still ahead
        assertEquals(ZonedDateTime.of(2026, 12, 4, 9, 0, 0, 0, paris), AlarmScheduler.nextTrigger(fridayAt8, 9, 0, weekdays))
        assertNull(AlarmScheduler.nextTrigger(fridayAt8, 7, 0, emptySet()))
    }

    @Test fun nextTrigger_keepsLocalTimeAcrossDst() { // A-01
        // Europe/Paris switches to summer time on 2027-03-28 at 02:00.
        val eve = ZonedDateTime.of(2027, 3, 27, 20, 0, 0, 0, paris)
        val next = AlarmScheduler.nextTrigger(eve, 7, 0, DayOfWeek.values().toSet())!!
        assertEquals(7, next.hour)
        assertEquals(0, next.minute)
        assertEquals(28, next.dayOfMonth)
        assertEquals(7200, next.offset.totalSeconds)
        assertEquals(Duration.ofHours(10), Duration.between(eve, next))
    }
}
