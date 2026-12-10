package com.example.thesuzettetime.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.ui.LetterActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class EnvelopeNotificationTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()

    @Before fun grant() {
        shadowOf(app as android.app.Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    // The wake-up alarm no longer posts the letter (V2): the letter alarm does, at the letter time.
    private fun fire() = kotlinx.coroutines.runBlocking { LetterAlarmReceiver.handle(app) }

    @Test fun postsEnvelopeWithLetterIntent() { // A-03
        fire()
        val nm = app.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(nm).allNotifications
        assertEquals(1, posted.size)
        val n = posted[0]
        assertEquals("android.app.Notification\$BigPictureStyle", n.extras.getString(Notification.EXTRA_TEMPLATE))
        val target = shadowOf(n.contentIntent).savedIntent.component!!.className
        assertEquals(LetterActivity::class.java.name, target)
    }

    @Test fun reschedulesNextAlarm() { // A-03
        val before = System.currentTimeMillis()
        fire()
        val am = app.getSystemService(AlarmManager::class.java)
        val next = shadowOf(am).nextScheduledAlarm
        assertNotNull(next)
        assertTrue(next!!.triggerAtMs > before)
    }
}
