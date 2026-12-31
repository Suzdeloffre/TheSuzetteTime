package com.example.thesuzettetime.radio

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player

/**
 * Radio commands on top of a Media3 [Player] (ExoPlayer inside the service, MediaController in the UI).
 * One media item per section, so "next section" is simply "next item".
 */
class RadioController(private val player: Player) {

    /** True when playback is running or about to (play requested). */
    val isPlaying: Boolean get() = player.playWhenReady
    val speed: Float get() = player.playbackParameters.speed
    val currentIndex: Int get() = player.currentMediaItemIndex
    val currentTitle: String? get() = player.currentMediaItem?.mediaMetadata?.title?.toString()

    fun load(items: List<MediaItem>, autoPlay: Boolean, startIndex: Int = 0, startMs: Long = 0) {
        if (startIndex == 0 && startMs == 0L) player.setMediaItems(items) else player.setMediaItems(items, startIndex, startMs)
        player.prepare()
        player.playWhenReady = autoPlay
    }

    fun pause() = player.pause()
    fun resume() = player.play()
    fun toggle() = if (player.playWhenReady) pause() else resume()

    /** Jumps to the start of the next section; does nothing on the last one. */
    fun next() {
        if (player.hasNextMediaItem()) player.seekToNextMediaItem()
    }

    fun setSpeed(speed: Float) {
        player.playbackParameters = PlaybackParameters(speed)
    }
}
