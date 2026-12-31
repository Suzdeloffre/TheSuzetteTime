package com.example.thesuzettetime.radio

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Starts the radio with the sections that are ready (server audio), then renders the locally spoken ones
 * (agenda, tasks) one after the other in the background and inserts each at its place in the player's queue.
 * A section whose rendering fails or throws is simply left out; the radio goes on.
 */
class RadioLoader(
    private val player: Player,
    private val render: suspend (RadioItem) -> Uri?,
) {
    /**
     * Loads the ready sections right now (before returning); the returned job renders and inserts the others.
     * With [at] (the radio comes from the speaker), starts there; an unknown section starts from the beginning.
     */
    fun start(scope: CoroutineScope, items: List<RadioItem>, autoPlay: Boolean, at: RadioPosition? = null): Job {
        val (local, ready) = items.partition { it.isLocalSpeech }
        val queue = ready.mapNotNull { item -> item.audioUri?.let { mediaItem(item, Uri.parse(it)) } }
        val index = queue.indexOfFirst { it.mediaMetadata.title?.toString() == at?.title }
        val startMs = if (at != null && index >= 0) (at.seconds * 1000).toLong() else 0L
        RadioController(player).load(queue, autoPlay, index.coerceAtLeast(0), startMs)
        return scope.launch {
            for (item in local) {
                val uri = try { render(item) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
                    ?: continue
                val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
                val at = RadioPlaylist.insertPosition(ids, player.currentMediaItemIndex, item.id)
                player.addMediaItem(at, mediaItem(item, uri))
            }
        }
    }

    private fun mediaItem(item: RadioItem, uri: Uri) =
        MediaItem.Builder().setUri(uri).setMediaId(item.id)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build()).build()
}
