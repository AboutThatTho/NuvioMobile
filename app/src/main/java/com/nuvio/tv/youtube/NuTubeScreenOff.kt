package com.nuvio.tv.youtube

import android.content.Context
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.music.MusicVideoSession
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.PlayerViewModel

/**
 * A phone whose screen turns off while a nuTube video plays: its sound goes on as background sound ([NuTubeBackground]),
 * with Android's own player on the lock screen, while the video's page waits. Back on screen the video goes on from
 * where the sound got to, or the video the sound has moved on to opens. Never on a TV. Main thread.
 */
internal object NuTubeScreenOff {
    /** The player's page on screen; [last] is what it shows, [next] what follows its video. */
    class Page(val player: PlayerViewModel, val musicVideo: Boolean, val next: NuTubeBackground.Following?, val last: () -> NuTubeBackground.Snapshot?)

    /** Where a video goes on from, and whether it plays. */
    data class Place(val positionMs: Long, val plays: Boolean)

    var page: Page? = null
    private var waiting: Page? = null
    private var video: Video? = null

    /** [player]'s page is behind the turned-off screen, so what plays now is its own sound. */
    fun waits(player: PlayerViewModel): Boolean = waiting?.player === player

    /** The page of [player] is gone. */
    fun closed(player: PlayerViewModel) {
        if (page?.player === player) page = null
        if (waits(player)) waiting = null
    }

    /** [player]'s page left the screen. True when that was the screen turning off and its sound goes on. */
    fun goOn(context: Context, player: PlayerViewModel): Boolean {
        val shown = page?.takeIf { it.player === player } ?: return false
        if (!MobileMode.isPhoneDevice(context) || !MobileMode.screenIsOff(context) || !player.uiState.value.isPlaying) return false
        val last = shown.last() ?: return false
        waiting = shown
        if (shown.musicVideo) {
            // Its sound alone is its song, which has its place in Music's queue.
            player.pauseForLifecycle()
            MusicVideoSession.soundOnly()
            return true
        }
        val video = Video(player).also { this.video = it }
        return NuTubeBackground.carryOnBehind(context, last.copy(positionMs = video.positionMs()), video, shown.next)
            .also { if (!it) waiting = null }
    }

    /** [player]'s page is on screen again. */
    fun back(context: Context, player: PlayerViewModel) {
        val shown = waiting?.takeIf { it.player === player } ?: return
        waiting = null
        val stillSounds = video?.letGo() == true
        video = null
        val place = (if (shown.musicVideo) MusicVideoSession.pictureBack() else NuTubeBackground.backToPage(context, player.youtubeVideoId(), stillSounds)) ?: return
        player.onEvent(PlayerEvent.OnSeekTo(place.positionMs))
        if (place.plays) player.onEvent(PlayerEvent.OnSetPlaybackPaused(paused = false))
    }

    /** The waiting page's own player, sounding until the background sound is there. */
    private class Video(private val player: PlayerViewModel) : NuTubeBackground.StillSounding {
        override var on = true
            private set

        override fun positionMs(): Long = (player.exoPlayer?.currentPosition ?: player.playbackTimeline.value.currentPosition).coerceAtLeast(0L)
        override fun sounds(): Boolean = player.exoPlayer?.isPlaying == true
        /** Back on screen, it goes on as it is. True when it still sounded. */
        fun letGo(): Boolean = on.also { on = false }

        override fun close() {
            if (!on) return
            on = false
            player.pauseForLifecycle()
        }
    }
}
