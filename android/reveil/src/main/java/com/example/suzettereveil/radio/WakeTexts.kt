package com.example.suzettereveil.radio

import com.example.suzettereveil.data.AgendaEvent
import com.example.suzettereveil.data.DayForecast
import com.example.suzettereveil.data.TodoTask
import com.example.suzettereveil.data.WeatherText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * French texts of the wake-up broadcast, read by the voice: simple sentences with a light 1930s announcer tone.
 * Pure functions. No horoscope, no news, no mention of the journal (it is another application).
 */
object WakeTexts {
    /** Most pieces of advice read about the tasks. */
    const val MAX_ADVICE = 4

    /** Tasks due within this many days get "pour dans N jours". */
    private const val SOON_DAYS = 3L

    private val dateFormat = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH)

    /** Greeting with the date and the time of the moment ("Il est 7 heures 30"). */
    fun greeting(today: LocalDate, hour: Int, minute: Int): String {
        val date = dateFormat.format(today).let { if (today.dayOfMonth == 1) it.replace(" 1 ", " 1er ") else it }
        return "Bonjour. Nous sommes le $date. Il est ${spokenTime(hour, minute)}. Voici votre réveil."
    }

    /** "8 heures", "8 heures 30". */
    fun spokenTime(hour: Int, minute: Int): String =
        if (minute == 0) "$hour heures" else "$hour heures $minute"

    /** Weather section: the sentence built from the forecast, or an apology when it could not be read. */
    fun weather(place: String, forecast: DayForecast?): String =
        if (forecast == null) "La météo n'est pas disponible ce matin."
        else "Voici la météo" + (if (place.isBlank()) "" else " pour $place") + ". " + WeatherText.sentence(forecast)

    /**
     * Agenda in order, linked with "puis". An event that starts when the previous one ends (or before)
     * is announced "puis, directement après".
     */
    fun agenda(events: List<AgendaEvent>, zone: ZoneId): String {
        if (events.isEmpty()) return "Votre agenda est vide aujourd'hui."
        val sb = StringBuilder("Voici votre agenda. Vous avez aujourd'hui ")
        var previous: AgendaEvent? = null
        events.forEachIndexed { i, e ->
            val prev = previous
            if (i > 0) sb.append(if (e.allDay || prev?.allDay == true) ". Puis, " else ", puis, ")
            sb.append(
                when {
                    e.allDay -> "pour toute la journée, ${e.title}"
                    prev != null && !prev.allDay && e.begin <= prev.end -> "directement après, ${e.title}"
                    else -> {
                        val t = Instant.ofEpochMilli(e.begin).atZone(zone)
                        "à ${spokenTime(t.hour, t.minute)}, ${e.title}"
                    }
                }
            )
            e.location?.let { sb.append(", lieu : ").append(it) }
            previous = e
        }
        return sb.append('.').toString()
    }

    private val dayWords = mapOf(2L to "deux", 3L to "trois")

    private fun due(task: TodoTask): LocalDate? =
        task.deadline?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

    // Declaration order is the order of the advice.
    private enum class Kind { OVERDUE, TODAY, URGENT, SOON }

    private fun kind(t: TodoTask, today: LocalDate): Kind? {
        val days = due(t)?.let { ChronoUnit.DAYS.between(today, it) }
        return when {
            days != null && days < 0 -> Kind.OVERDUE
            days == 0L -> Kind.TODAY
            days != null && days <= SOON_DAYS -> Kind.SOON
            t.priority == "IMPORTANT_URGENT" -> Kind.URGENT
            else -> null
        }
    }

    /**
     * Advice about the tasks, from rules only: overdue first ("il serait sage de..."), then due today,
     * then top priority, then due within 1 to 3 days ("pour dans trois jours"). At most [MAX_ADVICE] pieces
     * of advice; tasks without any pressure are left out.
     */
    fun taskAdvice(tasks: List<TodoTask>, today: LocalDate): String {
        if (tasks.isEmpty()) return "Votre liste de tâches est vide."
        val advice = tasks.mapNotNull { t -> kind(t, today)?.let { it to t } }
            .sortedWith(compareBy({ it.first }, { due(it.second) ?: LocalDate.MAX }))
            .take(MAX_ADVICE)
        if (advice.isEmpty()) return "Aucune tâche pressante aujourd'hui."
        val sentences = advice.map { (k, t) ->
            val title = t.title.trim().trimEnd('.')
            when (k) {
                // The title comes after a colon: correct French whether it is a noun ("le dossier de bourse")
                // or a verb ("sortir les cartons"); "de le dossier" or "pensez à le dossier" would be wrong.
                Kind.OVERDUE -> "une tâche est en retard, il serait sage de la reprendre dès aujourd'hui : $title"
                Kind.TODAY -> "à faire aujourd'hui : $title"
                Kind.URGENT -> "une tâche importante et urgente vous attend : $title"
                Kind.SOON -> {
                    val days = ChronoUnit.DAYS.between(today, due(t)!!)
                    (if (days == 1L) "pour demain" else "pour dans ${dayWords[days]} jours") + " : $title"
                }
            }
        }
        // Connecting words: the sentences follow each other like an announcer's list.
        return sentences.mapIndexed { i, s ->
            when {
                i == 0 -> "Du côté de vos tâches, $s."
                i == sentences.size - 1 -> "Enfin, $s."
                else -> "Ensuite, $s."
            }
        }.joinToString(" ")
    }

    /** Last section: a good day, nothing else. */
    fun closing(): String = "Voilà qui termine votre réveil. Bonne journée."
}
