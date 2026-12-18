package com.example.suzettereveil.data

import com.example.suzettereveil.settings.Settings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

class WakeDataLoaderTest {
    @get:Rule val tmp = TemporaryFolder()
    private val day = LocalDate.of(2026, 12, 9)
    private val phoneEvent = AgendaEvent("Dentiste (téléphone)", 1_000, 2_000, false, null)
    private val phoneTask = TodoTask(1, "Tâche du téléphone", "OTHER", null)
    private val weatherJson = """{"daily":{"weather_code":[3],"temperature_2m_max":[6.0],"temperature_2m_min":[2.0]},"hourly":{"time":[],"weather_code":[]}}"""

    private fun loader(fetch: HttpFetcher): WakeDataLoader {
        val lq = LifeQuestClient(fetch, LifeQuestCache(tmp.newFolder("c" + System.nanoTime())))
        return WakeDataLoader(lq, WeatherClient(fetch), { listOf(phoneEvent) }, { listOf(phoneTask) })
    }

    @Test fun A207_phoneIsUsedWhenLifeQuestIsNotSetUp() = runBlocking {
        val urls = mutableListOf<String>()
        val content = loader { url, _, _ -> urls += url; weatherJson }.load(Settings(), day)
        assertEquals(listOf(phoneEvent), content.events)
        assertEquals(listOf(phoneTask), content.tasks)
        assertNotNull(content.forecast)
        assertEquals("only the weather was asked", 1, urls.size)
        assertEquals(true, urls[0].contains("open-meteo"))
    }

    @Test fun A208_phoneIsUsedWhenLifeQuestIsUnreachableAndHasNoCache() = runBlocking {
        val content = loader { url, _, _ -> if ("open-meteo" in url) weatherJson else throw java.io.IOException("unreachable") }
            .load(Settings(lifequestUrl = "http://lq", deviceToken = "lqd_x"), day)
        assertEquals(listOf(phoneEvent), content.events)
        assertEquals(listOf(phoneTask), content.tasks)
        assertNotNull(content.forecast)
    }

    @Test fun A208_everythingFailingStillGivesAContentAndNeverThrows() = runBlocking {
        val broken = WakeDataLoader(
            LifeQuestClient({ _, _, _ -> throw java.io.IOException("x") }, LifeQuestCache(tmp.newFolder("z"))),
            WeatherClient { _, _, _ -> throw java.io.IOException("x") },
            { throw SecurityException("no calendar permission") }, { throw SecurityException("no tasks permission") },
        )
        val content = broken.load(Settings(lifequestUrl = "http://lq", deviceToken = "lqd_x"), day)
        assertEquals(WakeContentEmpty, Triple(content.forecast, content.events, content.tasks))
    }

    private val WakeContentEmpty = Triple(null, emptyList<AgendaEvent>(), emptyList<TodoTask>())
}
