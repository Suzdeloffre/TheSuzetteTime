package com.example.thesuzettetime.radio

import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.edition.Edition
import com.example.thesuzettetime.edition.EditionEvents
import com.example.thesuzettetime.edition.EditionOrigin
import com.example.thesuzettetime.edition.EditionSource
import com.example.thesuzettetime.edition.EditionSources
import com.example.thesuzettetime.edition.LoadedEdition
import com.example.thesuzettetime.edition.Radio
import com.example.thesuzettetime.edition.Segment
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A-340: a radio left paused yesterday never comes back once today's edition is on the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OutdatedRadioTest {
    private class FakeSource(var edition: Edition, var origin: EditionOrigin = EditionOrigin.CACHE) : EditionSource {
        override suspend fun loadToday() = LoadedEdition(edition, origin)
        override suspend fun loadLocal() = LoadedEdition(edition, origin)
        override fun markRead(date: String) {}
    }

    private fun edition(date: String) = Edition(
        schemaVersion = 1, date = date, generatedAt = "${date}T04:00:00+01:00",
        radio = Radio(segments = listOf(Segment(id = "intro", title = "Intro", audio = "file:///nowhere/a.ogg"))),
    )

    private val saved = EditionSources.factory
    private val source = FakeSource(edition("2026-12-31"))
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val service by lazy {
        val start = Intent(app, RadioService::class.java).setAction(RadioService.ACTION_START_RADIO)
            .putExtra(RadioService.EXTRA_OUTPUT, RadioService.OUTPUT_LOCAL)
        Robolectric.buildService(RadioService::class.java, start).create().startCommand(0, 1)
    }
    private val player: Player
        get() = RadioService::class.java.getDeclaredField("player").apply { isAccessible = true }.get(service.get()) as Player

    @Before fun start() {
        EditionSources.factory = { source }
        service
        settle { player.mediaItemCount > 0 }
        assertEquals(1, player.mediaItemCount)
    }

    @After fun restore() {
        service.destroy()
        EditionSources.factory = saved
    }

    private fun settle(condition: () -> Boolean = { false }) {
        val deadline = System.currentTimeMillis() + if (condition()) 0 else 600
        while (System.currentTimeMillis() < deadline && !condition()) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    private fun dropped() = shadowOf(service.get()).isStoppedBySelf

    private fun publish(date: String, origin: EditionOrigin = EditionOrigin.CACHE) {
        source.edition = edition(date)
        source.origin = origin
        EditionEvents.notifyChanged()
        settle(::dropped)
    }

    @Test fun A340_pausedRadioIsDroppedWhenTheNewEditionArrives() {
        player.pause()
        settle()
        assertFalse(dropped()) // same edition: it can be resumed
        publish("2027-01-01")
        assertTrue(dropped())
    }

    @Test fun A340_radioBeingHeardIsNotCutButDoesNotComeBack() {
        publish("2027-01-01")
        assertFalse(dropped())
        player.pause()
        settle(::dropped)
        assertTrue(dropped())
    }

    @Test fun A340_nothingIsDroppedWithoutANewerEdition() {
        player.pause()
        publish("2026-12-31") // the update of 9:30
        publish("2027-01-01", EditionOrigin.FALLBACK) // nothing downloaded yet
        assertFalse(dropped())
    }
}
