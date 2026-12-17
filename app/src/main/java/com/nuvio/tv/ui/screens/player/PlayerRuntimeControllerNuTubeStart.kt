package com.nuvio.tv.ui.screens.player

import android.util.Log
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import com.nuvio.tv.R
import com.nuvio.tv.youtube.NuTubeStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Plays a nuTube video the player was opened for before its stream was found ([NuTubeStart]): waits for the
 * lookup under the loading spinner, then starts it as any other stream.
 */
internal fun PlayerRuntimeController.startNuTubePlayback(videoId: String) {
    _uiState.update { it.copy(showLoadingOverlay = true, showControls = false) }
    scope.launch {
        val result = NuTubeStart.await(videoId)
        val playable = result?.getOrNull()
        if (playable == null) {
            val reason = result?.exceptionOrNull()?.message
            Log.w(PlayerRuntimeController.TAG, "nuTube $videoId: no stream ($reason)")
            _uiState.update {
                it.copy(error = reason ?: context.getString(R.string.onetube_play_failed), showLoadingOverlay = false)
            }
            return@launch
        }
        currentStreamMimeType = PlayerMediaSourceFactory.inferMimeType(
            url = playable.url,
            filename = currentFilename,
            responseHeaders = currentStreamResponseHeaders
        )
        preparePlaybackBeforeStart(
            url = playable.url,
            headers = playable.headers,
            loadSavedProgress = !navigationArgs.startFromBeginning
        )
    }
}

/**
 * nuTube's buffer: YouTube's adaptive streams start after a short buffer, as YouTube's own apps do, rather than the
 * general player's larger one meant for big single-file streams.
 */
internal fun PlayerRuntimeController.nuTubeLoadControl(): LoadControl {
    effectiveBackBufferDurationMs = 1_500
    currentBitrateAwareLoadControl = null
    return DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
            DefaultLoadControl.DEFAULT_MAX_BUFFER_MS,
            com.nuvio.tv.youtube.OneTubeStartupBufferPolicy.MAX_INITIAL_BUFFER_MS,
            DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
        )
        .setBackBuffer(1_500, /* retainBackBufferFromKeyframe = */ true)
        .build()
}
