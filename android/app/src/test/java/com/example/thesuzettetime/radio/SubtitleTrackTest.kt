package com.example.thesuzettetime.radio

import com.example.thesuzettetime.TestEdition
import com.example.thesuzettetime.edition.Segment
import com.example.thesuzettetime.edition.Subtitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleTrackTest { // A-13
    private val track = SubtitleTrack.fromSegment(
        Segment("intro", "Intro", "a.mp3", 10.0, listOf(Subtitle(0.0, 2.5, "Bonjour."), Subtitle(3.0, 6.0, "Voici le journal.")))
    )

    @Test fun textFollowsPlaybackPosition() {
        assertEquals("Bonjour.", track.textAt(0))
        assertEquals("Bonjour.", track.textAt(2499))
        assertNull(track.textAt(2500)) // gap between two lines
        assertEquals("Voici le journal.", track.textAt(3000))
        assertNull(track.textAt(6000))
        assertNull(track.textAt(-1))
    }

    @Test fun localSectionShowsWholeTextAtAnyPosition() {
        val t = SubtitleTrack.fromText("Voici votre agenda.")
        assertEquals("Voici votre agenda.", t.textAt(0))
        assertEquals("Voici votre agenda.", t.textAt(120_000))
    }

    @Test fun tracksOfABroadcastAreKeyedBySectionId() {
        val edition = TestEdition.sample()
        val items = RadioPlaylist.build(edition, emptyList(), emptyList())
        val tracks = SubtitleTracks.build(edition, items)
        assertEquals(items.map { it.id }.toSet(), tracks.keys)
        assertTrue(tracks.getValue("agenda").textAt(1000)!!.contains("agenda"))
    }

    @Test fun emptyAudioIsReadWithPhoneVoiceFromSubtitles() {
        val base = TestEdition.sample()
        val seg = Segment("intro", "Intro", "", 0.0, listOf(Subtitle(0.0, 1.0, "Bonjour."), Subtitle(1.0, 2.0, "Bienvenue.")))
        val edition = base.copy(radio = base.radio.copy(segments = listOf(seg)))
        val item = RadioPlaylist.build(edition, emptyList(), emptyList()).first { it.id == "intro" }
        assertTrue(item.isLocalSpeech)
        assertEquals("Bonjour. Bienvenue.", item.localText)
    }
}
