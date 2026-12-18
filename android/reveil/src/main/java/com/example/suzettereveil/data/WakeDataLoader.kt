package com.example.suzettereveil.data

import com.example.suzettereveil.radio.WakeContent
import com.example.suzettereveil.settings.Settings
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate

/**
 * Collects what the broadcast says: weather (Open-Meteo), and agenda and tasks from LifeQuest when it is set up
 * (cache if the network fails), else from the phone (calendar and ToDoToday). Every source is bounded by a short
 * timeout and never throws: the alarm must not wait for the network.
 */
class WakeDataLoader(
    private val lifeQuest: LifeQuestClient,
    private val weather: WeatherClient,
    private val phoneEvents: () -> List<AgendaEvent>,
    private val phoneTasks: (limit: Int) -> List<TodoTask>,
) {
    suspend fun load(settings: Settings, date: LocalDate = LocalDate.now(), timeoutMs: Int = 5_000): WakeContent = coroutineScope {
        val forecast = async { runCatching { weather.forecast(settings, date, timeoutMs) }.getOrNull() }
        val lq = async { runCatching { lifeQuest.load(settings, date, timeoutMs) }.getOrNull() }
        val data = lq.await()
        // A part LifeQuest could not give (no answer, no cache) falls back to the phone, part by part.
        val events = data?.events ?: runCatching { phoneEvents() }.getOrDefault(emptyList())
        val tasks = data?.tasks ?: runCatching { phoneTasks(TASK_LIMIT) }.getOrDefault(emptyList())
        WakeContent(forecast.await(), events, tasks)
    }

    companion object {
        /** Advice looks beyond the top 3: deadlines in the next days count too. */
        const val TASK_LIMIT = 10
    }
}
