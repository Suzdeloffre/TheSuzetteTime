package com.example.thesuzettetime.radio

import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.data.AgendaEvent
import com.example.thesuzettetime.data.TodoTask
import com.example.thesuzettetime.edition.Edition
import com.example.thesuzettetime.edition.Radio
import com.example.thesuzettetime.edition.Segment
import com.example.thesuzettetime.settings.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class WakePlaylistTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val today = LocalDate.of(2026, 12, 9)

    private fun seg(id: String) = Segment(id, id, "audio/$id.mp3")
    private fun at(h: Int, m: Int) = ZonedDateTime.of(2026, 12, 9, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private fun task(title: String, priority: String = "OTHER", deadline: String? = null) = TodoTask(1, title, priority, deadline)

    private val events = listOf(
        AgendaEvent("Automatisation", at(8, 30), at(10, 0), false, null),
        AgendaEvent("Anglais", at(10, 0), at(12, 0), false, null),
        AgendaEvent("Rendez-vous chez le dentiste", at(12, 15), at(13, 0), false, "place Flore"),
    )

    private val v2 = TestEdition.sample().copy(
        schemaVersion = 2,
        radio = Radio(listOf("intro", "dossier_1", "dossier_2", "dossier_3", "en_bref", "cloture").map(::seg)),
        wake = Radio(listOf(seg("reveil_meteo"), seg("reveil_horoscope"))),
    )

    private fun wake(e: Edition = v2, tasks: List<TodoTask> = emptyList()) =
        RadioPlaylist.forMode(RadioMode.WAKE, e, events, tasks, Settings(), today, zone)

    @Test fun A125_wakePlaylistHasNoNews() {
        val ids = wake().map { it.id }
        assertEquals(
            listOf("reveil_salut", "reveil_meteo", "reveil_agenda", "reveil_taches", "reveil_horoscope", "reveil_cloture"), ids,
        )
        assertFalse(ids.any { it == "actualites" || it.startsWith("dossier") || it == "en_bref" })
        val items = wake().associateBy { it.id }
        assertTrue(items.getValue("reveil_salut").isLocalSpeech)
        assertFalse(items.getValue("reveil_meteo").isLocalSpeech)
        assertTrue(items.getValue("reveil_cloture").localText!!.contains("10 heures"))
    }

    @Test fun A125_wakeTextExample() {
        val tasks = listOf(
            task("le dossier de bourse", "IMPORTANT_URGENT", "2026-12-09"),
            task("les TP d'algorithmique", "OTHER", "2026-12-12"),
            task("sortir les cartons", "OTHER", "2026-12-08"),
        )
        val text = wake(tasks = tasks).filter { it.isLocalSpeech }.joinToString("\n") { it.localText!! }
        println(text)
        assertTrue(text.contains("Nous sommes le mercredi 9 décembre 2026"))
    }

    @Test fun A126_journalPlaylistHasNoAgendaNorTasks() {
        val items = RadioPlaylist.forMode(RadioMode.JOURNAL, v2, events, listOf(task("x")), Settings(), today, zone)
        assertEquals(listOf("intro", "dossier_1", "dossier_2", "dossier_3", "en_bref", "cloture"), items.map { it.id })
        assertTrue(items.none { it.isLocalSpeech })
    }

    @Test fun A127_v1EditionKeepsTheOldBroadcastInBothModes() {
        val v1 = TestEdition.sample()
        val expected = RadioPlaylist.build(v1, events, emptyList(), zone).map { it.id }
        assertEquals(listOf("intro", "meteo", "actualites", "agenda", "taches", "horoscope", "cloture"), expected)
        for (mode in RadioMode.entries) {
            assertEquals(expected, RadioPlaylist.forMode(mode, v1, events, emptyList(), Settings(), today, zone).map { it.id })
        }
    }

    @Test fun A128_adviceOverdue() {
        val t = WakeTexts.taskAdvice(listOf(task("le dossier de bourse", deadline = "2026-12-05")), today)
        assertTrue(t, t.contains("il serait sage de la reprendre dès aujourd'hui : le dossier de bourse") && !t.contains(" de le ") && !t.contains(" à le "))
        assertTrue(t.contains("en retard"))
    }

    @Test fun A128_adviceToday() {
        val t = WakeTexts.taskAdvice(listOf(task("rendre le formulaire", deadline = "2026-12-09T18:00")), today)
        assertTrue(t, t.contains("à faire aujourd'hui : rendre le formulaire"))
    }

    @Test fun A128_adviceInThreeDaysAndTomorrow() {
        val t = WakeTexts.taskAdvice(
            listOf(task("les TP d'algorithmique", deadline = "2026-12-12"), task("le colis", deadline = "2026-12-10")), today,
        )
        assertTrue(t, t.contains("pour dans trois jours : les TP d'algorithmique"))
        assertTrue(t, t.contains("pour demain : le colis"))
        assertTrue("nearest deadline first", t.indexOf("le colis") < t.indexOf("algorithmique"))
    }

    @Test fun A128_adviceUrgentPriorityAndLimit() {
        val t = WakeTexts.taskAdvice(listOf(task("payer la facture", "IMPORTANT_URGENT")), today)
        assertTrue(t, t.contains("importante et urgente vous attend : payer la facture"))
        val many = (1..7).map { task("tâche $it", deadline = "2026-12-09") }
        val advice = WakeTexts.taskAdvice(many, today)
        assertEquals(WakeTexts.MAX_ADVICE, Regex("à faire aujourd'hui").findAll(advice).count())
    }

    @Test fun A128_adviceEmptyAndNoPressure() {
        assertEquals("Votre liste de tâches est vide.", WakeTexts.taskAdvice(emptyList(), today))
        // far deadline, ordinary priority: nothing to say
        assertEquals("Aucune tâche pressante aujourd'hui.", WakeTexts.taskAdvice(listOf(task("lointaine", deadline = "2027-02-01")), today))
    }

    @Test fun A125_agendaLinksEventsInOrder() {
        val t = WakeTexts.agenda(events, zone)
        assertTrue(t, t.contains("à 8 heures 30, Automatisation, puis, directement après, Anglais, puis, à 12 heures 15, Rendez-vous chez le dentiste, lieu : place Flore"))
        assertEquals("Votre agenda est vide aujourd'hui.", WakeTexts.agenda(emptyList(), zone))
    }

    @Test fun A125_insertPositionPlacesLocalWakeSections() {
        val q = listOf("reveil_salut", "reveil_meteo", "reveil_horoscope", "reveil_cloture")
        assertEquals(2, RadioPlaylist.insertPosition(q, 0, "reveil_agenda"))
        // tasks go after an agenda already inserted
        assertEquals(3, RadioPlaylist.insertPosition(listOf("reveil_salut", "reveil_meteo", "reveil_agenda", "reveil_horoscope"), 0, "reveil_taches"))
    }
}
