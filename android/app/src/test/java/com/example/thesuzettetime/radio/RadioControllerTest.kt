package com.example.thesuzettetime.radio

import androidx.media3.common.MediaItem
import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RadioControllerTest {
    @Test fun pauseResumeNextAndSpeed() { // A-12
        val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()
        val radio = RadioController(player)
        radio.load(listOf("a", "b", "c").map { MediaItem.Builder().setMediaId(it).setUri("asset:///$it.wav").build() }, autoPlay = true)
        assertTrue(radio.isPlaying)
        assertEquals(0, radio.currentIndex)

        radio.pause()
        assertFalse(radio.isPlaying)
        radio.resume()
        assertTrue(radio.isPlaying)

        radio.next()
        assertEquals(1, radio.currentIndex)
        assertEquals(0L, player.currentPosition)
        radio.next()
        radio.next() // already on the last section: stays there
        assertEquals(2, radio.currentIndex)

        radio.setSpeed(1.25f)
        assertEquals(1.25f, radio.speed, 0.0001f)
        player.release()
    }
}
