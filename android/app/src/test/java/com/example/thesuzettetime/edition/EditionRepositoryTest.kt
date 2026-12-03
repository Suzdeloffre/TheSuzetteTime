package com.example.thesuzettetime.edition

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.FakeServer
import com.example.thesuzettetime.sampleEditionText
import com.example.thesuzettetime.settings.Settings
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EditionRepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today = LocalDate.of(2026, 12, 3)
    private var latestStatus = 404
    private var server: FakeServer? = null
    private lateinit var store: EditionStore

    @Before fun setUp() {
        val id = System.nanoTime()
        store = EditionStore(File(context.cacheDir, "editions-test-$id"), context.getSharedPreferences("t$id", Context.MODE_PRIVATE))
    }

    @After fun tearDown() { server?.stop() }

    private fun startServer() {
        server = FakeServer { req ->
            when {
                req.path == "/v1/editions/latest" -> latestStatus to (if (latestStatus == 200) sampleEditionText().toByteArray() else ByteArray(0))
                req.path.contains("/fichiers/") -> 200 to "AUDIO".toByteArray()
                else -> 404 to ByteArray(0)
            }
        }
    }

    private fun repo(s: Settings) = EditionRepository(context, { s }, store, { today })

    @Test fun noEdition_buildsFallbackFromLocalData() = runBlocking { // A-08
        startServer()
        val weather = Weather("Besançon", "Ciel couvert", 1.0, 5.0)
        store.saveWeather(weather)
        val loaded = repo(Settings(serverUrl = server!!.url, apiToken = "t")).loadToday()
        assertEquals(EditionOrigin.FALLBACK, loaded.origin)
        assertTrue(loaded.edition.fallback)
        assertEquals(weather, loaded.edition.weather)
        assertTrue(loaded.edition.radio.segments.isEmpty()) // agenda and tasks are added by the playlist
        assertTrue(loaded.edition.alerts.single().startsWith("Édition de secours"))
    }

    @Test fun noServer_usesDemoEdition() = runBlocking {
        val loaded = repo(Settings()).loadToday()
        assertEquals(EditionOrigin.DEMO, loaded.origin)
        assertTrue(loaded.edition.radio.segments.isNotEmpty())
    }

    @Test fun downloadedEdition_isServedFromCacheWithResolvedAudio() = runBlocking {
        latestStatus = 200
        startServer()
        val r = repo(Settings(serverUrl = server!!.url, apiToken = "t"))
        val loaded = r.loadToday()
        assertEquals(EditionOrigin.CACHE, loaded.origin)
        assertTrue(loaded.edition.radio.segments.all { it.audio.startsWith("file:") })
        // second call and local-only load do not hit the network again
        val before = server!!.requests.size
        assertEquals(EditionOrigin.CACHE, r.loadToday().origin)
        assertEquals(EditionOrigin.CACHE, r.loadLocal().origin)
        assertEquals(before, server!!.requests.size)
    }

    @Test fun keepsOnlySevenLatestEditions() {
        (1..9).forEach { store.write("2026-11-%02d".format(it), sampleEditionText()) }
        store.prune()
        val left = store.dir("x").parentFile!!.listFiles()!!.filter { it.isDirectory }.map { it.name }.sorted()
        assertEquals((3..9).map { "2026-11-%02d".format(it) }, left)
    }

    @Test fun audioPathsCannotEscapeTheEditionFolder() {
        assertNotNull(store.audioFile("2026-12-03", "audio/a.mp3"))
        assertNull(store.audioFile("2026-12-03", "../../x.mp3"))
    }

    @Test fun markRead_isRemembered() {
        assertFalse(store.isRead("2026-12-03"))
        store.markRead("2026-12-03")
        assertTrue(store.isRead("2026-12-03"))
    }

    @Test fun clearHistory_removesEditionsAndReadMark() = runBlocking {
        latestStatus = 200
        startServer()
        val r = repo(Settings(serverUrl = server!!.url, apiToken = "t"))
        r.loadToday()
        store.markRead("2026-12-03")
        val before = EditionEvents.version.value
        r.clearHistory()
        assertNull(store.read("2026-12-03"))
        assertNull(store.lastWeather())
        assertFalse(store.isRead("2026-12-03"))
        assertTrue(EditionEvents.version.value > before)
        assertEquals(EditionOrigin.FALLBACK, r.loadLocal().origin)
    }

    @Test fun download_notifiesEditionChange() = runBlocking {
        latestStatus = 200
        startServer()
        val before = EditionEvents.version.value
        repo(Settings(serverUrl = server!!.url, apiToken = "t")).download()
        assertTrue(EditionEvents.version.value > before)
    }
}
