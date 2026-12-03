package com.example.thesuzettetime.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.ZoneId

data class AgendaEvent(val title: String, val begin: Long, val end: Long, val allDay: Boolean, val location: String?)

/** Reads today's events from the phone's calendar (CalendarContract). Read-only, local. */
class CalendarReader(private val context: Context) {

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Today's events: all-day events first, then by start time. */
    fun readToday(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<AgendaEvent> {
        val from = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
        )
        val selection = "${CalendarContract.Instances.VISIBLE} = 1 AND " +
            "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED}"
        val cursor = try {
            context.contentResolver.query(uri, projection, selection, null, "${CalendarContract.Instances.BEGIN} ASC")
        } catch (e: SecurityException) {
            null
        } ?: return emptyList()
        cursor.use { c ->
            val out = ArrayList<AgendaEvent>()
            while (c.moveToNext()) {
                val begin = c.getLong(1)
                val end = c.getLong(2)
                val allDay = c.getInt(3) == 1
                // The window query also returns events that only touch today's bounds: keep real overlaps.
                if (!allDay && end <= from && begin < from) continue
                out += AgendaEvent(c.getString(0).orEmpty(), begin, end, allDay, c.getString(4)?.takeIf { it.isNotBlank() })
            }
            return out.sortedWith(compareByDescending<AgendaEvent> { it.allDay }.thenBy { it.begin })
        }
    }
}
