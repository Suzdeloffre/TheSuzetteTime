package com.example.thesuzettetime.radio

import android.content.Context
import android.net.Uri
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.TestEdition
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RadioLoaderTest {
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)

    @Before fun setUp() { player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build() }
    @After fun tearDown() { scope.cancel(); player.release() }

    private val items get() = RadioPlaylist.build(TestEdition.sample(), emptyList(), emptyList())
    private fun ids() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
    private fun uri(item: RadioItem) = Uri.parse("file:///tmp/${item.id}.wav")

    @Test fun A72_radioStartsBeforeTheAgendaIsRendered() {
        val gate = CompletableDeferred<Uri?>() // the agenda voice never answers
        RadioLoader(player) { gate.await() }.start(scope, items, autoPlay = true)
        // Server sections are already queued and playing, nothing waited for the voice.
        assertEquals(listOf("intro", "meteo", "actualites", "horoscope", "cloture"), ids())
        assertTrue(player.playWhenReady)
    }

    @Test fun A73_agendaAndTasksAreInsertedAtTheirPlaceWhenReady() {
        val gates = mapOf("agenda" to CompletableDeferred<Uri?>(), "taches" to CompletableDeferred<Uri?>())
        RadioLoader(player) { gates.getValue(it.id).await() }.start(scope, items, autoPlay = true)
        gates.getValue("agenda").complete(Uri.parse("file:///tmp/agenda.wav"))
        assertEquals(listOf("intro", "meteo", "actualites", "agenda", "horoscope", "cloture"), ids())
        gates.getValue("taches").complete(Uri.parse("file:///tmp/taches.wav"))
        assertEquals(listOf("intro", "meteo", "actualites", "agenda", "taches", "horoscope", "cloture"), ids())
    }

    @Test fun A73_failedOrThrowingSynthesisDoesNotBlockTheRadio() {
        RadioLoader(player) { if (it.id == "agenda") null else throw IllegalStateException("no voice") }
            .start(scope, items, autoPlay = true)
        assertEquals(listOf("intro", "meteo", "actualites", "horoscope", "cloture"), ids())
        assertTrue(player.playWhenReady)
    }

    @Test fun A73_lateSectionGoesRightAfterTheCurrentOne() {
        val gate = CompletableDeferred<Uri?>()
        RadioLoader(player) { if (it.id == "agenda") gate.await() else uri(it) }.start(scope, items, autoPlay = true)
        player.seekTo(3, 0) // already on the horoscope when the agenda is ready
        gate.complete(uri(items.first { it.id == "agenda" }))
        assertEquals(listOf("intro", "meteo", "actualites", "horoscope", "agenda", "cloture"), ids().filter { it != "taches" })
        assertEquals("horoscope", player.getMediaItemAt(player.currentMediaItemIndex).mediaId)
    }
}
