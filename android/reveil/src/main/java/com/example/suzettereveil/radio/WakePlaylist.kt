package com.example.suzettereveil.radio

import com.example.suzettereveil.data.AgendaEvent
import com.example.suzettereveil.data.DayForecast
import com.example.suzettereveil.data.TodoTask
import com.example.suzettereveil.settings.Settings
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** One section of the broadcast: a text read by the voice. */
data class RadioItem(val id: String, val title: String, val localText: String)

/** What the wake-up broadcast is made of, once collected. A null forecast means "weather unavailable". */
data class WakeContent(val forecast: DayForecast?, val events: List<AgendaEvent>, val tasks: List<TodoTask>)

/** Pure logic: the order of the wake-up broadcast. Greeting, weather, agenda, tasks with advice, closing. */
object WakePlaylist {

    val WAKE_ORDER = listOf("reveil_salut", "reveil_meteo", "reveil_agenda", "reveil_taches", "reveil_cloture")

    /** The greeting needs no data: it can be read at once, while the rest is still being collected. */
    fun greeting(today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now()): RadioItem =
        RadioItem("reveil_salut", "Le réveil", WakeTexts.greeting(today, now.hour, now.minute))

    /** The sections after the greeting, in order. */
    fun rest(
        content: WakeContent,
        settings: Settings,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<RadioItem> = listOf(
        RadioItem("reveil_meteo", "La météo", WakeTexts.weather(settings.weatherPlace, content.forecast)),
        RadioItem("reveil_agenda", "L'agenda", WakeTexts.agenda(content.events, zone)),
        RadioItem("reveil_taches", "Les tâches", WakeTexts.taskAdvice(content.tasks, today)),
        RadioItem("reveil_cloture", "Clôture", WakeTexts.closing()),
    )

    fun all(
        content: WakeContent, settings: Settings,
        today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now(), zone: ZoneId = ZoneId.systemDefault(),
    ): List<RadioItem> = listOf(greeting(today, now)) + rest(content, settings, today, zone)
}
