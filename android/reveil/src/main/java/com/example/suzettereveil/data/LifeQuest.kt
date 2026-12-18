package com.example.suzettereveil.data

import com.example.suzettereveil.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate

// Wire formats of the LifeQuest BFF (packages/contracts/src/planning), only the fields we read.
@Serializable private data class DayDto(val date: String = "", val agenda: AgendaDayDto? = null, val unavailable: List<String> = emptyList())
@Serializable private data class AgendaDayDto(val events: List<EventDto> = emptyList())
@Serializable private data class EventDto(
    val title: String = "", val location: String = "", val startsAt: String, val endsAt: String, val allDay: Boolean = false,
)
@Serializable private data class TaskListDto(val items: List<TaskDto> = emptyList())
@Serializable private data class TaskDto(
    val id: String = "", val title: String = "", val priority: String = "OTHER",
    val dueDate: String? = null, val drivingDueDate: String? = null, val isCompleted: Boolean = false,
)

/** What LifeQuest gave. A null part is unknown (no answer and no cache): the caller falls back to the phone. */
data class LifeQuestData(val events: List<AgendaEvent>?, val tasks: List<TodoTask>?, val eventsFromCache: Boolean = false, val tasksFromCache: Boolean = false)

/** Last answers kept on the phone, as received (raw JSON). The day is kept per date, the tasks once. */
class LifeQuestCache(private val dir: File) {
    private fun dayFile(date: LocalDate) = File(dir, "day-$date.json")
    private val tasksFile get() = File(dir, "tasks.json")

    fun saveDay(date: LocalDate, json: String) {
        dir.mkdirs()
        // Only the latest days are useful: drop older ones.
        dir.listFiles { f -> f.name.startsWith("day-") && f.name != dayFile(date).name }?.forEach { it.delete() }
        dayFile(date).writeText(json)
    }
    fun loadDay(date: LocalDate): String? = dayFile(date).takeIf { it.exists() }?.readText()
    fun saveTasks(json: String) { dir.mkdirs(); tasksFile.writeText(json) }
    fun loadTasks(): String? = tasksFile.takeIf { it.exists() }?.readText()
}

/**
 * Reads the day and the tasks from LifeQuest (read only): `GET {url}/api/v1/day/{date}` and
 * `GET {url}/api/v1/tasks/today`, both with `Authorization: Bearer lqd_...` (device token of the BFF).
 * Each success refreshes the cache; a failure uses the last cached answer.
 */
class LifeQuestClient(
    private val fetcher: HttpFetcher = UrlFetcher,
    private val cache: LifeQuestCache,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Null when LifeQuest is not set up (no address or no token): nothing to ask, the phone is used. */
    suspend fun load(settings: Settings, date: LocalDate, timeoutMs: Int = 5_000): LifeQuestData? {
        if (!settings.lifequestConfigured) return null
        val base = settings.lifequestUrl.trim().trimEnd('/')
        val headers = mapOf("Authorization" to "Bearer ${settings.deviceToken.trim()}")
        return coroutineScope {
            val day = async(Dispatchers.IO) { runCatching { fetcher.get("$base/api/v1/day/$date", headers, timeoutMs) }.getOrNull() }
            val tasks = async(Dispatchers.IO) { runCatching { fetcher.get("$base/api/v1/tasks/today", headers, timeoutMs) }.getOrNull() }
            withContext(Dispatchers.IO) { combine(date, day.await(), tasks.await()) }
        }
    }

    private fun combine(date: LocalDate, dayRaw: String?, tasksRaw: String?): LifeQuestData {
        var events = dayRaw?.let { parseEvents(it) }
        var eventsCached = false
        if (events != null) cache.saveDay(date, dayRaw!!)
        else cache.loadDay(date)?.let { events = parseEvents(it); eventsCached = events != null }

        var tasks = tasksRaw?.let { parseTasks(it) }
        var tasksCached = false
        if (tasks != null) cache.saveTasks(tasksRaw!!)
        else cache.loadTasks()?.let { tasks = parseTasks(it); tasksCached = tasks != null }
        return LifeQuestData(events, tasks, eventsCached, tasksCached)
    }

    /** Null when the answer is unusable, or when the planning service was down (an empty day would be a false "agenda vide"). */
    internal fun parseEvents(raw: String): List<AgendaEvent>? = runCatching {
        val d = json.decodeFromString<DayDto>(raw)
        if ("planning" in d.unavailable || d.agenda == null) return null
        d.agenda.events.map {
            AgendaEvent(
                title = it.title,
                begin = Instant.parse(it.startsAt).toEpochMilli(),
                end = Instant.parse(it.endsAt).toEpochMilli(),
                allDay = it.allDay,
                location = it.location.takeIf { l -> l.isNotBlank() },
            )
        }.sortedWith(compareByDescending<AgendaEvent> { it.allDay }.thenBy { it.begin })
    }.getOrNull()

    internal fun parseTasks(raw: String): List<TodoTask>? = runCatching {
        json.decodeFromString<TaskListDto>(raw).items.filter { !it.isCompleted }.mapIndexed { i, t ->
            TodoTask(i.toLong(), t.title, t.priority, (t.drivingDueDate ?: t.dueDate)?.takeIf { it.isNotBlank() })
        }
    }.getOrNull()
}
