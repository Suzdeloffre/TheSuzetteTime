package com.example.thesuzettetime.radio

import android.content.Context
import com.example.thesuzettetime.settings.settingsRepository

/** The one router of the application, shared by the radio service and the letter. */
object RadioOutputs {
    private var instance: OutputRouter? = null

    fun router(context: Context): OutputRouter = instance ?: create(context.applicationContext).also { instance = it }

    /** Tests plug in a fake router, or reset it with null. */
    fun override(router: OutputRouter?) {
        instance = router
    }

    private fun create(context: Context) = OutputRouter(
        speaker = {
            val s = context.settingsRepository().current()
            if (s.speakerConfigured) SpeakerClient(s.speakerUrl, s.speakerToken) else null
        },
        defaultOutput = { defaultOutput(context.settingsRepository().current(), HomeNetwork.ssid(context)) },
    )
}
