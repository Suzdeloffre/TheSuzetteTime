package com.example.thesuzettetime.edition

import android.content.Context
import android.net.Uri
import com.example.thesuzettetime.network.ApiClient
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

/** Where the edition handed to the radio and the letter comes from. */
enum class EditionOrigin { DEMO, CACHE, FALLBACK }

/**
 * An edition ready to be played: audio paths are already resolved to playable URIs
 * (file:// in the cache), so the relative paths of the contract never reach the player.
 */
data class LoadedEdition(val edition: Edition, val origin: EditionOrigin)

/** Injectable source of the edition of the day (RadioService, LetterActivity). */
interface EditionSource {
    /** Edition of the day, downloading it if it is not in the cache yet. May use the network: call off the main thread. */
    suspend fun loadToday(): LoadedEdition

    /** Same as [loadToday] but never touches the network (demo, cache or fallback edition). */
    suspend fun loadLocal(): LoadedEdition

    /** Marks the edition of [date] as read (opening of the letter). */
    fun markRead(date: String)
}

/**
 * Process-wide signal "the local editions changed" (download finished, history cleared).
 * The screens collect [version] and reload the edition, so an open app never keeps showing an older one.
 */
object EditionEvents {
    private val counter = kotlinx.coroutines.flow.MutableStateFlow(0)
    val version: kotlinx.coroutines.flow.StateFlow<Int> = counter
    fun notifyChanged() { counter.value += 1 }
}

/** Replaceable factory, so that tests can inject a fake source. */
object EditionSources {
    @Volatile var factory: (Context) -> EditionSource = { EditionRepository.create(it) }
    fun get(context: Context): EditionSource = factory(context.applicationContext)
}

/** Files of the downloaded editions: `<root>/<date>/edition.json` and the audio next to it. Keeps the 7 latest. */
class EditionStore(private val root: File, private val statusPrefs: android.content.SharedPreferences) {
    private val json = Json { ignoreUnknownKeys = true }

    fun dir(date: String) = File(root, date)

    /** Temporary folder where a new revision of [date] is downloaded before it replaces the kept one. */
    fun stagingDir(date: String) = File(root, "$date.new")

    /** Raw edition (relative paths) saved for [date], or null. */
    fun read(date: String): Edition? {
        val f = File(dir(date), "edition.json")
        return if (f.isFile) runCatching { EditionParser.parse(f.readText()) }.getOrNull() else null
    }

    fun write(date: String, rawJson: String) {
        dir(date).mkdirs()
        File(dir(date), "edition.json").writeText(rawJson)
    }

    /** Audio file for a relative [path] of the edition of [date]. Rejects paths escaping the edition folder. */
    fun audioFile(date: String, path: String, base0: File = dir(date)): File? {
        val base = base0.canonicalFile
        val f = File(base, path).canonicalFile
        return if (f.path.startsWith(base.path + File.separator)) f else null
    }

    fun prune(keep: Int = KEEP_EDITIONS) {
        val dirs = root.listFiles { f -> f.isDirectory && DATE.matches(f.name) }?.sortedByDescending { it.name } ?: return
        dirs.drop(keep).forEach { it.deleteRecursively() }
    }

    /** Deletes every stored edition, the last weather and the "read" mark. */
    fun clear() {
        root.listFiles()?.forEach { it.deleteRecursively() }
        statusPrefs.edit().clear().apply()
    }

    fun saveWeather(w: Weather) {
        root.mkdirs()
        File(root, "last_weather.json").writeText(json.encodeToString(w))
    }

    fun lastWeather(): Weather? {
        val f = File(root, "last_weather.json")
        return if (f.isFile) runCatching { json.decodeFromString<Weather>(f.readText()) }.getOrNull() else null
    }

    fun markRead(date: String) = statusPrefs.edit().putString(KEY_READ, date).apply()
    fun isRead(date: String) = statusPrefs.getString(KEY_READ, null) == date

    companion object {
        const val KEEP_EDITIONS = 7
        private const val KEY_READ = "read_date"
        private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")

        fun create(context: Context) = EditionStore(
            File(context.cacheDir, "editions"),
            context.getSharedPreferences("edition_status", Context.MODE_PRIVATE),
        )
    }
}

/**
 * Edition of the day: demo edition without server, otherwise the downloaded one (cache), otherwise a fallback
 * edition built from local data (F5). Agenda and tasks are not part of it: the playlist adds them on the phone.
 */
