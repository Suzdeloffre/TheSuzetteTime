package com.example.thesuzettetime.radio

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.alarm.EnvelopeNotification
import com.example.thesuzettetime.settings.settingsRepository
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy

/** A player of the speaker held in memory; [calls] records the commands sent. */
private class FakeSpeaker(var state: SpeakerState = SpeakerState("arret", "", 0.0, true)) : SpeakerApi {
    val calls = mutableListOf<String>()
    var failure: IOException? = null

    private fun call(name: String) {
        calls += name
        failure?.let { throw it }
    }

    override fun state(): SpeakerState {
        call("etat")
        return state
    }

    override fun play(at: RadioPosition?): SpeakerState {
        call("lecture" + (at?.let { " ${it.title} ${it.seconds}" } ?: ""))
        state = SpeakerState("lecture", at?.title ?: "Intro", at?.seconds ?: 0.0, true)
        return state
    }

    override fun pause(): SpeakerState {
        call("pause")
        state = state.copy(state = "pause")
        return state
    }

    override fun stop(): RadioPosition? {
        call("arret")
        val resume = state.position
        state = SpeakerState("arret", "", 0.0, true)
        return resume
    }
}

private class FakeLocal(override var playing: Boolean = false, override var loaded: Boolean = playing) : LocalRadio {
    var at: RadioPosition? = RadioPosition("Météo", 12.5)
    val calls = mutableListOf<String>()
    override fun position() = at
    override fun start(at: RadioPosition?) {
        calls += "start" + (at?.let { " ${it.title} ${it.seconds}" } ?: "")
        playing = true
        loaded = true
    }
    override fun toggle() {
        calls += "toggle"
        playing = !playing
    }
    override fun silence() {
        calls += "silence"
        playing = false
        loaded = false
    }
}

private fun router(speaker: SpeakerApi?, default: RadioOutput) =
    OutputRouter({ speaker }, { default }, Dispatchers.Unconfined)

class OutputRouterTest {
    @Test fun A300_defaultOutputFollowsTheHomeWifi() {
        val set = Settings(speakerToken = "t", homeSsid = "Maison")
        assertEquals(RadioOutput.SPEAKER, defaultOutput(set, "Maison"))
        assertEquals(RadioOutput.PHONE, defaultOutput(set, "Gare"))
        assertEquals(RadioOutput.PHONE, defaultOutput(set, null)) // no Wi-Fi or no permission
        assertEquals(RadioOutput.PHONE, defaultOutput(set.copy(homeSsid = null), null))
        assertEquals(RadioOutput.PHONE, defaultOutput(set.copy(speakerToken = ""), "Maison"))
        assertEquals(RadioOutput.SPEAKER, defaultOutput(set.copy(awayOutput = RadioOutput.SPEAKER), "Gare"))
        assertNull(HomeNetwork.clean("<unknown ssid>"))
        assertEquals("Maison", HomeNetwork.clean("\"Maison\""))
    }

    @Test fun A303_gargouilleStartsOnTheDefaultOutput() = runBlocking {
        val speaker = FakeSpeaker()
        val local = FakeLocal()
        router(speaker, RadioOutput.SPEAKER).owl(local)
        assertEquals(listOf("etat", "lecture"), speaker.calls)
        assertEquals(listOf("silence"), local.calls)

        val away = FakeSpeaker()
        val phone = FakeLocal()
        router(away, RadioOutput.PHONE).owl(phone)
        assertEquals(listOf("start"), phone.calls)
        assertTrue(away.calls.isEmpty())
    }

    @Test fun A304_owlPausesAndResumesTheSpeaker() = runBlocking {
        val speaker = FakeSpeaker()
        val local = FakeLocal()
        val router = router(speaker, RadioOutput.SPEAKER)
        router.owl(local)
        assertTrue(router.state.value.speaker!!.playing)
        router.owl(local)
        assertEquals("pause", router.state.value.speaker!!.state)
        router.owl(local)
        assertEquals(listOf("etat", "lecture", "etat", "pause", "etat", "lecture"), speaker.calls)
        assertTrue(local.calls.none { it.startsWith("start") })
    }

    @Test fun A305_movingToTheSpeakerKeepsSectionAndSecond() = runBlocking {
        val speaker = FakeSpeaker()
        val local = FakeLocal(playing = true)
        val router = router(speaker, RadioOutput.PHONE)
        router.switchTo(RadioOutput.SPEAKER, local)
        assertEquals(listOf("lecture Météo 12.5"), speaker.calls)
        assertEquals(listOf("silence"), local.calls)
        assertEquals(RadioOutput.SPEAKER, router.state.value.output(local.playing))
    }

