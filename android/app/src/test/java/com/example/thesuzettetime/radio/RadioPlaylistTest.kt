package com.example.thesuzettetime.radio

import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.edition.Segment
import com.example.thesuzettetime.edition.Subtitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioPlaylistTest {
    @Test fun segmentsInBroadcastOrder() { // A-10
        val items = RadioPlaylist.build(TestEdition.sample())
        assertEquals(listOf("intro", "meteo", "actualites", "horoscope", "cloture"), items.map { it.id })
    }

    @Test fun segmentWithoutAudioIsReadByThePhoneVoice() { // A-11
        val base = TestEdition.sample()
        val broken = Segment("actualites", "Actualités", "", 0.0, listOf(Subtitle(0.0, 1.0, "Les nouvelles du jour.")))
        val edition = base.copy(radio = base.radio.copy(segments = base.radio.segments.map { if (it.id == "actualites") broken else it }))
        val items = RadioPlaylist.build(edition).associateBy { it.id }
        assertTrue(items.getValue("actualites").isLocalSpeech)
        assertNull(items.getValue("actualites").audioUri)
        assertEquals("Les nouvelles du jour.", items.getValue("actualites").localText)
        // Server sections are recorded audio, never local speech
        assertTrue(!items.getValue("meteo").isLocalSpeech)
        assertEquals("asset:///demo/audio/meteo.wav", items.getValue("meteo").audioUri)
    }

    @Test fun A73_insertPositionIsPureAndKeepsBroadcastOrder() {
        val q = listOf("intro", "actualites", "horoscope", "cloture")
        assertEquals(1, RadioPlaylist.insertPosition(q, 0, "meteo"))
        // playback already went past the place: right after the current section
        assertEquals(3, RadioPlaylist.insertPosition(q, 2, "meteo"))
        assertEquals(4, RadioPlaylist.insertPosition(q, 3, "meteo"))
        assertEquals(0, RadioPlaylist.insertPosition(emptyList(), 0, "meteo"))
        // V3 ids: the Sunday horoscope goes before the closing
        assertEquals(2, RadioPlaylist.insertPosition(listOf("intro", "dossier_1", "cloture"), 0, "horoscope_semaine"))
    }
}
