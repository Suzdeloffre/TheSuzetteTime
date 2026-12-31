package com.example.thesuzettetime.radio

import com.example.thesuzettetime.edition.DemoEdition
import com.example.thesuzettetime.edition.Edition

/** One section of the broadcast. Either a recorded audio file, or text read by the phone's own voice. */
data class RadioItem(val id: String, val title: String, val audioUri: String?, val localText: String?) {
    val isLocalSpeech: Boolean get() = localText != null
}

/**
 * Pure logic: the broadcast is the `radio.segments` of the edition, in the order of the edition (V1 and V2 ids,
 * and, on Sundays, `horoscope_semaine` just before `cloture`). No id is filtered out.
 */
object RadioPlaylist {

    /**
     * Rank used to insert a section that is rendered late (audio missing, read by the phone's voice).
     * V1 ids and V2/V3 ids never mix in one edition, so a single list is consistent with both.
     */
    private val INSERT_ORDER = listOf(
        "radio_incomplete", "intro", "meteo", "actualites", "dossier_1", "dossier_2", "dossier_3", "en_bref",
        "horoscope", "horoscope_semaine", "cloture",
    )

    fun build(edition: Edition): List<RadioItem> = edition.radio.segments.mapNotNull { remoteItem(it) }

    private fun remoteItem(seg: com.example.thesuzettetime.edition.Segment): RadioItem? =
        if (seg.audio.isNotBlank()) RadioItem(seg.id, seg.title, DemoEdition.audioUri(seg.audio), null)
        else {
            // Contract: empty audio means the server's synthesis failed; read the subtitles with the phone's voice.
            val text = seg.subtitles.joinToString(" ") { it.text }.trim()
            if (text.isEmpty()) null else RadioItem(seg.id, seg.title, null, text)
        }

    /**
     * Where to insert a section that became ready after playback started. [queueIds] are the ids already in the
     * player's queue, [currentIndex] the section being played. The section goes after the last queued section that
     * precedes it in the broadcast order; if playback already went past that place, it goes right after the current
     * section (clearer than skipping it: it is heard next, before the sections that were still to come).
     */
    fun insertPosition(queueIds: List<String>, currentIndex: Int, newId: String): Int {
        if (queueIds.isEmpty()) return 0
        val rank = INSERT_ORDER.indexOf(newId)
        val natural = queueIds.indexOfLast { INSERT_ORDER.indexOf(it) in 0 until rank } + 1
        return maxOf(natural, currentIndex + 1).coerceAtMost(queueIds.size)
    }
}
