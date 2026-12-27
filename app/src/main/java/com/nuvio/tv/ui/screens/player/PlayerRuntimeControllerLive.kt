package com.nuvio.tv.ui.screens.player

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.nuvio.tv.livetv.record.RecordingResume

/** A recording still being made looks live to the player, but skipping back and forward stay on. Not RecordingResume.isRecording: that counts nuTube in, and its live streams are live. */
internal val PlayerRuntimeController.isGrowingRecording: Boolean
    get() = contentType.equals(RecordingResume.CONTENT_TYPE, ignoreCase = true)

/** Where "now" is in a live stream's window, in ms; 0 when it isn't live or the player can't say (mpv). */
internal fun Player.liveEdgeMs(): Long {
    if (!isCurrentMediaItemLive || currentTimeline.isEmpty) return 0L
    val edge = currentTimeline.getWindow(currentMediaItemIndex, Timeline.Window()).defaultPositionMs
    return if (edge == C.TIME_UNSET) 0L else edge.coerceAtLeast(0L)
}

/** Live, and it can't be moved in: only a nuTube stream that keeps enough of itself can. */
internal fun PlayerRuntimeController.liveBlocksSeek(): Boolean =
    _playbackTimeline.value.let { it.isLive && !(isYouTubeLive && it.canGoBack) }

/** The furthest a seek goes: the end, or "now" on a live stream. */
internal fun PlayerRuntimeController.furthestSeekMs(): Long =
    _playbackTimeline.value.takeIf { it.isLive }?.liveEdgeMs?.takeIf { it > 0L }
        ?: currentPlaybackDurationMs().takeIf { it > 0L || (it == 0L && !_playbackTimeline.value.isLive) }
        ?: Long.MAX_VALUE

/** Back to what is on now, playing. */
internal fun PlayerRuntimeController.goLive() {
    val player = _exoPlayer ?: return
    if (!_playbackTimeline.value.isLive || isPartyControlLocked) return
    pendingPreviewSeekPosition = null
    userPausedManually = false
    cancelPauseOverlay()
    player.seekToDefaultPosition()
    player.play()
    updatePlaybackTimeline(currentPosition = player.currentPosition)
    showControlsTemporarily()
}

/** Paused for longer than a nuTube stream keeps: it goes on from now, with the same player. True when that was the error. */
internal fun PlayerRuntimeController.resumeAtLiveEdge(player: Player, error: PlaybackException): Boolean {
    if (error.errorCode != PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW || !isYouTubeLive) return false
    player.seekToDefaultPosition()
    player.prepare()
    return true
}
