package com.example.suzettereveil.alarm

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.suzettereveil.settings.Settings
import com.example.suzettereveil.settings.settingsRepository
import kotlinx.coroutines.runBlocking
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
    @Test fun A199_alarmIsRegisteredAgainAfterBoot() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        runBlocking { app.settingsRepository().save(Settings(enabled = true, hour = 6, minute = 30)) }
        val am = app.getSystemService(AlarmManager::class.java)
        assertNull(shadowOf(am).nextScheduledAlarm)
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNotNull(shadowOf(am).nextScheduledAlarm)
    }

    @Test fun A199_nothingIsRegisteredAfterBootWhenTheAlarmIsOff() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        runBlocking { app.settingsRepository().save(Settings(enabled = false)) }
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(shadowOf(app.getSystemService(AlarmManager::class.java)).nextScheduledAlarm)
    }
}
