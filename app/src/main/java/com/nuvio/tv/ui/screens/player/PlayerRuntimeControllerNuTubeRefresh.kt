package com.nuvio.tv.ui.screens.player

import android.util.Log
import androidx.media3.common.PlaybackException
import com.nuvio.tv.youtube.NuTubeSabr
import com.nuvio.tv.youtube.NuTubeStreamRefresh
import com.nuvio.tv.youtube.YouTubeProgress
import com.nuvio.tv.youtube.YtPlayable
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The YouTube video id when this playback is a nuTube video. */
internal fun PlayerRuntimeController.nuTubeVideoId(): String? =
    contentId?.takeIf { YouTubeProgress.isYouTubeId(it) }?.removePrefix(YouTubeProgress.ID_PREFIX)

/**
 * A nuTube video whose links YouTube refused (HTTP 403) gets new links from another client and
 * continues where it stopped; one whose SABR stream failed, whatever the reason, goes on with plain streams. Any other nuTube error drops the cached links, so opening the
 * video again looks it up anew instead of failing the same way.
 *
 * Returns `true` when a refresh was started and the error must not be shown yet.
 */
internal fun PlayerRuntimeController.tryNuTubeStreamRefresh(
    error: PlaybackException,
    errorMessage: String
): Boolean {
    val videoId = nuTubeVideoId() ?: return false
    if (NuTubeSabr.videoIdOf(currentStreamUrl) != null && error.isFromTheStream()) {
        Log.w(PlayerRuntimeController.TAG, "nuTube $videoId: the SABR stream failed; going on with plain streams", error)
        goOnWithNewLinks(videoId, errorMessage) { NuTubeStreamRefresh.leaveSabr(videoId) }
        return true
    }
    NuTubeStreamRefresh.forget(videoId)
    if (error.findInvalidResponseCodeException()?.responseCode != 403) return false
    if (!NuTubeStreamRefresh.takeAttempt(videoId)) {
        Log.w(PlayerRuntimeController.TAG, "nuTube $videoId refused again; no refresh left")
        return false
    }

    Log.i(PlayerRuntimeController.TAG, "nuTube $videoId got 403 from client=${NuTubeStreamRefresh.clientFor(videoId)}; fetching new links")
    goOnWithNewLinks(videoId, errorMessage) { NuTubeStreamRefresh.refresh(videoId) }
    return true
}

/** The stream couldn't be loaded or read: not a decoder's or the sound output's failure, which other links don't help. */
private fun PlaybackException.isFromTheStream(): Boolean =
    errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_DECODER_INIT_FAILED

/** Plays the links [lookUp] finds from where the video stopped, or shows [errorMessage]. */
private fun PlayerRuntimeController.goOnWithNewLinks(videoId: String, errorMessage: String, lookUp: suspend () -> YtPlayable?) {
    val paused = userPausedManually
    val savedPosition = _exoPlayer?.currentPosition?.takeIf { it > 0L } ?: 0L
    resetErrorRetryState()
    errorRetryJob = scope.launch {
        showRecoveryOverlay()
        releasePlayer(flushPlaybackState = false)
        val fresh = lookUp()
        if (fresh == null) {
            Log.w(PlayerRuntimeController.TAG, "nuTube $videoId: no new links")
            showErrorUnlessSourceFallback(errorMessage.withNuTubeClient(videoId))
            return@launch
        }
        Log.i(PlayerRuntimeController.TAG, "nuTube $videoId: new links from client=${NuTubeStreamRefresh.clientFor(videoId)}")
        // A finished video keeps the same local manifest address; a live one gets a new one.
        currentStreamUrl = fresh.url
        // The links only work with the user agent of the client that asked for them.
        currentHeaders = fresh.headers
        if (savedPosition > 0L && !fresh.isLive) {
            _uiState.update { it.copy(pendingSeekPosition = savedPosition) }
        }
        reinitializeCurrentStream(startPaused = paused)
    }
}

/**
 * Where a nuTube video starts again with new links, or null. The player starts there: started at the beginning, it loaded, decoded and
 * showed that first, then jumped and did it all again, seconds of a still picture.
 */
internal fun PlayerRuntimeController.nuTubeStartPosition(): Long? = nuTubeStartPosition(nuTubeVideoId(), _uiState.value.pendingSeekPosition)

internal fun nuTubeStartPosition(videoId: String?, pendingSeekMs: Long?): Long? = pendingSeekMs?.takeIf { videoId != null && it > 0L }

/** Adds the nuTube client to an error message, so a screenshot of it says which client failed. */
internal fun PlayerRuntimeController.nuTubeErrorMessage(message: String): String =
    nuTubeVideoId()?.let { message.withNuTubeClient(it) } ?: message

private fun String.withNuTubeClient(videoId: String): String =
    NuTubeStreamRefresh.errorDetail(videoId)?.let { "$this\n\n$it" } ?: this
