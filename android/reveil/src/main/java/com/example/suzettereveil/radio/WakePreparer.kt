package com.example.suzettereveil.radio

import com.example.suzettereveil.settings.Settings
import java.io.File
import java.time.ZonedDateTime
import kotlin.coroutines.cancellation.CancellationException

/** Collects the data and synthesizes the whole broadcast of one alarm, ahead of time. */
class WakePreparer(
    private val store: PreparedWakeStore,
    private val speechFor: (File) -> SpeechRenderer,
    private val content: suspend (Settings, ZonedDateTime) -> WakeContent,
) {
    /**
     * True when every section is ready in the store. With [requireWeather], gives up before synthesizing when the
     * forecast could not be read, so that the caller can try again. Never throws, except on cancellation.
     */
    suspend fun prepare(trigger: ZonedDateTime, settings: Settings, requireWeather: Boolean = false): Boolean {
        val triggerMillis = trigger.toInstant().toEpochMilli()
        if (store.find(triggerMillis, settings) != null) return true
        var speech: SpeechRenderer? = null
        return try {
            // The greeting is heard when the music ends: that is the time it announces.
            val voiceTime = trigger.plusSeconds(settings.musicSeconds.toLong())
            val data = content(settings, trigger)
            if (requireWeather && data.forecast == null) return false
            val items = WakePlaylist.all(data, settings, voiceTime.toLocalDate(), voiceTime.toLocalTime(), trigger.zone)
            val folder = store.newFolder(triggerMillis)
            val engine = speechFor(folder).also { speech = it }
            val sections = items.map { PreparedSection(it, engine.synthesize(it.id, it.localText) ?: return false) }
            store.save(triggerMillis, settings, sections)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        } finally {
            speech?.shutdown()
        }
    }
}
