package com.example.thesuzettetime.radio

import com.example.thesuzettetime.edition.Edition
import com.example.thesuzettetime.edition.Segment

/** One subtitle line, shown from [startMs] (included) to [endMs] (excluded). */
data class SubtitleCue(val startMs: Long, val endMs: Long, val text: String)

/** Pure logic (A-13): which subtitle matches the playback position of a section. */
class SubtitleTrack(cues: List<SubtitleCue>) {
    private val cues = cues.sortedBy { it.startMs }

    /** The text to display at [positionMs], or null in a gap between two lines. */
    fun textAt(positionMs: Long): String? =
        cues.lastOrNull { positionMs >= it.startMs && positionMs < it.endMs }?.text

    val isEmpty: Boolean get() = cues.isEmpty()

    /** All lines, joined: used to read a section aloud when its audio is missing. */
    val fullText: String get() = cues.joinToString(" ") { it.text }

    companion object {
        fun fromSegment(segment: Segment): SubtitleTrack =
            SubtitleTrack(segment.subtitles.map { SubtitleCue((it.startS * 1000).toLong(), (it.endS * 1000).toLong(), it.text) })

        /** Sections read by the phone's voice: the subtitle is the whole text of the section. */
        fun fromText(text: String): SubtitleTrack = SubtitleTrack(listOf(SubtitleCue(0, Long.MAX_VALUE, text)))
    }
}

/** Subtitle tracks of a broadcast, keyed by section id (the media id used by the radio service). */
object SubtitleTracks {
    fun build(edition: Edition, items: List<RadioItem>): Map<String, SubtitleTrack> {
        val segments = edition.radio.segments.associateBy { it.id }
        return items.associate { item ->
            val fromServer = segments[item.id]?.takeIf { it.subtitles.isNotEmpty() }?.let(SubtitleTrack::fromSegment)
            item.id to when {
                fromServer != null -> fromServer
                item.localText != null -> SubtitleTrack.fromText(item.localText)
                else -> SubtitleTrack(emptyList())
            }
        }
    }
}
