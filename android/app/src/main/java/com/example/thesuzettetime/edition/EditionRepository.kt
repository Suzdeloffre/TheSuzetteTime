package com.example.thesuzettetime.edition

import android.content.Context
import android.net.Uri
import com.example.thesuzettetime.network.ApiClient
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    /** Parent of the temporary folders (one per download) where a new revision of [date] is prepared. */
    fun stagingDir(date: String) = File(root, "$date.new")

    /** A new empty temporary folder, never shared between two downloads. */
    fun newStagingDir(date: String) = File(stagingDir(date), java.util.UUID.randomUUID().toString())

    /**
     * Removes what an interrupted download (process killed) left behind, and puts back an edition set aside
     * during a swap that never ended. Call only while no download is running.
     */
    fun cleanLeftovers() {
        root.listFiles()?.forEach { f ->
            when {
                f.name.endsWith(NEW_SUFFIX) -> f.deleteRecursively()
                f.name.endsWith(OLD_SUFFIX) -> {
                    val target = dir(f.name.removeSuffix(OLD_SUFFIX))
                    if (target.exists() || !f.renameTo(target)) f.deleteRecursively()
                }
            }
        }
    }

    /** Puts the complete [staging] folder in place of the edition of [date]; the old one survives a failure. */
    fun install(date: String, staging: File) {
        val target = dir(date)
        val old = File(root, date + OLD_SUFFIX)
        old.deleteRecursively()
        if (target.exists() && !target.renameTo(old)) throw java.io.IOException("Impossible de ranger l'édition téléchargée")
        if (!staging.renameTo(target)) {
            old.renameTo(target)
            throw java.io.IOException("Impossible de ranger l'édition téléchargée")
        }
        old.deleteRecursively()
        stagingDir(date).delete() // only succeeds when empty
    }

    /** Audio file of a segment whose [audio] is a relative path or a URL, in [base]; null when the path is refused. */
    fun segmentFile(date: String, audio: String, base: File = dir(date)): File? {
        val rel = if (audio.startsWith("http")) "audio/" + Uri.parse(audio).lastPathSegment else audio
        return audioFile(date, rel, base)
    }

    /** True when every section of [e] that has audio has its file, not empty, in [base] (a `.part` never counts). */
    fun isComplete(e: Edition, base: File = dir(e.date)): Boolean = e.radio.segments
        .filter { it.audio.isNotBlank() }
        .all { seg -> segmentFile(e.date, seg.audio, base).let { it != null && it.isFile && it.length() > 0 } }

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
        private const val NEW_SUFFIX = ".new"
        private const val OLD_SUFFIX = ".old"
        private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")

        fun create(context: Context) = EditionStore(
            File(context.cacheDir, "editions"),
            context.getSharedPreferences("edition_status", Context.MODE_PRIVATE),
        )
    }
}

/**
 * Edition of the day: demo edition without server, otherwise the downloaded one (cache), otherwise a fallback
 * edition built from local data (F5).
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
        val local = store.read(date)
        // Missing or incomplete: try to download it before the radio starts.
        if (local == null || !store.isComplete(local)) {
            try {
                download(s)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // An incomplete edition is still played, with a spoken notice (see resolve).
                if (local == null) return@withContext fallback(date, errorMessage(e))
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
        downloadLock.withLock { store.clear() }
        com.example.thesuzettetime.provider.EditionProvider.notifyChanged(context)
        EditionEvents.notifyChanged()
    }

    /**
     * Downloads the latest edition and its audio files into the cache, then prunes old editions.
     * A complete copy of the same date with the same or a higher revision is kept (see [fetchIfNewer]); the edition
     * returned is then the one on the phone. Throws on network or server errors, in which case the previous
     * edition (if any) is left untouched.
     */
    suspend fun download(s: Settings? = null): Edition = withContext(Dispatchers.IO) {
        fetchIfNewer(s ?: settings()).edition
    }

    /**
     * Asks the server for the latest edition of today and keeps it when its `revision` is higher than the one on
     * the phone (the 9:30 update replaces the night edition, F31). Same revision and complete: nothing to do. Network or server
     * error: the edition already on the phone is kept. Returns true when a new edition was stored.
     * Does nothing (false) without a configured server.
     */
    suspend fun refreshToday(): Boolean = withContext(Dispatchers.IO) {
        val set = settings()
        if (set.serverUrl.isBlank()) return@withContext false
        try {
            val result = fetchIfNewer(set)
            result.replaced && result.edition.date == today().toString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    private class FetchResult(val edition: Edition, val replaced: Boolean)

    /** One download at a time in the whole process: the alarm, the workers and the radio all start at once. */
    private suspend fun fetchIfNewer(set: Settings): FetchResult = downloadLock.withLock { fetchLocked(set) }

    private fun fetchLocked(set: Settings): FetchResult {
        require(set.serverUrl.isNotBlank()) { "Aucun serveur configuré" }
        val api = client(set)
        val raw = api.getText("/v1/editions/latest")
        val edition = EditionParser.parse(raw)
        val date = edition.date
        require(date.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) { "Date d'édition invalide" }
        val local = store.read(date)
        // An incomplete copy is not up to date, whatever its revision.
        if (local != null && local.revision >= edition.revision && store.isComplete(local)) return FetchResult(local, false)
        // The new edition is staged next to the old one: a failure leaves the old one untouched.
        store.cleanLeftovers()
        val staging = store.newStagingDir(date)
        try {
            edition.radio.segments.filter { it.audio.isNotBlank() }.forEach { seg -> // blank audio: read by the phone's voice
                val target = store.segmentFile(date, seg.audio, staging)
                    ?: throw java.io.IOException("Chemin audio refusé : ${seg.audio}")
                val source = if (seg.audio.startsWith("http")) seg.audio else "/v1/editions/$date/fichiers/${seg.audio}"
                api.download(source, target)
            }
            if (!store.isComplete(edition, staging)) throw java.io.IOException("Édition incomplète : fichier audio vide ou absent")
            staging.mkdirs()
            File(staging, "edition.json").writeText(raw)
            store.install(date, staging)
        } catch (e: Exception) {
            staging.deleteRecursively()
            store.stagingDir(date).delete()
            throw e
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

    /**
     * Segments whose audio is in the cache point to file:// URIs; the others are dropped (unplayable offline)
     * and a notice, read by the phone's voice, then opens the broadcast.
     */
    private fun resolve(e: Edition): Edition {
        val local = e.radio.segments.mapNotNull { seg ->
            if (seg.audio.isBlank()) return@mapNotNull seg // synthesis failed on the server: subtitles read by the phone
            val f = store.segmentFile(e.date, seg.audio)
            if (f != null && f.isFile && f.length() > 0) seg.copy(audio = Uri.fromFile(f).toString()) else null
        }
        if (store.isComplete(e)) return e.copy(radio = Radio(local))
        val notice = Segment(
            id = INCOMPLETE_ID,
            title = "Radio incomplète",
            audio = "",
            subtitles = listOf(Subtitle(0.0, 0.0, INCOMPLETE_TEXT)),
        )
        return e.copy(radio = Radio(listOf(notice) + local), alerts = e.alerts + "Radio incomplète")
    }

    /** F5: no remote section, last known weather, error message. */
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
        const val INCOMPLETE_ID = "radio_incomplete"
        const val INCOMPLETE_TEXT = "Radio incomplète : certaines rubriques n'ont pas pu être téléchargées."

        private val downloadLock = Mutex()

        fun create(context: Context): EditionRepository {
            val app = context.applicationContext
            return EditionRepository(app, { app.settingsRepository().current() })
        }
    }
}
