package com.example.suzettereveil.radio

import com.example.suzettereveil.settings.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** A section whose audio is already made. */
data class PreparedSection(val item: RadioItem, val file: File)

@Serializable private data class ManifestDto(val trigger: Long, val fingerprint: String, val sections: List<SectionDto>)
@Serializable private data class SectionDto(val id: String, val title: String, val text: String, val file: String)

/**
 * The broadcast made in advance, kept in the cache with the alarm time it was made for. It is used only for that
 * very alarm and the same settings; anything else (snooze, test, missing file) is synthesized live.
 */
class PreparedWakeStore(private val dir: File) {
    private val manifest get() = File(dir, "manifest.json")
    private val json = Json { ignoreUnknownKeys = true }

    /** An empty folder for the audio of the alarm at [trigger]; older preparations are dropped. */
    fun newFolder(trigger: Long): File {
        manifest.delete()
        dir.listFiles { f -> f.isDirectory }?.forEach { it.deleteRecursively() }
        return File(dir, "wake-$trigger").also { it.mkdirs() }
    }

    /** Written last, in one move: a preparation cut half-way leaves no manifest. */
    fun save(trigger: Long, settings: Settings, sections: List<PreparedSection>) {
        val dto = ManifestDto(trigger, fingerprint(settings), sections.map {
            SectionDto(it.item.id, it.item.title, it.item.localText, it.file.absolutePath)
        })
        dir.mkdirs()
        val tmp = File(dir, "manifest.tmp")
        tmp.writeText(json.encodeToString(ManifestDto.serializer(), dto))
        tmp.renameTo(manifest)
    }

    /** The sections made for this alarm, in order, or null. */
    fun find(trigger: Long, settings: Settings): List<PreparedSection>? = runCatching {
        if (trigger <= 0 || !manifest.exists()) return null
        val dto = json.decodeFromString(ManifestDto.serializer(), manifest.readText())
        if (dto.trigger != trigger || dto.fingerprint != fingerprint(settings)) return null
        dto.sections.map { PreparedSection(RadioItem(it.id, it.title, it.text), File(it.file)) }
            .takeIf { l -> l.isNotEmpty() && l.all { it.file.length() > 0 } }
    }.getOrNull()

    /** What changes the sound or the words of the broadcast. */
    private fun fingerprint(s: Settings): String = listOf(
        s.musicSeconds, s.speechRate, s.weatherPlace, s.weatherLatitude, s.weatherLongitude,
        s.lifequestUrl, s.deviceToken.hashCode(),
    ).joinToString("|")

    companion object {
        fun of(cacheDir: File) = PreparedWakeStore(File(cacheDir, "prepared"))
    }
}
