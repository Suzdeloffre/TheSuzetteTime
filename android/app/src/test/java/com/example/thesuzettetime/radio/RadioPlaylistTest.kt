package com.example.thesuzettetime.radio

import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.data.AgendaEvent
import com.example.thesuzettetime.data.TodoTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class RadioPlaylistTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val event = AgendaEvent("Dentiste", 1_780_000_000_000L, 1_780_003_600_000L, false, "Besançon")
    private val task = TodoTask(1, "Appeler la mairie", "URGENT", null)

    @Test fun segmentsInBroadcastOrder() { // A-10
        val items = RadioPlaylist.build(TestEdition.sample(), listOf(event), listOf(task), zone)
        assertEquals(listOf("intro", "meteo", "actualites", "agenda", "taches", "horoscope", "cloture"), items.map { it.id })
    }

    @Test fun agendaAndTasksUseLocalSpeech() { // A-11
        val items = RadioPlaylist.build(TestEdition.sample(), listOf(event), listOf(task), zone).associateBy { it.id }
        for (id in listOf("agenda", "taches")) {
            assertTrue(items.getValue(id).isLocalSpeech)
            assertNull(items.getValue(id).audioUri) // nothing to fetch from the server
        }
        assertTrue(items.getValue("agenda").localText!!.contains("Dentiste"))
        assertTrue(items.getValue("taches").localText!!.contains("Appeler la mairie"))
        // Server sections are recorded audio, never local speech
        assertTrue(!items.getValue("meteo").isLocalSpeech)
        assertEquals("asset:///demo/audio/meteo.wav", items.getValue("meteo").audioUri)
    }

    @Test fun emptyAgendaAndTasksAreStillRead() { // A-11
        val items = RadioPlaylist.build(TestEdition.sample(), emptyList(), emptyList(), zone).associateBy { it.id }
        assertTrue(items.getValue("agenda").localText!!.isNotBlank())
        assertTrue(items.getValue("taches").localText!!.isNotBlank())
    }
}
