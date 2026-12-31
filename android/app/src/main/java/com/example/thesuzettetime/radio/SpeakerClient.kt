package com.example.thesuzettetime.radio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Answer of the speaker's player. [state] is "lecture", "pause" or "arret". */
data class SpeakerState(val state: String, val title: String, val seconds: Double, val speakerOn: Boolean) {
    val playing: Boolean get() = state == "lecture"
    /** Something is on the speaker: playing or paused. */
    val active: Boolean get() = state == "lecture" || state == "pause"
    val position: RadioPosition? get() = if (title.isBlank()) null else RadioPosition(title, seconds)
}

/** HTTP 409 `enceinte_eteinte`: the speaker is switched off. */
class SpeakerOffException : IOException("Enceinte éteinte")

/** The player refused the token. */
class SpeakerTokenException : IOException("Jeton du lecteur refusé")

/** Commands of the speaker's player (enceinte/README.md). Blocking: run them off the main thread. */
interface SpeakerApi {
    fun state(): SpeakerState
    /** Starts or resumes the radio; with [at], starts there. */
    fun play(at: RadioPosition? = null): SpeakerState
    fun pause(): SpeakerState
    /** Stops and returns where it was, or null when nothing was playing. */
    fun stop(): RadioPosition?
}

class SpeakerClient(
    baseUrl: String,
    private val token: String,
    private val connectTimeoutMs: Int = 6_000,
    // The player may have to download the first section before answering.
    private val readTimeoutMs: Int = 40_000,
) : SpeakerApi {
    private val base = baseUrl.trim().trimEnd('/')

    override fun state() = parse(call("GET", "/v1/etat", null))

    override fun play(at: RadioPosition?): SpeakerState {
        val body = at?.let { buildJsonObject { put("rubrique", it.title); put("secondes", it.seconds.coerceIn(0.0, 7200.0)) }.toString() }
        return parse(call("POST", "/v1/lecture", body.orEmpty()))
    }

    override fun pause() = parse(call("POST", "/v1/pause", ""))

    override fun stop(): RadioPosition? {
        val resume = call("POST", "/v1/arret", "")["reprise"] as? JsonObject ?: return null
        val title = resume.text("rubrique")
        return if (title.isBlank()) null else RadioPosition(title, resume.number("secondes"))
    }

    private fun parse(o: JsonObject): SpeakerState {
        val state = o.text("etat")
        if (state.isBlank()) throw IOException("Réponse du lecteur illisible")
        return SpeakerState(state, o.text("rubrique"), o.number("secondes"), (o["enceinte"] as? JsonPrimitive)?.booleanOrNull ?: false)
    }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.number(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull ?: 0.0

    private fun call(method: String, path: String, body: String?): JsonObject {
        val conn = URL(base + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.instanceFollowRedirects = false // the token never follows a redirection
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("User-Agent", "TheSuzetteTime")
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
            }
            when (val code = conn.responseCode) {
                in 200..299 -> {}
                401, 403 -> throw SpeakerTokenException()
                409 -> throw SpeakerOffException()
                else -> throw IOException("Erreur $code du lecteur")
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            return runCatching { Json.parseToJsonElement(text).jsonObject }
                .getOrElse { throw IOException("Réponse du lecteur illisible") }
        } finally {
            conn.disconnect()
        }
    }
}