class EditionRepository(
    private val context: Context,
    private val settings: suspend () -> Settings,
    private val store: EditionStore = EditionStore.create(context),
    private val today: () -> LocalDate = { LocalDate.now() },
    private val client: (Settings) -> ApiClient = { ApiClient(it.serverUrl, it.apiToken) },
) : EditionSource {

    override suspend fun loadToday(): LoadedEdition = withContext(Dispatchers.IO) {
        val s = settings()
        if (s.serverUrl.isBlank()) return@withContext demo()
        val date = today().toString()
        if (store.read(date) == null) {
            try {
                download(s)
            } catch (e: Exception) {
                return@withContext fallback(date, errorMessage(e))
            }
        }
        cachedOrFallback(date, null)
    }

    override suspend fun loadLocal(): LoadedEdition = withContext(Dispatchers.IO) {
        val s = settings()
        if (s.serverUrl.isBlank()) demo() else cachedOrFallback(today().toString(), null)
    }

    override fun markRead(date: String) {
        store.markRead(date)
        com.example.thesuzettetime.provider.EditionProvider.notifyChanged(context)
    }

    /**
     * Deletes the editions stored on the phone (audio, last weather, "read" mark). Settings are kept.
     * Reports are not stored locally (read from the server on demand), so there is nothing else to delete.
     */
    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        store.clear()
        com.example.thesuzettetime.provider.EditionProvider.notifyChanged(context)
        EditionEvents.notifyChanged()
    }

    /**
     * Downloads the latest edition and its audio files into the cache, then prunes old editions.
     * A copy of the same date with the same or a higher revision is kept (see [fetchIfNewer]); the edition
     * returned is then the one on the phone. Throws on network or server errors, in which case the previous
     * edition (if any) is left untouched.
     */
    suspend fun download(s: Settings? = null): Edition = withContext(Dispatchers.IO) {
        fetchIfNewer(s ?: settings()).edition
    }

    /**
     * Asks the server for the latest edition of today and keeps it when its `revision` is higher than the one on
     * the phone (the 9:30 update replaces the night edition, F31). Same revision: nothing to do. Network or server
     * error: the edition already on the phone is kept. Returns true when a new edition was stored.
     * Does nothing (false) without a configured server.
     */
    suspend fun refreshToday(): Boolean = withContext(Dispatchers.IO) {
        val set = settings()
        if (set.serverUrl.isBlank()) return@withContext false
        try {
            val result = fetchIfNewer(set)
            result.replaced && result.edition.date == today().toString()
        } catch (e: Exception) {
            false
        }
    }

    private class FetchResult(val edition: Edition, val replaced: Boolean)

    private fun fetchIfNewer(set: Settings): FetchResult {
        require(set.serverUrl.isNotBlank()) { "Aucun serveur configuré" }
        val api = client(set)
        val raw = api.getText("/v1/editions/latest")
        val edition = EditionParser.parse(raw)
        val date = edition.date
        require(date.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) { "Date d'édition invalide" }
        val local = store.read(date)
        if (local != null && local.revision >= edition.revision) return FetchResult(local, false)
        // The new edition is staged next to the old one: a failure leaves the old one untouched.
        val staging = store.stagingDir(date)
        staging.deleteRecursively()
        try {
            (edition.radio.segments + edition.wake?.segments.orEmpty()).forEach { seg ->
                val rel = seg.audio.takeUnless { it.startsWith("http") } ?: ("audio/" + Uri.parse(seg.audio).lastPathSegment)
                val target = store.audioFile(date, rel, staging)
                    ?: throw java.io.IOException("Chemin audio refusé : ${seg.audio}")
                val source = if (seg.audio.startsWith("http")) seg.audio else "/v1/editions/$date/fichiers/${seg.audio}"
                api.download(source, target)
            }
            // The edition file is written last: its presence means the audio is complete.
            File(staging, "edition.json").writeText(raw)
        } catch (e: Exception) {
            staging.deleteRecursively()
            throw e
        }
        store.dir(date).deleteRecursively()
        if (!staging.renameTo(store.dir(date))) {
            staging.deleteRecursively()
            throw java.io.IOException("Impossible de ranger l'édition téléchargée")
        }
        edition.weather?.let { store.saveWeather(it) }
        store.prune()
        com.example.thesuzettetime.provider.EditionProvider.notifyChanged(context)
        EditionEvents.notifyChanged()
        return FetchResult(edition, true)
    }

    private fun demo() = LoadedEdition(DemoEdition.load(context), EditionOrigin.DEMO)

    private fun cachedOrFallback(date: String, error: String?): LoadedEdition {
        val cached = store.read(date) ?: return fallback(date, error ?: "Édition du jour indisponible")
        return LoadedEdition(resolve(cached), EditionOrigin.CACHE)
    }

    /** Segments whose audio is in the cache point to file:// URIs; the others are dropped (unplayable offline). */
    private fun resolve(e: Edition): Edition {
        fun local(segments: List<Segment>) = segments.mapNotNull { seg ->
            val rel = if (seg.audio.startsWith("http")) "audio/" + Uri.parse(seg.audio).lastPathSegment else seg.audio
            val f = store.audioFile(e.date, rel)
            if (f != null && f.isFile && f.length() > 0) seg.copy(audio = Uri.fromFile(f).toString()) else null
        }
        return e.copy(radio = Radio(local(e.radio.segments)), wake = e.wake?.let { Radio(local(it.segments)) })
    }

    /** F5: no remote section, last known weather, error message; the playlist adds agenda and tasks. */
    private fun fallback(date: String, error: String): LoadedEdition = LoadedEdition(
        Edition(
            schemaVersion = 1,
            date = date,
            generatedAt = "",
            fallback = true,
            weather = store.lastWeather(),
            alerts = listOf("Édition de secours : $error"),
        ),
        EditionOrigin.FALLBACK,
    )

    private fun errorMessage(e: Exception): String = when (e) {
        is com.example.thesuzettetime.network.UnauthorizedException -> "jeton refusé par le serveur"
        is com.example.thesuzettetime.network.NotFoundException -> "pas encore d'édition sur le serveur"
        else -> "serveur injoignable"
    }

    companion object {
        fun create(context: Context): EditionRepository {
            val app = context.applicationContext
            return EditionRepository(app, { app.settingsRepository().current() })
        }
    }
}
