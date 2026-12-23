package com.example.suzettereveil.radio

import android.app.AlarmManager
import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.suzettereveil.alarm.AlarmReceiver
import com.example.suzettereveil.alarm.AlarmScheduler
import com.example.suzettereveil.data.DayForecast
import com.example.suzettereveil.settings.Settings
import com.example.suzettereveil.settings.settingsRepository
import com.example.suzettereveil.work.PrepareReceiver
import com.example.suzettereveil.work.WakePreparation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PreparedWakeTest {
    @get:Rule val tmp = TemporaryFolder()
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val paris = ZoneId.of("Europe/Paris")
    private val trigger = ZonedDateTime.of(2026, 12, 24, 6, 59, 0, 0, paris)
    private val millis = trigger.toInstant().toEpochMilli()
    private val settings = Settings(enabled = true, hour = 6, minute = 59, musicSeconds = 60)
    private val content = WakeContent(DayForecast(2, 8, 3, emptyList()), emptyList(), emptyList())

    private class FakeSpeech(private val dir: File, private val failOn: String? = null) : SpeechRenderer {
        var shut = false
        override suspend fun synthesize(id: String, text: String): File? =
            if (id == failOn) null else File(dir, "local-$id.wav").also { it.parentFile?.mkdirs(); it.writeText(text) }
        override fun shutdown() { shut = true }
    }

    private fun alarms() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms

    @Test fun A228_preparationIsPlannedFifteenMinutesBeforeAndCancelledWithTheAlarm() {
        val now = trigger.minusHours(9)
        AlarmScheduler.schedule(app, settings, now)
        val (clock, preparation) = alarms().partition { it.alarmClockInfo != null }
        assertEquals(millis, clock.single().triggerAtTime)
        assertEquals(millis - Duration.ofMinutes(15).toMillis(), preparation.single().triggerAtTime)
        assertTrue(preparation.single().isAllowWhileIdle)

        AlarmScheduler.schedule(app, settings.copy(enabled = false), now)
        assertTrue(alarms().isEmpty())
        // set less than 15 minutes ahead: prepared at once
        assertEquals(millis - 60_000, WakePreparation.startAt(millis - 60_000, millis))
    }

    @Test fun A230_everySectionIsMadeInAdvanceWithTheTimeItWillBeHeard() = runBlocking {
        val store = PreparedWakeStore(tmp.newFolder())
        var speech: FakeSpeech? = null
        val ready = WakePreparer(store, { dir -> FakeSpeech(dir).also { speech = it } }, { _, _ -> content })
            .prepare(trigger, settings)
        assertTrue(ready)
        assertTrue("the model is released", speech!!.shut)
        val sections = store.find(millis, settings)!!
        assertEquals(WakePlaylist.WAKE_ORDER, sections.map { it.item.id })
        // alarm 6 h 59 + 1 minute of music
        assertTrue(sections[0].item.localText, sections[0].item.localText.contains("Il est 7 heures."))
    }

    @Test fun A229_preparedFilesAreOnlyUsedForTheirAlarmAndSettings() = runBlocking {
        val store = PreparedWakeStore(tmp.newFolder())
        WakePreparer(store, { FakeSpeech(it) }, { _, _ -> content }).prepare(trigger, settings)
        assertNotNull(store.find(millis, settings))
        assertNull("snooze or test: live", store.find(0L, settings))
        assertNull("another alarm", store.find(millis + 60_000, settings))
        assertNull("settings changed", store.find(millis, settings.copy(speechRate = 1.1f)))
        store.find(millis, settings)!![2].file.delete()
        assertNull("a file is gone: live", store.find(millis, settings))
    }

    @Test fun A231_aFailedPreparationLeavesNothingAndTheAlarmStays() = runBlocking {
        val store = PreparedWakeStore(tmp.newFolder())
        AlarmScheduler.schedule(app, settings, trigger.minusHours(1))
        assertFalse(WakePreparer(store, { FakeSpeech(it, failOn = "reveil_agenda") }, { _, _ -> content }).prepare(trigger, settings))
        assertFalse(WakePreparer(store, { FakeSpeech(it) }, { _, _ -> error("no network") }).prepare(trigger, settings))
        assertFalse(
            "weather not read: to be tried again",
            WakePreparer(store, { FakeSpeech(it) }, { _, _ -> content.copy(forecast = null) })
                .prepare(trigger, settings, requireWeather = true),
        )
        assertNull(store.find(millis, settings))
        assertEquals(millis, alarms().single { it.alarmClockInfo != null }.triggerAtTime)
        // the receiver never throws, even when the background queue is not available
        PrepareReceiver().onReceive(app, Intent().putExtra(WakePreparation.EXTRA_TRIGGER, millis))
    }

    @Test fun A232_theAlarmPassesItsPlannedTimeButASnoozeDoesNot() {
        runBlocking { app.settingsRepository().save(settings) }
        AlarmScheduler.schedule(app, settings, trigger.minusHours(1))
        val regular = shadowOf(alarms().single { it.alarmClockInfo != null }.operation).savedIntent
        assertEquals(millis, regular.getLongExtra(AlarmScheduler.EXTRA_TRIGGER, -1))
        AlarmReceiver().onReceive(app, regular)
        assertEquals(millis, shadowOf(app).nextStartedService.getLongExtra("trigger", -1))

        AlarmScheduler.snooze(app)
        val snooze = alarms().map { shadowOf(it.operation).savedIntent }.single { it.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE, false) }
        assertEquals(0L, snooze.getLongExtra(AlarmScheduler.EXTRA_TRIGGER, -1))
    }

    @Test fun A233_theRingingAlarmPlaysThePreparedFilesAtOnce() {
        val s = settings.copy(musicSeconds = 0)
        runBlocking {
            app.settingsRepository().save(s)
            WakePreparer(PreparedWakeStore.of(app.cacheDir), { FakeSpeech(it) }, { _, _ -> content }).prepare(trigger, s)
        }
        val service = Robolectric.buildService(
            RadioService::class.java,
            Intent().setAction(RadioService.ACTION_START_WAKE).putExtra("trigger", millis),
        ).create().startCommand(0, 1).get()
        val player = service.session!!.player
        repeat(200) {
            if (player.mediaItemCount < WakePlaylist.WAKE_ORDER.size) {
                Thread.sleep(10)
                shadowOf(Looper.getMainLooper()).idle()
            }
        }
        val items = (0 until service.session!!.player.mediaItemCount).map { service.session!!.player.getMediaItemAt(it) }
        assertEquals(WakePlaylist.WAKE_ORDER, items.map { it.mediaId })
        assertTrue(items.all { it.localConfiguration!!.uri.path!!.contains("prepared/wake-$millis/") })
        service.onStartCommand(Intent().setAction(RadioService.ACTION_STOP), 0, 2)
    }
}
