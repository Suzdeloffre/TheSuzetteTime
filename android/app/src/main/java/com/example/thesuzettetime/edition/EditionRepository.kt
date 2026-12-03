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
    fun audioFile(date: String, path: String): File? {
        val base = dir(date).canonicalFile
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
     * Throws on network or server errors; a failed audio download leaves no edition.json, so nothing half-done is used.
     */
    suspend fun download(s: Settings? = null): Edition = withContext(Dispatchers.IO) {
        val set = s ?: settings()
        require(set.serverUrl.isNotBlank()) { "Aucun serveur configuré" }
        val api = client(set)
        val raw = api.getText("/v1/editions/latest")
        val edition = EditionParser.parse(raw)
        val date = edition.date
        require(date.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) { "Date d'édition invalide" }
        // A regenerated edition of the same day replaces the old files (same names, new audio).
        val previous = File(store.dir(date), "edition.json")
        if (previous.isFile && previous.readText() != raw) store.dir(date).deleteRecursively()
        edition.radio.segments.forEach { seg ->
            val target = store.audioFile(date, seg.audio.takeUnless { it.startsWith("http") } ?: ("audio/" + Uri.parse(seg.audio).lastPathSegment))
                ?: throw java.io.IOException("Chemin audio refusé : ${seg.audio}")
            if (!target.isFile || target.length() == 0L) {
                val source = if (seg.audio.startsWith("http")) seg.audio else "/v1/editions/$date/fichiers/${seg.audio}"
                api.download(source, target)
            }
        }
        // The edition file is written last: its presence means the audio is complete.
        store.write(date, raw)
        edition.weather?.let { store.saveWeather(it) }
        store.prune()
        com.example.thesuzettetime.provider.EditionProvider.notifyChanged(context)
        EditionEvents.notifyChanged()
        edition
    }

    private fun demo() = LoadedEdition(DemoEdition.load(context), EditionOrigin.DEMO)

    private fun cachedOrFallback(date: String, error: String?): LoadedEdition {
        val cached = store.read(date) ?: return fallback(date, error ?: "Édition du jour indisponible")
        return LoadedEdition(resolve(cached), EditionOrigin.CACHE)
    }

    /** Segments whose audio is in the cache point to file:// URIs; the others are dropped (unplayable offline). */
    private fun resolve(e: Edition): Edition {
        val segments = e.radio.segments.mapNotNull { seg ->
            val rel = if (seg.audio.startsWith("http")) "audio/" + Uri.parse(seg.audio).lastPathSegment else seg.audio
            val f = store.audioFile(e.date, rel)
            if (f != null && f.isFile && f.length() > 0) seg.copy(audio = Uri.fromFile(f).toString()) else null
        }
        return e.copy(radio = Radio(segments))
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