    @Test fun A306_movingToThePhoneResumesWhereTheSpeakerWas() = runBlocking {
        val speaker = FakeSpeaker(SpeakerState("lecture", "En bref", 42.0, true))
        val local = FakeLocal()
        val router = router(speaker, RadioOutput.SPEAKER)
        router.refresh(false)
        router.switchTo(RadioOutput.PHONE, local)
        assertEquals(listOf("etat", "arret"), speaker.calls)
        assertEquals(listOf("start En bref 42.0"), local.calls)
        assertEquals(RadioOutput.PHONE, router.state.value.output(local.playing))
    }

    @Test fun A307_changingOutputWhilePausedKeepsThePlaceForTheNextStart() = runBlocking {
        val speaker = FakeSpeaker()
        val local = FakeLocal(playing = false, loaded = true)
        val router = router(speaker, RadioOutput.PHONE)
        router.switchTo(RadioOutput.SPEAKER, local)
        assertTrue(speaker.calls.isEmpty()) // no sound on a mere change
        router.owl(local)
        assertEquals(listOf("etat", "lecture Météo 12.5"), speaker.calls)
    }

    @Test fun A308_speakerOffNeverPlaysOnThePhoneByItself() = runBlocking {
        val speaker = FakeSpeaker().apply { failure = SpeakerOffException() }
        val local = FakeLocal()
        val router = router(speaker, RadioOutput.SPEAKER)
        router.owl(local)
        assertTrue(local.calls.isEmpty())
        assertEquals(OutputRouter.OFF, router.state.value.problem)
        router.playHere(local)
        assertEquals(listOf("start"), local.calls)
        assertNull(router.state.value.problem)
    }

    @Test fun A308_enceinteFalseRaisesTheMessageAndPlayHereResumesThere() = runBlocking {
        val speaker = FakeSpeaker(SpeakerState("pause", "En bref", 42.0, speakerOn = false))
        val local = FakeLocal()
        val router = router(speaker, RadioOutput.SPEAKER)
        router.refresh(false)
        assertEquals(OutputRouter.OFF, router.state.value.problem)
        assertTrue(local.calls.isEmpty())
        router.playHere(local)
        assertEquals(listOf("start En bref 42.0"), local.calls)
    }

