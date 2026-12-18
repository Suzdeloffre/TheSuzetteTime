package com.example.thesuzettetime.edition

import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.radio.RadioPlaylist
import com.example.thesuzettetime.radio.SubtitleTracks
import com.example.thesuzettetime.sampleEditionText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditionV3Test {
    /** The V3 shape: no `wake`, `horoscope` null. */
    private val v3 = """{"schema_version":3,"date":"2026-12-20","generated_at":"2026-12-20T04:00:00+01:00","articles":[],"horoscope":null,
        "radio":{"segments":[{"id":"intro","title":"Intro","audio":"audio/intro.mp3","duration_s":20.0},
        {"id":"cloture","title":"Clôture","audio":"audio/cloture.mp3","duration_s":10.0}]}}"""

    private fun sundayEdition(): Edition {
        val base = TestEdition.sample()
        val weekly = Segment("horoscope_semaine", "Horoscope de la semaine", "audio/horoscope_semaine.mp3", 90.0,
            listOf(Subtitle(0.0, 4.0, "Cette semaine, le ciel invite à la nuance.")))
        val segments = base.radio.segments.filter { it.id != "horoscope" }
        val closing = segments.indexOfFirst { it.id == "cloture" }
        return base.copy(radio = Radio(segments.take(closing) + weekly + segments.drop(closing)))
    }

    @Test fun A186_v3EditionWithoutWakeIsRead() {
        val e = EditionParser.parse(v3)
        assertEquals(3, e.schemaVersion)
        assertNull(e.horoscope)
        assertTrue(e.radio.segments.isNotEmpty())
        assertEquals(listOf("intro", "cloture"), e.radio.segments.map { it.id })
    }

    @Test fun A187_oldEditionWithWakeIsStillRead() {
        val wake = "\"schema_version\": 2, \"wake\": {\"segments\": [{\"id\": \"reveil_meteo\", \"title\": \"Météo\", \"audio\": \"audio/reveil_meteo.mp3\", \"duration_s\": 30.0}," +
            "{\"id\": \"reveil_agenda\", \"title\": \"Agenda\", \"audio\": \"\", \"duration_s\": 0.0}]},"
        val e = EditionParser.parse(sampleEditionText().replaceFirst("\"schema_version\": 1,", wake))
        assertEquals(2, e.schemaVersion)
        // The journal playlist ignores the wake sections.
        assertEquals(listOf("intro", "meteo", "actualites", "horoscope", "cloture"), RadioPlaylist.build(e).map { it.id })
        assertEquals(TestEdition.sample().radio.segments.map { it.id }, e.radio.segments.map { it.id })
    }

    @Test fun A193_sundayWeeklyHoroscopeSegmentIsPlayedBeforeTheClosing() {
        val edition = sundayEdition()
        val items = RadioPlaylist.build(edition)
        val ids = items.map { it.id }
        assertTrue("horoscope_semaine" in ids)
        assertEquals(ids.indexOf("cloture") - 1, ids.indexOf("horoscope_semaine"))
        assertTrue(items.first { it.id == "horoscope_semaine" }.audioUri!!.endsWith("horoscope_semaine.wav"))
        assertTrue(SubtitleTracks.build(edition, items).getValue("horoscope_semaine").textAt(1000)!!.contains("nuance"))
    }

    @Test fun A193_weeklyHoroscopeWithoutAudioIsReadByThePhoneVoice() {
        val e = sundayEdition()
        val broken = e.radio.segments.map { if (it.id == "horoscope_semaine") it.copy(audio = "") else it }
        val item = RadioPlaylist.build(e.copy(radio = Radio(broken))).first { it.id == "horoscope_semaine" }
        assertTrue(item.isLocalSpeech)
        assertEquals("Cette semaine, le ciel invite à la nuance.", item.localText)
    }
}
