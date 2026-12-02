package com.example.thesuzettetime.radio

import com.example.thesuzettetime.data.AgendaEvent
import com.example.thesuzettetime.data.TodoTask
import com.example.thesuzettetime.edition.DemoEdition
import com.example.thesuzettetime.edition.Edition
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One section of the broadcast. Either a recorded audio file, or text read by the phone's own voice. */
data class RadioItem(val id: String, val title: String, val audioUri: String?, val localText: String?) {
    val isLocalSpeech: Boolean get() = localText != null
}

/** Pure logic: order of the broadcast (F6): intro, weather, news, agenda, tasks, horoscope, closing. */
object RadioPlaylist {

    val ORDER = listOf("intro", "meteo", "actualites", "agenda", "taches", "horoscope", "cloture")

    fun build(
        edition: Edition,
        events: List<AgendaEvent>,
        tasks: List<TodoTask>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<RadioItem> {
        val remote = edition.radio.segments.associateBy { it.id }
        return ORDER.mapNotNull { id ->
            when (id) {
                "agenda" -> RadioItem(id, "L'agenda", null, LocalSpeechText.agenda(events, zone))
                "taches" -> RadioItem(id, "Les tâches", null, LocalSpeechText.tasks(tasks))
                else -> remote[id]?.let { RadioItem(id, it.title, DemoEdition.audioUri(it.audio), null) }
            }
        }
    }
}

/** French texts for the sections read locally. Agenda and tasks never leave the phone. */
object LocalSpeechText {
    private val timeFormat = DateTimeFormatter.ofPattern("H 'heures' mm")

    fun agenda(events: List<AgendaEvent>, zone: ZoneId): String {
        if (events.isEmpty()) return "Votre agenda est vide aujourd'hui."
        val sb = StringBuilder("Voici votre agenda du jour. ")
        events.forEach { e ->
            if (e.allDay) sb.append("Toute la journée : ${e.title}. ")
            else sb.append("À ${timeFormat.format(Instant.ofEpochMilli(e.begin).atZone(zone))} : ${e.title}")
                .append(if (e.location != null) ", à ${e.location}. " else ". ")
        }
        return sb.toString().trim()
    }

    fun tasks(tasks: List<TodoTask>): String {
        if (tasks.isEmpty()) return "Aucune tâche n'est prévue pour aujourd'hui."
        val sb = StringBuilder(if (tasks.size == 1) "Vous avez une tâche aujourd'hui. " else "Vous avez ${tasks.size} tâches aujourd'hui. ")
        tasks.forEach { sb.append(it.title).append(". ") }
        return sb.toString().trim()
    }
}
