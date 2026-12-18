package com.example.suzettereveil.radio

import com.example.suzettereveil.data.AgendaEvent
import com.example.suzettereveil.data.DayForecast
import com.example.suzettereveil.data.TodoTask
import com.example.suzettereveil.settings.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class WakePlaylistTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val today = LocalDate.of(2026, 12, 9)

    private fun at(h: Int, m: Int) = ZonedDateTime.of(2026, 12, 9, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private fun task(title: String, priority: String = "OTHER", deadline: String? = null) = TodoTask(1, title, priority, deadline)

    private val events = listOf(
        AgendaEvent("Automatisation", at(8, 30), at(10, 0), false, null),
        AgendaEvent("Anglais", at(10, 0), at(12, 0), false, null),
        AgendaEvent("Rendez-vous chez le dentiste", at(12, 15), at(13, 0), false, "place Flore"),
    )
    private val forecast = DayForecast(2, 8, 80, listOf("l'après-midi" to 80))

    private fun all(tasks: List<TodoTask> = emptyList()) =
        WakePlaylist.all(WakeContent(forecast, events, tasks), Settings(), today, LocalTime.of(7, 30), zone)

    @Test fun A211_orderIsGreetingWeatherAgendaTasksClosing() {
        assertEquals(listOf("reveil_salut", "reveil_meteo", "reveil_agenda", "reveil_taches", "reveil_cloture"), all().map { it.id })
        assertEquals(WakePlaylist.WAKE_ORDER, all().map { it.id })
        val items = all().associateBy { it.id }
        val salut = items.getValue("reveil_salut").localText
        assertTrue(salut, salut.contains("Nous sommes le mercredi 9 décembre 2026") && salut.contains("Il est 7 heures 30"))
        assertTrue(items.getValue("reveil_meteo").localText.contains("Il fera entre 2 et 8 degrés, averses l'après-midi."))
        assertTrue(items.getValue("reveil_agenda").localText.contains("Automatisation"))
    }

    @Test fun A211_greetingNeedsNoDataSoItCanBeReadAtOnce() {
        assertEquals(WakePlaylist.all(WakeContent(null, emptyList(), emptyList()), Settings(), today, LocalTime.of(7, 30), zone).first(),
            WakePlaylist.greeting(today, LocalTime.of(7, 30)))
    }

    @Test fun A209_noHoroscopeNoNewsNoMentionOfTheJournal() {
        val ids = all().map { it.id }
        assertFalse(ids.any { "horoscope" in it || "actualites" in it || it.startsWith("dossier") || it == "en_bref" })
        val text = all(listOf(task("x", "IMPORTANT_URGENT"))).joinToString("\n") { it.localText }.lowercase()
        assertFalse(text, text.contains("horoscope") || text.contains("journal") || text.contains("lettre") || text.contains("actualit"))
        assertEquals("Voilà qui termine votre réveil. Bonne journée.", WakeTexts.closing())
    }

    @Test fun A210_adviceOverdue() {
        val t = WakeTexts.taskAdvice(listOf(task("le dossier de bourse", deadline = "2026-12-05")), today)
        assertTrue(t, t.contains("il serait sage de la reprendre dès aujourd'hui : le dossier de bourse") && !t.contains(" de le ") && !t.contains(" à le "))
        assertTrue(t.contains("en retard"))
    }

    @Test fun A210_adviceTodayTomorrowAndInThreeDays() {
        assertTrue(WakeTexts.taskAdvice(listOf(task("rendre le formulaire", deadline = "2026-12-09T18:00")), today)
            .contains("à faire aujourd'hui : rendre le formulaire"))
        val t = WakeTexts.taskAdvice(
            listOf(task("les TP d'algorithmique", deadline = "2026-12-12"), task("le colis", deadline = "2026-12-10")), today,
        )
        assertTrue(t, t.contains("pour dans trois jours : les TP d'algorithmique"))
        assertTrue(t, t.contains("pour demain : le colis"))
        assertTrue("nearest deadline first", t.indexOf("le colis") < t.indexOf("algorithmique"))
    }

    @Test fun A210_adviceUrgentPriorityLimitEmptyAndNoPressure() {
        assertTrue(WakeTexts.taskAdvice(listOf(task("payer la facture", "IMPORTANT_URGENT")), today).contains("importante et urgente vous attend : payer la facture"))
        val many = (1..7).map { task("tâche $it", deadline = "2026-12-09") }
        assertEquals(WakeTexts.MAX_ADVICE, Regex("à faire aujourd'hui").findAll(WakeTexts.taskAdvice(many, today)).count())
        assertEquals("Votre liste de tâches est vide.", WakeTexts.taskAdvice(emptyList(), today))
        assertEquals("Aucune tâche pressante aujourd'hui.", WakeTexts.taskAdvice(listOf(task("lointaine", deadline = "2027-02-01")), today))
    }

    @Test fun A211_agendaLinksEventsInOrder() {
        val t = WakeTexts.agenda(events, zone)
        assertTrue(t, t.contains("à 8 heures 30, Automatisation, puis, directement après, Anglais, puis, à 12 heures 15, Rendez-vous chez le dentiste, lieu : place Flore"))
        assertEquals("Votre agenda est vide aujourd'hui.", WakeTexts.agenda(emptyList(), zone))
    }
}
