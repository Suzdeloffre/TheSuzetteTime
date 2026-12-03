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
                else -> remote[id]?.let { seg ->
                    if (seg.audio.isNotBlank()) RadioItem(id, seg.title, DemoEdition.audioUri(seg.audio), null)
                    else {
                        // Contract: empty audio means the server's synthesis failed; read the subtitles with the phone's voice.
                        val text = seg.subtitles.joinToString(" ") { it.text }.trim()
                        if (text.isEmpty()) null else RadioItem(id, seg.title, null, text)
                    }
                }
            }
        }
    }

    /**
     * Where to insert a section that became ready after playback started. [queueIds] are the ids already in the
     * player's queue, [currentIndex] the section being played. The section goes after the last queued section that
     * precedes it in [ORDER]; if playback already went past that place, it goes right after the current section
     * (clearer than skipping it: it is heard next, before the sections that were still to come).
     */
    fun insertPosition(queueIds: List<String>, currentIndex: Int, newId: String): Int {
        if (queueIds.isEmpty()) return 0
        val rank = ORDER.indexOf(newId)
        val natural = queueIds.indexOfLast { ORDER.indexOf(it) in 0 until rank } + 1
        return maxOf(natural, currentIndex + 1).coerceAtMost(queueIds.size)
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

    private val dayFormat = DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.FRENCH)

    /** Top tasks with their deadline said aloud ("en retard", "aujourd'hui", "le 9 décembre"). */
    fun tasks(tasks: List<TodoTask>, today: java.time.LocalDate = java.time.LocalDate.now()): String {
        if (tasks.isEmpty()) return "Aucune tâche en cours dans votre liste."
        val count = listOf("", "Voici votre tâche la plus importante.", "Voici vos deux tâches les plus importantes.",
            "Voici vos trois tâches les plus importantes.")
        val sb = StringBuilder(count.getOrNull(tasks.size) ?: "Voici vos ${tasks.size} tâches les plus importantes.").append(' ')
        tasks.forEach { t ->
            sb.append(t.title)
            val d = t.deadline?.let { runCatching { java.time.LocalDate.parse(it.take(10)) }.getOrNull() }
            when {
                d == null -> {}
                d.isBefore(today) -> sb.append(", échéance dépassée")
                d == today -> sb.append(", à faire aujourd'hui")
                d == today.plusDays(1) -> sb.append(", échéance demain")
                else -> sb.append(", échéance le ").append(dayFormat.format(d))
            }
            sb.append(". ")
        }
        return sb.toString().trim()
    }
}
