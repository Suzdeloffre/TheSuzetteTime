package com.example.thesuzettetime.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** Stands in for the system calendar: rows in the order of the projection used by CalendarReader. */
class FakeCalendarProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor {
        val zone = ZoneId.of("Europe/Paris")
        fun at(h: Int) = LocalDate.of(2026, 12, 2).atStartOfDay(zone).plusHours(h.toLong()).toInstant().toEpochMilli()
        val c = MatrixCursor(arrayOf("title", "begin", "end", "allDay", "eventLocation"))
        c.addRow(arrayOf("Dentiste", at(14), at(15), 0, "Besançon"))
        c.addRow(arrayOf("Réunion", at(9), at(10), 0, null))
        c.addRow(arrayOf("Anniversaire de Léa", at(0), at(24), 1, null))
        return c
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CalendarReaderTest {
    @Test fun readsTodayEvents() { // A-45
        Robolectric.setupContentProvider(FakeCalendarProvider::class.java, "com.android.calendar")
        val events = CalendarReader(ApplicationProvider.getApplicationContext<Context>())
            .readToday(LocalDate.of(2026, 12, 2), ZoneId.of("Europe/Paris"))
        assertEquals(listOf("Anniversaire de Léa", "Réunion", "Dentiste"), events.map { it.title })
        assertEquals("Besançon", events[2].location)
    }
}
