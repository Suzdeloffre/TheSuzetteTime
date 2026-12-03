package com.example.thesuzettetime.alarm

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BootReceiverTest {
    @Test fun rescheduleOnBoot() { // A-04
        val app = ApplicationProvider.getApplicationContext<Context>()
        val am = app.getSystemService(AlarmManager::class.java)
        assertNull(shadowOf(am).nextScheduledAlarm)
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNotNull(shadowOf(am).nextScheduledAlarm)
    }
}
