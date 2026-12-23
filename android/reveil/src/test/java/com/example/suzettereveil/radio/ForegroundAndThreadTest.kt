package com.example.suzettereveil.radio

import android.app.Application
import android.content.Intent
import android.media.AudioManager
import androidx.media3.common.C
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ForegroundAndThreadTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun service(action: String) = Robolectric.buildService(
        RadioService::class.java, Intent().setAction(action),
    ).create().startCommand(0, 1).get()

    /** Bug of 23/12/2026: Media3 left the foreground when the music stopped, the process was frozen, no voice. */
    @Test fun A221_serviceStaysInTheForegroundBetweenTheMusicAndTheVoice() {
        val service = service(RadioService.ACTION_START_WAKE)
        val session = service.session!!
        service.addSession(session)
        service.startMusic()
        service.stopMusic() // nothing left to play while the voice is being made
        service.onUpdateNotification(session, false) // what Media3 calls on every player change
        shadowOf(Looper.getMainLooper()).idle()

        val shadow = shadowOf(service)
        assertFalse("still in the foreground", shadow.isForegroundStopped)
        assertFalse(shadow.isStoppedBySelf)
        assertEquals("the wake-up notification is the one shown", 42, shadow.lastForegroundNotificationId)
        assertNotNull(shadow.lastForegroundNotification)

        service.onStartCommand(Intent().setAction(RadioService.ACTION_STOP), 0, 2)
        assertTrue("« Arrêter » leaves the foreground", shadow.isForegroundStopped)
        assertTrue(shadow.isStoppedBySelf)
    }

    @Test fun A227_serviceStopsByItselfAfterTheMaximumDelay() {
        val service = service(RadioService.ACTION_START_WAKE_RADIO)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(14))
        assertFalse(shadowOf(service).isStoppedBySelf)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    /** With the media volume at zero the voice could not be heard: it is on the alarm volume, like the music. */
    @Test fun A251_theWakeVoiceUsesTheAlarmStream() {
        val service = service(RadioService.ACTION_START_WAKE_RADIO)
        val attributes = service.session!!.player.audioAttributes
        assertEquals(C.USAGE_ALARM, attributes.usage)
        assertEquals(C.AUDIO_CONTENT_TYPE_SPEECH, attributes.contentType)
        shadowOf(Looper.getMainLooper()).idle()
        val audio = shadowOf(service.getSystemService(AudioManager::class.java))
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, audio.lastAudioFocusRequest.durationHint)
        service.onStartCommand(Intent().setAction(RadioService.ACTION_STOP), 0, 2)
        assertNotNull("the focus is given back", audio.lastAbandonedAudioFocusRequest)
    }

    /** Crash of 19/12/2026: the model was released while it was speaking. */
    @Test fun A222_modelIsNeverReleasedDuringASynthesis() = runBlocking {
        val events = CopyOnWriteArrayList<String>()
        val speaking = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        val released = CountDownLatch(1)
        val threads = CopyOnWriteArrayList<String>()
        val synth = object : VoiceSynth {
            override val sampleRate = 22050
            override fun generate(text: String, speed: Float): FloatArray {
                threads += Thread.currentThread().name
                speaking.countDown()
                goOn.await(5, TimeUnit.SECONDS)
                events += "generated"
                return FloatArray(200) { 0.1f }
            }
            override fun release() {
                threads += Thread.currentThread().name
                events += "released"
                released.countDown()
            }
        }
        val speech = PiperSpeech(tmp.newFolder(), { synth })
        val job = async(Dispatchers.IO) { speech.synthesize("salut", "Bonjour.") }
        assertTrue(speaking.await(5, TimeUnit.SECONDS))
        speech.shutdown() // the service is destroyed in the middle of the synthesis
        Thread.sleep(200)
        assertTrue("not released while speaking", events.isEmpty())
        goOn.countDown()
        job.await()
        assertTrue(released.await(5, TimeUnit.SECONDS))
        assertEquals(listOf("generated", "released"), events.toList())
        assertEquals("one dedicated thread", 1, threads.map { it.substringBefore(" @") }.distinct().size)
        assertTrue(threads[0].startsWith("sherpa-voice"))
        assertEquals("never loaded again after shutdown", null, speech.synthesize("meteo", "Il pleut."))
    }
}
