package com.nuvio.tv.ui.screens.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.core.tvlink.WatchedOnTv

/** Lets a phone that is this TV's remote see what the player plays, pause it and skip in it ([TvLinkHost]); what plays leaves the queue. */
@Composable
internal fun TvLinkPlayerHook(viewModel: PlayerViewModel) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel, ui.currentVideoId) { viewModel.leftQueue() }
    DisposableEffect(viewModel) {
        val watched = object : WatchedOnTv {
            override fun state(): TvState {
                val ui = viewModel.uiState.value
                val time = viewModel.playbackTimeline.value
                val show = ui.contentName?.takeIf { it.isNotBlank() && it != ui.title }.orEmpty()
                return TvState(
                    title = ui.title, detail = show, kind = if (time.isLive) TvState.Kind.LIVE else TvState.Kind.VIDEO, playing = ui.isPlaying || ui.isExoBufferingWithPlayIntent,
                    positionMs = time.currentPosition, durationMs = if (time.isLive) 0L else time.duration, canSkip = !time.isLive && time.duration > 0L,
                )
            }
            override fun setPaused(paused: Boolean) = viewModel.setRemotePaused(paused)
            override fun skip(forward: Boolean) = viewModel.onEvent(if (forward) PlayerEvent.OnSeekForward else PlayerEvent.OnSeekBackward)
        }
        TvLinkHost.player = watched
        onDispose { if (TvLinkHost.player === watched) TvLinkHost.player = null }
    }
}
