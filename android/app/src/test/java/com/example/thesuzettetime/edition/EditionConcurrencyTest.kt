package com.example.thesuzettetime.edition

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.FakeServer
import com.example.thesuzettetime.radio.RadioPlaylist
import com.example.thesuzettetime.sampleEditionText
import com.example.thesuzettetime.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** A-253 to A-262: bug of 29/12, concurrent downloads stored an edition with only the closing section (F31, F32). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EditionConcurrencyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val date = "2026-12-03"
    private val names = listOf("intro", "meteo", "actualites", "horoscope", "cloture")
    private lateinit var root: File
    private lateinit var store: EditionStore
    private lateinit var server: FakeServer
    @Volatile private var revision = 1
    @Volatile private var emptyFile: String? = null
    @Volatile private var latestStatus = 200
    /** When set, the first audio request waits until a second caller has had time to start (or 1 s). */
    @Volatile private var gate: CountDownLatch? = null
    private val audioRequests = AtomicInteger()
    private val started = CountDownLatch(1)

    @Before fun setUp() {
        val id = System.nanoTime()
        root = File(context.cacheDir, "editions-conc-$id")
        store = EditionStore(root, context.getSharedPreferences("conc$id", Context.MODE_PRIVATE))
        server = FakeServer(Executors.newCachedThreadPool()) { req ->
            when {
                req.path == "/v1/editions/latest" ->
                    latestStatus to (if (latestStatus == 200) edition(revision).toByteArray() else ByteArray(0))
                req.path.contains("/fichiers/") -> {
                    if (audioRequests.incrementAndGet() == 1) {
                        started.countDown()
                        gate?.await(1, TimeUnit.SECONDS)
                    }
                    200 to (if (emptyFile?.let { req.path.endsWith(it) } == true) ByteArray(0) else "AUDIO".toByteArray())
                }
                else -> 404 to ByteArray(0)
            }
        }
    }

    @After fun tearDown() = server.stop()

    private fun edition(r: Int) =
        sampleEditionText().replaceFirst("\"schema_version\": 1,", "\"schema_version\": 2, \"revision\": $r,")

    private fun repo() = EditionRepository(context, { Settings(serverUrl = server.url, apiToken = "t") }, store, { LocalDate.parse(date) })

    private fun file(name: String) = File(store.dir(date), "audio/$name")

    private fun assertComplete() {
        names.forEach { assertEquals(it, "AUDIO", file("$it.mp3").readText()) }
        assertFalse(store.stagingDir(date).exists())
        assertEquals(listOf(date), root.listFiles()!!.filter { it.isDirectory }.map { it.name })
    }

    /** State read on the phone on 29/12: edition.json, the closing, and an unfinished `.part` of the intro. */
    private fun brokenLocalEdition(r: Int = 1) {
        store.write(date, edition(r))
        File(store.dir(date), "audio").mkdirs()
        file("cloture.mp3").writeText("AUDIO")
        file("intro.mp3.part").writeText("PARTIAL")
    }

    /** Starts a second download while the first one is in the middle of its audio files. */
    private fun twoDownloads(second: suspend () -> Unit) = runBlocking {
        gate = CountDownLatch(1)
        val first = async(Dispatchers.IO) { repo().download() }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        val other = async(Dispatchers.IO) { second() }
        awaitAll(first, other)
    }

    @Test fun A253_twoSimultaneousDownloadsGiveACompleteEdition() {
        twoDownloads { repo().download() }
        assertComplete()
        // the second caller waited, then found the edition complete: each audio file was asked once
        assertEquals(names.size, audioRequests.get())
    }

    @Test fun A254_radioLoadedDuringADownloadGetsTheWholeEdition() {
        twoDownloads {
            val loaded = repo().loadToday().edition
            assertEquals(names, loaded.radio.segments.map { it.id })
        }
        assertComplete()
    }

    @Test fun A255_emptyFileFailsTheStorageAndKeepsTheOldEdition() = runBlocking {
        repo().download()
        revision = 2
        emptyFile = "meteo.mp3"
        assertFalse(repo().refreshToday())
        assertEquals(1, store.read(date)!!.revision)
        assertComplete()
    }

    @Test fun A256_emptyFileOnFirstDownloadStoresNothing() = runBlocking {
        emptyFile = "meteo.mp3"
        assertTrue(runCatching { repo().download() }.isFailure)
        assertFalse(store.dir(date).exists())
        assertFalse(store.stagingDir(date).exists())
    }

    @Test fun A257_incompleteEditionWithPartFileIsDownloadedAgainAtEqualRevision() = runBlocking {
        brokenLocalEdition()
        assertFalse(store.isComplete(store.read(date)!!))
        assertTrue(repo().refreshToday())
        assertComplete()
        assertFalse(file("intro.mp3.part").exists())
    }

    @Test fun A258_emptyFileMakesTheLocalEditionIncomplete() = runBlocking {
        repo().download()
        file("meteo.mp3").writeText("")
        repo().download()
        assertComplete()
    }

    @Test fun A259_radioRepairsAnIncompleteEditionBeforeStarting() = runBlocking {
        brokenLocalEdition()
        val loaded = repo().loadToday().edition
        assertEquals(names, loaded.radio.segments.map { it.id })
        assertComplete()
    }

    @Test fun A260_radioSaysItIsIncompleteWhenTheRepairFails() = runBlocking {
        brokenLocalEdition()
        latestStatus = 500
        val loaded = repo().loadToday()
        assertEquals(EditionOrigin.CACHE, loaded.origin)
        val items = RadioPlaylist.build(loaded.edition)
        assertEquals(listOf(EditionRepository.INCOMPLETE_ID, "cloture"), items.map { it.id })
        assertEquals("Radio incomplète", items.first().title)
        assertEquals(EditionRepository.INCOMPLETE_TEXT, items.first().localText)
    }

    @Test fun A261_interruptedDownloadLeftoversAreRemoved() = runBlocking {
        val leftover = File(store.newStagingDir("2026-12-02"), "audio/intro.mp3.part")
        leftover.parentFile!!.mkdirs()
        leftover.writeText("PARTIAL")
        repo().download()
        assertComplete()
    }

    @Test fun A262_clearingTheHistoryWaitsForTheRunningDownload() {
        twoDownloads { repo().clearHistory() }
        assertFalse(store.dir(date).exists())
        assertFalse(store.stagingDir(date).exists())
    }
}
