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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/** A-139: the 9:30 update (higher revision of the same date) replaces the night edition (F31). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EditionRevisionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today = LocalDate.of(2026, 12, 3)
    private lateinit var store: EditionStore
    private lateinit var server: FakeServer
    private var revision = 1
    private var audioBody = "AUDIO-R1"
    private var latestStatus = 200
    private var withWake = ""

    @Before fun setUp() {
        val id = System.nanoTime()
        store = EditionStore(File(context.cacheDir, "editions-rev-$id"), context.getSharedPreferences("rev$id", Context.MODE_PRIVATE))
        server = FakeServer { req ->
            when {
                req.path == "/v1/editions/latest" ->
                    latestStatus to (if (latestStatus == 200) withRevision(revision).toByteArray() else ByteArray(0))
                req.path.contains("/fichiers/") -> 200 to audioBody.toByteArray()
                else -> 404 to ByteArray(0)
            }
        }
    }

    @After fun tearDown() = server.stop()

    private fun withRevision(r: Int): String =
        sampleEditionText().replaceFirst("\"schema_version\": 1,", "\"schema_version\": 2, \"revision\": $r, $withWake")

    private fun repo() = EditionRepository(context, { Settings(serverUrl = server.url, apiToken = "t") }, store, { today })

    private fun audio() = File(store.dir("2026-12-03"), "audio/intro.mp3").readText()

    @Test fun A139_higherRevisionReplacesTheKeptOne() = runBlocking {
        val r = repo()
        assertTrue(r.refreshToday()) // nothing on the phone yet: the first edition is stored
        assertEquals(1, store.read("2026-12-03")!!.revision)
        assertEquals("AUDIO-R1", audio())
        revision = 2
        audioBody = "AUDIO-R2"
        assertTrue(r.refreshToday())
        assertEquals(2, store.read("2026-12-03")!!.revision)
        assertEquals("AUDIO-R2", audio()) // the audio was downloaded again too
        assertEquals(2, r.loadLocal().edition.revision)
        assertFalse(store.stagingDir("2026-12-03").exists())
    }

    @Test fun A139_sameRevisionIsIgnored() = runBlocking {
        val r = repo()
        r.refreshToday()
        audioBody = "AUDIO-OTHER"
        val requestsBefore = server.requests.size
        assertFalse(r.refreshToday())
        assertEquals("AUDIO-R1", audio())
        // only the edition file was asked for, no audio
        assertEquals(requestsBefore + 1, server.requests.size)
    }

    @Test fun A139_networkErrorKeepsTheOldEdition() = runBlocking {
        val r = repo()
        r.refreshToday()
        revision = 2
        audioBody = "AUDIO-R2"
        latestStatus = 500
        assertFalse(r.refreshToday())
        assertEquals(1, store.read("2026-12-03")!!.revision)
        assertEquals("AUDIO-R1", audio())
        // also when the server answers the edition but the audio download fails
        latestStatus = 200
        server.stop()
        assertFalse(r.refreshToday())
        assertEquals(1, store.read("2026-12-03")!!.revision)
        assertEquals("AUDIO-R1", audio())
        assertFalse(store.stagingDir("2026-12-03").exists())
    }

    @Test fun A139_downloadAlsoKeepsTheHigherRevision() = runBlocking {
        val r = repo()
        revision = 2
        r.download()
        revision = 1
        val kept = r.download()
        assertEquals(2, kept.revision)
        assertEquals(2, store.read("2026-12-03")!!.revision)
    }

    @Test fun A139_noServerMeansNothingToRefresh() = runBlocking {
        val r = EditionRepository(context, { Settings() }, store, { today })
        assertFalse(r.refreshToday())
    }

    @Test fun A141_wakeAudioIsDownloadedAndResolvedLocally() = runBlocking {
        val wake = "\"wake\": {\"segments\": [" +
            "{\"id\": \"reveil_meteo\", \"title\": \"Météo\", \"audio\": \"audio/reveil_meteo.mp3\", \"duration_s\": 30.0}," +
            "{\"id\": \"reveil_horoscope\", \"title\": \"Astres\", \"audio\": \"audio/reveil_horoscope.mp3\", \"duration_s\": 40.0}]},"
        withWake = wake
        val r = repo()
        val loaded = r.loadToday().edition
        val segs = loaded.wake!!.segments
        assertEquals(listOf("reveil_meteo", "reveil_horoscope"), segs.map { it.id })
        assertTrue(segs.all { it.audio.startsWith("file:") })
        assertEquals("AUDIO-R1", File(store.dir("2026-12-03"), "audio/reveil_meteo.mp3").readText())
        assertTrue(loaded.radio.segments.all { it.audio.startsWith("file:") })
    }

    @Test fun A141_v1EditionWithoutWakeIsUnchanged() = runBlocking {
        val loaded = repo().loadToday().edition
        assertEquals(null, loaded.wake)
        assertTrue(loaded.radio.segments.isNotEmpty())
    }
}