    @Test fun A309_unreachablePlayerIsSaidAndNothingPlaysElsewhere() = runBlocking {
        val speaker = FakeSpeaker().apply { failure = IOException("down") }
        val local = FakeLocal(playing = true)
        val router = router(speaker, RadioOutput.PHONE)
        router.switchTo(RadioOutput.SPEAKER, local)
        assertTrue(local.calls.isEmpty()) // the phone goes on
        assertEquals("Le lecteur de l'enceinte ne répond pas.", router.state.value.problem)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SpeakerClientTest {
    @get:Rule val tmp = TemporaryFolder()

    private val playing = """{"etat":"lecture","rubrique":"Météo","edition":"2026-12-31","enceinte":true,"secondes":12.5}"""

    /** One-shot HTTP server: [answers] served in turn, each request kept as "METHOD path authorization body". */
    private fun serve(vararg answers: Pair<Int, String>, test: (SpeakerClient, List<String>) -> Unit) {
        val requests = mutableListOf<String>()
        val socket = java.net.ServerSocket(0)
        val thread = Thread {
            for ((code, body) in answers) socket.accept().use { s ->
                val input = s.getInputStream()
                val head = StringBuilder()
                while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                val length = Regex("(?i)content-length: (\\d+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0
                val sent = ByteArray(length)
                var read = 0
                while (read < length) read += input.read(sent, read, length - read)
                val auth = Regex("(?i)authorization: (.*)").find(head)?.groupValues?.get(1)?.trim()
                requests += head.lines().first().removeSuffix(" HTTP/1.1") + " | $auth | " + sent.decodeToString()
                val bytes = body.toByteArray()
                s.getOutputStream().write("HTTP/1.1 $code X\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray() + bytes)
            }
        }.apply { isDaemon = true; start() }
        try {
            test(SpeakerClient("http://127.0.0.1:${socket.localPort}/", "secret"), requests)
            thread.join(2000)
        } finally {
            socket.close()
        }
    }

    @Test fun A310_clientSpeaksThePlayersApi() {
        val stopped = """{"etat":"arret","rubrique":"","edition":"","enceinte":true,"secondes":0,"reprise":{"rubrique":"Météo","secondes":14.0}}"""
        serve(200 to playing, 200 to playing, 200 to stopped) { client, requests ->
            assertEquals(SpeakerState("lecture", "Météo", 12.5, true), client.state())
            client.play(RadioPosition("Météo", 12.5))
            assertEquals(RadioPosition("Météo", 14.0), client.stop())
            assertEquals("GET /v1/etat | Bearer secret | ", requests[0])
            assertEquals("POST /v1/lecture | Bearer secret | {\"rubrique\":\"Météo\",\"secondes\":12.5}", requests[1])
            assertEquals("POST /v1/arret | Bearer secret | ", requests[2])
        }
    }

    @Test fun A310_refusalsAreTold() {
        serve(409 to """{"erreur":"enceinte_eteinte"}""", 401 to "{}", 200 to "oups") { client, _ ->
            assertTrue(runCatching { client.play() }.exceptionOrNull() is SpeakerOffException)
            assertTrue(runCatching { client.state() }.exceptionOrNull() is SpeakerTokenException)
            assertTrue(runCatching { client.state() }.exceptionOrNull() is IOException)
        }
    }

    @Test fun A301_speakerSettingsAreStoredWithTheirDefaults() = runBlocking {
        val scope = kotlinx.coroutines.CoroutineScope(Dispatchers.IO + kotlinx.coroutines.SupervisorJob())
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }
        val repo = SettingsRepository(store, "", "")
        val d = repo.current()
        assertEquals("https://lifequest.tail06bb9b.ts.net:8444", d.speakerUrl)
        assertEquals("", d.speakerToken)
        assertEquals(RadioOutput.SPEAKER, d.homeOutput)
        assertEquals(RadioOutput.PHONE, d.awayOutput)
        assertNull(d.homeSsid)
        val changed = d.copy(speakerToken = "jeton", homeOutput = RadioOutput.PHONE, awayOutput = RadioOutput.SPEAKER, homeSsid = "Maison")
        repo.save(changed)
        assertEquals(changed, repo.current())
    }

    @Test fun A315_listenActionPlaysOnThePhoneEvenWhenTheSpeakerIsTheDefault() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking { app.settingsRepository().save(app.settingsRepository().current().copy(speakerToken = "jeton")) }
        val speaker = FakeSpeaker(SpeakerState("lecture", "Intro", 3.0, true))
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        RadioOutputs.override(router(speaker, RadioOutput.SPEAKER))
        try {
            EnvelopeNotification.post(app)
            val notification = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
            val listen = shadowOf(notification.actions.single().actionIntent).savedIntent
            val service = Robolectric.buildService(RadioService::class.java, listen).create().startCommand(0, 1)
            val deadline = System.currentTimeMillis() + 5_000
            while (speaker.calls.none { it == "arret" || it.startsWith("lecture") } && System.currentTimeMillis() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
            // The speaker is stopped, never started: the radio is on the phone.
            assertEquals(listOf("etat", "arret"), speaker.calls)
            service.destroy()
        } finally {
            RadioOutputs.override(null)
            // The settings store outlives the test: leave no speaker behind.
            runBlocking { app.settingsRepository().save(app.settingsRepository().current().copy(speakerToken = "")) }
        }
    }

    @Test fun A311_radioCanStartWhereTheSpeakerWas() {
        var call: List<Any?> = emptyList()
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, m, args ->
            if (m.name == "setMediaItems") call = args.orEmpty().toList()
            when (m.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                else -> null
            }
        } as Player
        val items = listOf(RadioItem("intro", "Intro", "file:///a.ogg", null), RadioItem("meteo", "Météo", "file:///b.ogg", null))
        val scope = kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined)
        RadioLoader(player) { null }.start(scope, items, true, RadioPosition("Météo", 12.5))
        assertEquals(1, call[1])
        assertEquals(12_500L, call[2])
        assertEquals(2, (call[0] as List<*>).filterIsInstance<MediaItem>().size)
        RadioLoader(player) { null }.start(scope, items, true, RadioPosition("Inconnue", 12.5))
        assertEquals(1, call.size) // unknown section: from the beginning
    }
}
