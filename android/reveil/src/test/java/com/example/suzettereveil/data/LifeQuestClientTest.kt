package com.example.suzettereveil.data

import com.example.suzettereveil.settings.Settings
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetSocketAddress
import java.time.LocalDate

class LifeQuestClientTest {
    @get:Rule val tmp = TemporaryFolder()
    private val day = LocalDate.of(2026, 12, 9)
    private var server: HttpServer? = null

    @After fun tearDown() { server?.stop(0) }

    private val dayJson = """{"date":"2026-12-09","agenda":{"date":"2026-12-09","events":[
        {"eventId":"e1","occurrenceDate":"2026-12-09","title":"Cours d'anglais","location":"salle 12","startsAt":"2026-12-09T09:00:00.000Z","endsAt":"2026-12-09T11:00:00.000Z","allDay":false,"kind":"course","categoryId":null,"taskId":null,"isLocked":true,"isRecurring":true,"categoryColor":null},
        {"eventId":"e2","occurrenceDate":"2026-12-09","title":"Anniversaire de Léa","location":"","startsAt":"2026-12-09T00:00:00.000Z","endsAt":"2026-12-10T00:00:00.000Z","allDay":true,"kind":"event","categoryId":null,"taskId":null,"isLocked":false,"isRecurring":false,"categoryColor":null}],
        "tasks":[]},"notes":[],"unavailable":[]}"""
    private val tasksJson = """{"items":[
        {"id":"t1","title":"Envoyer le dossier","priority":"IMPORTANT_URGENT","dueDate":"2026-12-08","drivingDueDate":"2026-12-08","isCompleted":false,"steps":[]},
        {"id":"t2","title":"Déjà fait","priority":"OTHER","dueDate":null,"drivingDueDate":null,"isCompleted":true},
        {"id":"t3","title":"Appeler le notaire","priority":"URGENT","dueDate":"2026-12-09","drivingDueDate":"2026-12-09","isCompleted":false}],"nextCursor":null}"""

    private fun settings(url: String = "http://lq.test:8080/") = Settings(lifequestUrl = url, deviceToken = "lqd_secret")
    private fun client(f: HttpFetcher) = LifeQuestClient(f, LifeQuestCache(tmp.newFolder("cache" + System.nanoTime())))

    @Test fun A203_readsTheDayAndTheTasksWithTheDeviceToken() = runBlocking {
        val requests = mutableListOf<Pair<String, Map<String, String>>>()
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        srv.createContext("/") { ex ->
            requests += ex.requestURI.path to mapOf("Authorization" to (ex.requestHeaders.getFirst("Authorization") ?: ""), "Method" to ex.requestMethod)
            val body = when (ex.requestURI.path) {
                "/api/v1/day/2026-12-09" -> dayJson
                "/api/v1/tasks/today" -> tasksJson
                else -> ""
            }.toByteArray()
            ex.sendResponseHeaders(if (body.isEmpty()) 404 else 200, if (body.isEmpty()) -1 else body.size.toLong())
            if (body.isNotEmpty()) ex.responseBody.use { it.write(body) }
            ex.close()
        }
        srv.start(); server = srv
        // The real HTTP client, against a local server standing in for the BFF.
        val data = client(UrlFetcher).load(settings("http://127.0.0.1:${srv.address.port}/"), day)!!
        assertEquals(setOf("/api/v1/day/2026-12-09", "/api/v1/tasks/today"), requests.map { it.first }.toSet())
        assertTrue(requests.all { it.second["Authorization"] == "Bearer lqd_secret" && it.second["Method"] == "GET" })
        assertEquals(2, data.events!!.size)
        assertEquals(2, data.tasks!!.size)
    }

    @Test fun A204_agendaAndTasksAreConverted() = runBlocking {
        val data = client { url, _, _ -> if ("/day/" in url) dayJson else tasksJson }.load(settings(), day)!!
        val events = data.events!!
        assertEquals(listOf("Anniversaire de Léa", "Cours d'anglais"), events.map { it.title }) // all-day first
        assertTrue(events[0].allDay)
        val english = events[1]
        assertEquals("salle 12", english.location)
        assertNull(events[0].location) // blank location is no location
        assertEquals(java.time.Instant.parse("2026-12-09T09:00:00Z").toEpochMilli(), english.begin)
        assertEquals(java.time.Instant.parse("2026-12-09T11:00:00Z").toEpochMilli(), english.end)
        val tasks = data.tasks!!
        assertEquals(listOf("Envoyer le dossier", "Appeler le notaire"), tasks.map { it.title }) // completed one dropped
        assertEquals("IMPORTANT_URGENT", tasks[0].priority)
        assertEquals("2026-12-08", tasks[0].deadline)
    }

    @Test fun A205_lastAnswerIsUsedWhenTheNetworkIsDown() = runBlocking {
        val cache = LifeQuestCache(tmp.newFolder("shared"))
        LifeQuestClient({ url, _, _ -> if ("/day/" in url) dayJson else tasksJson }, cache).load(settings(), day)
        val offline = LifeQuestClient({ _, _, _ -> throw java.io.IOException("offline") }, cache)
        val data = offline.load(settings(), day)!!
        assertEquals(2, data.events!!.size); assertTrue(data.eventsFromCache)
        assertEquals(2, data.tasks!!.size); assertTrue(data.tasksFromCache)
        // the cached day is the day of its date: tomorrow's morning does not reuse today's agenda
        val tomorrow = offline.load(settings(), day.plusDays(1))!!
        assertNull(tomorrow.events)
        assertEquals(2, tomorrow.tasks!!.size)
    }

    @Test fun A206_planningServiceDownIsNotAnEmptyAgenda() = runBlocking {
        val down = """{"date":"2026-12-09","agenda":{"date":"2026-12-09","events":[],"tasks":[]},"notes":[],"unavailable":["planning"]}"""
        val cache = LifeQuestCache(tmp.newFolder("c"))
        LifeQuestClient({ url, _, _ -> if ("/day/" in url) dayJson else tasksJson }, cache).load(settings(), day)
        val data = LifeQuestClient({ url, _, _ -> if ("/day/" in url) down else tasksJson }, cache).load(settings(), day)!!
        assertEquals(2, data.events!!.size) // the cached real agenda, not "agenda vide"
        assertTrue(data.eventsFromCache)
        // and a fresh empty day (service up) is a real empty agenda
        val empty = """{"date":"2026-12-09","agenda":{"date":"2026-12-09","events":[],"tasks":[]},"notes":[],"unavailable":[]}"""
        val real = client { url, _, _ -> if ("/day/" in url) empty else tasksJson }.load(settings(), day)!!
        assertEquals(emptyList<AgendaEvent>(), real.events)
        assertFalse(real.eventsFromCache)
    }

    @Test fun A207_notSetUpMeansNoRequestAtAll() = runBlocking {
        var calls = 0
        val c = client { _, _, _ -> calls++; "{}" }
        assertNull(c.load(Settings(), day))
        assertNull(c.load(Settings(lifequestUrl = "http://x"), day)) // address without token
        assertNull(c.load(Settings(deviceToken = "lqd_x"), day)) // token without address
        assertEquals(0, calls)
    }
}
