package com.nuvio.tv.ui.screens.player

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.core.tvlink.MovedVideo
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.core.tvlink.WatchedOnTv
import com.nuvio.tv.youtube.NuTubeBackground
import com.nuvio.tv.youtube.YouTubeProgress
import kotlinx.coroutines.flow.first

/**
 * Lets a phone that is this TV's remote see what the player plays, pause it and skip in it ([TvLinkHost]); what plays leaves the queue.
 * [args] (what the player was opened with) and [onLeave] let the video move to the other screen.
 */
@Composable
internal fun TvLinkPlayerHook(viewModel: PlayerViewModel, args: Bundle? = null, onLeave: () -> Unit = {}) {
    val context = LocalContext.current
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel, ui.currentVideoId) { viewModel.leftQueue() }
    LaunchedEffect(viewModel) {
        viewModel.playbackTimeline.first { it.duration > 0L && it.currentPosition > 0L }
        MovedVideo.arrived()
    }
    val leaves by rememberUpdatedState(onLeave)
    DisposableEffect(viewModel) {
        val film = PlayerFilmForPhone(context.applicationContext)
        val watched = object : WatchedOnTv {
            override fun state(): TvState {
                val ui = viewModel.uiState.value
                val time = viewModel.playbackTimeline.value
                val show = ui.contentName?.takeIf { it.isNotBlank() && it != ui.title }.orEmpty()
                return TvState(
                    title = ui.title, detail = show, kind = if (time.isLive) TvState.Kind.LIVE else TvState.Kind.VIDEO, playing = ui.isPlaying || ui.isExoBufferingWithPlayIntent,
                    positionMs = time.currentPosition, durationMs = if (time.isLive) 0L else time.duration, canSkip = !time.isLive && time.duration > 0L,
                    canSeek = !time.isLive && time.duration > 0L,
                    nuTube = ui.contentId?.takeIf(YouTubeProgress::isYouTubeId)?.removePrefix(YouTubeProgress.ID_PREFIX).orEmpty(),
                    film = if (time.isLive || viewModel.isYouTubePlayback()) null else film.of(ui),
                )
            }
            override fun choose(audio: Boolean, id: String) = viewModel.chooseFromPhone(audio, id)
            override fun setPaused(paused: Boolean) = viewModel.setRemotePaused(paused)
            override fun skip(forward: Boolean) = viewModel.onEvent(if (forward) PlayerEvent.OnSeekForward else PlayerEvent.OnSeekBackward)
            override fun seekTo(positionMs: Long) = viewModel.onEvent(PlayerEvent.OnSeekTo(positionMs))
            override fun partyMedia() = viewModel.controller.currentPartyMedia().takeIf { viewModel.canUseParty && !viewModel.playbackTimeline.value.isLive && !viewModel.isYouTubePlayback() }
            override fun behindParty() = viewModel.uiState.value.partyBehind
            override fun request() = args?.let(viewModel::moveRequest)
            override fun leave() {
                if (viewModel.isYouTubePlayback()) NuTubeBackground.movedAway()
                viewModel.stopAndRelease()
                leaves()
            }
        }
        TvLinkHost.player = watched
        onDispose { if (TvLinkHost.player === watched) TvLinkHost.player = null }
    }
}
