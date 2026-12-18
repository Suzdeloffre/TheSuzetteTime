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
 */
class WakeRadioLoader(
    private val player: Player,
    private val render: suspend (RadioItem) -> Uri?,
) {
    fun start(scope: CoroutineScope, first: RadioItem, rest: suspend () -> List<RadioItem>): Job = scope.launch {
        add(first)
        for (item in rest()) add(item)
    }

    private suspend fun add(item: RadioItem) {
        val uri = try { render(item) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null } ?: return
        val media = MediaItem.Builder().setUri(uri).setMediaId(item.id)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build()).build()
        if (player.mediaItemCount == 0) RadioController(player).load(listOf(media), autoPlay = true)
        else player.addMediaItem(media)
    }
}
