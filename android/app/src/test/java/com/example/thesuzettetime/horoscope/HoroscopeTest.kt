package com.example.thesuzettetime.horoscope

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.FakeServer
import com.example.thesuzettetime.settings.Settings
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HoroscopeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "horoscope-test-${System.nanoTime()}")
    private var server: FakeServer? = null
    private var status = 200

    @After fun tearDown() { server?.stop(); root.deleteRecursively() }

    private fun startServer() {
        server = FakeServer { req ->
            when {
                req.path == "/v1/horoscope/latest" -> status to (if (status == 200) HoroscopeFixture.json().toByteArray() else ByteArray(0))
                req.path == "/v1/editions/2026-12-20/fichiers/audio/horoscope.mp3" -> 200 to "AUDIO-H".toByteArray()
                else -> 404 to ByteArray(0)
            }
        }
    }

    private fun repo(s: Settings = Settings(serverUrl = server!!.url, apiToken = "jeton")) = HoroscopeRepository({ s }, root)

    @Test fun A190_contractIsParsed() {
        val h = HoroscopeFixture.parsed() // also carries an unknown future field: ignored
        assertEquals("2026-12-20", h.weekStart)
        assertEquals("Une semaine de rééquilibrage", h.title)
        assertEquals(7, h.days.size)
        assertEquals(listOf("dimanche", "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi"), h.days.map { it.weekday })
        assertEquals("favorable", h.days[0].mood)
        assertEquals("delicat", h.days[2].mood)
        assertEquals(listOf("travail", "amour"), h.days[0].watch.map { it.domain })
        assertEquals(listOf(2, 3), h.days[0].watch.map { it.level })
        assertTrue(h.days[1].watch.isEmpty())
        assertTrue(h.chronicle.western.contains("\n\n"))
        assertEquals("Chronique chinoise de la semaine.", h.chronicle.chinese)
        assertEquals("audio/horoscope.mp3", h.audio!!.audio)
        assertEquals(95.5, h.audio!!.durationS, 0.0)
        assertEquals("Divertissement, rédigé par l'IA", h.disclaimer)
        assertTrue(h.ai)
        assertNull(HoroscopeParser.parse(HoroscopeFixture.json(audio = null)).audio)
    }

    @Test fun A192_notFoundMeansNotYetWithoutCache() = runBlocking {
        status = 404
        startServer()
        assertEquals(HoroscopeResult.NotYet, repo().load())
    }

    @Test fun A194_downloadsWithTheEditionTokenThenWorksOffline() = runBlocking {
        startServer()
        val online = repo().load() as HoroscopeResult.Loaded
        assertFalse(online.offline)
        assertEquals("Bearer jeton", server!!.requests.first { it.path == "/v1/horoscope/latest" }.authorization)
        assertNotNull(online.audioUri)
        assertEquals("AUDIO-H", File(java.net.URI(online.audioUri!!)).readText())
        // Server gone: the copy kept on the phone (text and audio) is shown, flagged offline.
        server!!.stop()
        val offline = repo().load() as HoroscopeResult.Loaded
        assertTrue(offline.offline)
        assertEquals(online.horoscope, offline.horoscope)
        assertEquals(online.audioUri, offline.audioUri)
        // The tab also keeps the cached week when the server answers 404 or has no address.
        assertTrue(repo(Settings()).load() is HoroscopeResult.Loaded)
    }

    @Test fun A194_unreachableServerWithoutCacheGivesAMessage() = runBlocking {
        startServer()
        val url = server!!.url
        server!!.stop()
        val r = repo(Settings(serverUrl = url, apiToken = "jeton")).load()
        assertTrue(r is HoroscopeResult.Unavailable)
    }

    @Test fun A194_textIsKeptWhenTheAudioDownloadFails() = runBlocking {
        server = FakeServer { req -> if (req.path == "/v1/horoscope/latest") 200 to HoroscopeFixture.json().toByteArray() else 500 to ByteArray(0) }
        val r = repo().load() as HoroscopeResult.Loaded
        assertNull(r.audioUri)
        assertEquals(7, r.horoscope.days.size)
    }
}
