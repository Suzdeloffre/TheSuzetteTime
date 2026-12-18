package com.example.suzettereveil.radio

import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager

/** Bug reported on 18/12/2026: the alarm sound played, but the voice never followed it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WakeAfterMusicTest {

    private val greeting = RadioItem("reveil_salut", "Le réveil", "Bonjour.")

    @Test fun A218_voiceReplacesTheStoppedAlarmSoundInsteadOfQueuingBehindIt() {
        val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build()
        // What the alarm left behind: the ringtone, stopped but still in the queue.
        player.setMediaItem(MediaItem.Builder().setUri("file:///alarm.ogg").setMediaId("alarm").build())
        player.stop()

        runBlocking {
            WakeRadioLoader(player) { Uri.parse("file:///${it.id}.wav") }
                .start(CoroutineScope(Dispatchers.Unconfined), greeting) {
                    listOf(RadioItem("reveil_meteo", "Météo", "Il fera beau."))
                }.join()
        }
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("the ringtone must be gone", listOf("reveil_salut", "reveil_meteo"),
            (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId })
        assertEquals("reveil_salut", player.currentMediaItem?.mediaId)
        assertTrue("the voice starts by itself", player.playWhenReady)
        player.release()
    }

    @Test fun A219_cpuStaysAwakeFromTheAlarmUntilStop() {
        val service = Robolectric.buildService(RadioService::class.java,
            Intent().setAction(RadioService.ACTION_START_WAKE)).create().startCommand(0, 1).get()

        val lock = ShadowPowerManager.getLatestWakeLock()
        assertNotNull("a locked phone must not fall asleep between the alarm sound and the voice", lock)
        assertTrue(lock.isHeld)

        service.onStartCommand(Intent().setAction(RadioService.ACTION_STOP), 0, 2)
        assertFalse("« Arrêter » releases the lock", lock.isHeld)
    }
}
