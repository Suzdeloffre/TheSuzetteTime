package com.example.thesuzettetime.radio

import android.content.Context
import android.net.Uri
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.edition.Subtitle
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

    /** The sample broadcast where the sections [localIds] have no audio, so the phone's voice reads them. */
    private fun items(vararg localIds: String): List<RadioItem> {
        val base = TestEdition.sample()
        val segments = base.radio.segments.map {
            if (it.id in localIds) it.copy(audio = "", subtitles = listOf(Subtitle(0.0, 1.0, "Texte de ${it.id}."))) else it
        }
        return RadioPlaylist.build(base.copy(radio = base.radio.copy(segments = segments)))
    }
    private fun ids() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
    private fun uri(item: RadioItem) = Uri.parse("file:///tmp/${item.id}.wav")

    @Test fun A72_radioStartsBeforeTheLocalSectionIsRendered() {
        val gate = CompletableDeferred<Uri?>() // the phone voice never answers
        RadioLoader(player) { gate.await() }.start(scope, items("actualites"), autoPlay = true)
        // Server sections are already queued and playing, nothing waited for the voice.
        assertEquals(listOf("intro", "meteo", "horoscope", "cloture"), ids())
        assertTrue(player.playWhenReady)
    }

    @Test fun A73_localSectionsAreInsertedAtTheirPlaceWhenReady() {
        val gates = mapOf("actualites" to CompletableDeferred<Uri?>(), "horoscope" to CompletableDeferred<Uri?>())
        RadioLoader(player) { gates.getValue(it.id).await() }.start(scope, items("actualites", "horoscope"), autoPlay = true)
        assertEquals(listOf("intro", "meteo", "cloture"), ids())
        gates.getValue("actualites").complete(Uri.parse("file:///tmp/actualites.wav"))
        assertEquals(listOf("intro", "meteo", "actualites", "cloture"), ids())
        gates.getValue("horoscope").complete(Uri.parse("file:///tmp/horoscope.wav"))
        assertEquals(listOf("intro", "meteo", "actualites", "horoscope", "cloture"), ids())
    }

    @Test fun A73_failedOrThrowingSynthesisDoesNotBlockTheRadio() {
        RadioLoader(player) { if (it.id == "actualites") null else throw IllegalStateException("no voice") }
            .start(scope, items("actualites", "horoscope"), autoPlay = true)
        assertEquals(listOf("intro", "meteo", "cloture"), ids())
        assertTrue(player.playWhenReady)
    }

    @Test fun A73_lateSectionGoesRightAfterTheCurrentOne() {
        val gate = CompletableDeferred<Uri?>()
        val list = items("meteo")
        RadioLoader(player) { if (it.id == "meteo") gate.await() else uri(it) }.start(scope, list, autoPlay = true)
        player.seekTo(2, 0) // already on the horoscope when the weather is ready
        gate.complete(uri(list.first { it.id == "meteo" }))
        assertEquals(listOf("intro", "actualites", "horoscope", "meteo", "cloture"), ids())
        assertEquals("horoscope", player.getMediaItemAt(player.currentMediaItemIndex).mediaId)
    }
}
