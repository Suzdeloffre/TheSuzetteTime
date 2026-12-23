package com.example.suzettereveil.radio

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Reads the broadcast section by section: each text is rendered to audio, the first one starts the player at once,
 * the next ones are appended to its queue as soon as they are ready. A section whose rendering fails or throws is
 * left out; the broadcast goes on. [rest] is called once the greeting is being read (it may wait for the network).
 * The first rendered section always REPLACES whatever the player still holds: after the alarm sound, the stopped
 * ringtone is still in the queue, and appending to it meant the voice never played (bug of 18/12/2026, A-218).
 */
class WakeRadioLoader(
    private val player: Player,
    private val render: suspend (RadioItem) -> Uri?,
) {
    fun start(scope: CoroutineScope, first: RadioItem, rest: suspend () -> List<RadioItem>): Job = scope.launch {
        add(first)
        for (item in rest()) add(item)
    }

    private var loaded = false

    private suspend fun add(item: RadioItem) {
        val uri = try { render(item) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null } ?: return
        val media = MediaItem.Builder().setUri(uri).setMediaId(item.id)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build()).build()
        if (!loaded) { RadioController(player).load(listOf(media), autoPlay = true); loaded = true }
        else {
            // If the queue ran out while this section was being made, appending alone would not resume it.
            val ended = player.playbackState == Player.STATE_ENDED
            player.addMediaItem(media)
            if (ended) player.seekTo(player.mediaItemCount - 1, 0L)
        }
    }
}
