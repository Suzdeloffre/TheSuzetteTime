package com.example.thesuzettetime.horoscope

import android.content.Context
import com.example.thesuzettetime.network.ApiClient
import com.example.thesuzettetime.network.NotFoundException
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What the "Horoscope" tab shows. */
sealed interface HoroscopeResult {
    /** [audioUri] is a file:// URI of the downloaded audio (null when none); [offline] when the server could not be reached. */
    data class Loaded(val horoscope: WeeklyHoroscope, val audioUri: String?, val offline: Boolean) : HoroscopeResult

    /** The server has no weekly horoscope yet (404, no cached copy). */
    data object NotYet : HoroscopeResult

    data class Unavailable(val message: String) : HoroscopeResult
}

/** Injectable source of the weekly horoscope (the tab, tests). */
interface HoroscopeSource {
    /** Latest horoscope: the server's, otherwise the copy kept on the phone. May use the network: call off the main thread. */
    suspend fun load(): HoroscopeResult
}

/** Replaceable factory, so that tests can inject a fake source. */
object HoroscopeSources {
    @Volatile var factory: (Context) -> HoroscopeSource = { HoroscopeRepository.create(it) }
    fun get(context: Context): HoroscopeSource = factory(context.applicationContext)
}

/**
 * Downloads `GET /v1/horoscope/latest` with the same client and token as the editions, and keeps the last week
 * (JSON and audio) in [root] so that the tab works offline. The audio is fetched from
 * `/v1/editions/{week_start}/fichiers/{audio}` (or the absolute URL given in `audio`).
 */
class HoroscopeRepository(
    private val settings: suspend () -> Settings,
    private val root: File,
    private val client: (Settings) -> ApiClient = { ApiClient(it.serverUrl, it.apiToken) },
) : HoroscopeSource {

    override suspend fun load(): HoroscopeResult = withContext(Dispatchers.IO) {
        val s = settings()
        val cached = readCache()
        if (s.serverUrl.isBlank()) {
            return@withContext cached?.let { loaded(it, offline = true) } ?: HoroscopeResult.Unavailable("Aucun serveur configuré.")
        }
        try {
            val api = client(s)
            val raw = api.getText("/v1/horoscope/latest")
            val horoscope = HoroscopeParser.parse(raw)
            require(WEEK.matches(horoscope.weekStart)) { "Semaine invalide" }
            store(horoscope.weekStart, raw)
            runCatching { downloadAudio(api, horoscope) } // the text is useful without the audio
            loaded(horoscope, offline = false)
        } catch (e: NotFoundException) {
            cached?.let { loaded(it, offline = false) } ?: HoroscopeResult.NotYet
        } catch (e: Exception) {
            cached?.let { loaded(it, offline = true) } ?: HoroscopeResult.Unavailable("Chronique indisponible : serveur injoignable.")
        }
    }

    private fun loaded(h: WeeklyHoroscope, offline: Boolean): HoroscopeResult.Loaded =
        HoroscopeResult.Loaded(h, audioFile(h)?.takeIf { it.isFile && it.length() > 0 }?.let { android.net.Uri.fromFile(it).toString() }, offline)

    private fun readCache(): WeeklyHoroscope? {
        val f = File(root, LATEST)
        return if (f.isFile) runCatching { HoroscopeParser.parse(f.readText()) }.getOrNull()?.takeIf { WEEK.matches(it.weekStart) } else null
    }

    /** Keeps only the latest week: its JSON, and (after [downloadAudio]) its audio folder. */
    private fun store(weekStart: String, raw: String) {
        root.mkdirs()
        root.listFiles { f -> f.isDirectory && f.name != weekStart }?.forEach { it.deleteRecursively() }
        File(root, LATEST).writeText(raw)
    }

    private fun audioName(h: WeeklyHoroscope): String? =
        h.audio?.audio?.takeIf { it.isNotBlank() }?.substringBefore('?')?.substringAfterLast('/')?.takeIf { it.isNotBlank() && it != ".." && it != "." }

    private fun audioFile(h: WeeklyHoroscope): File? = audioName(h)?.let { File(File(root, h.weekStart), it) }

    private fun downloadAudio(api: ApiClient, h: WeeklyHoroscope) {
        val target = audioFile(h) ?: return
        if (target.isFile && target.length() > 0) return
        val path = h.audio!!.audio
        api.download(if (path.startsWith("http")) path else "/v1/editions/${h.weekStart}/fichiers/$path", target)
    }

    companion object {
        private const val LATEST = "latest.json"
        private val WEEK = Regex("\\d{4}-\\d{2}-\\d{2}")

        fun create(context: Context): HoroscopeRepository {
            val app = context.applicationContext
            return HoroscopeRepository({ app.settingsRepository().current() }, File(app.filesDir, "horoscope"))
        }
    }
}
