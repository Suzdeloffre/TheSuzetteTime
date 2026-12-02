package com.example.thesuzettetime.edition

import com.example.thesuzettetime.TestEdition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditionParserTest {
    @Test fun parsesSampleEdition() { // A-18, A-34 (same file as the server's contract test)
        val e = TestEdition.sample()
        assertEquals(1, e.schemaVersion)
        assertEquals("2026-12-03", e.date)
        assertFalse(e.fallback)
        assertEquals(3, e.articles.size)
        val a = e.articles[0]
        assertEquals("a1", a.id)
        assertEquals("Un train de nuit relie Paris à Berlin", a.title)
        assertEquals("Le Figaro Voyages", a.source)
        assertEquals("voyage", a.theme)
        assertEquals(listOf("Air Journal"), a.alsoCoveredBy)
        assertEquals("en", e.articles[2].lang)
        assertEquals("Besançon", e.weather!!.place)
        assertEquals(8.5, e.weather!!.tMax, 0.0)
        assertEquals("Divertissement, rédigé par l'IA", e.horoscope!!.disclaimer)
        assertEquals(listOf("intro", "meteo", "actualites", "horoscope", "cloture"), e.radio.segments.map { it.id })
        assertEquals(1, e.radio.segments[0].subtitles.size)
        assertNotNull(e.report)
        assertTrue(e.alerts.isEmpty())
    }
}
