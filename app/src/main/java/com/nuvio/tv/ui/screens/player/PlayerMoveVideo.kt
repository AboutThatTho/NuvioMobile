package com.nuvio.tv.ui.screens.player

import android.os.Bundle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.MovedVideo
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.mobile.PlayOnTv
import com.nuvio.tv.mobile.VideoToTv
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.music.MusicVideoSession

/** What plays, as the other screen is asked to go on with it; null for what only this device has. [args]: what the player was opened with. */
internal fun PlayerViewModel.moveRequest(args: Bundle): PlayOnTvRequest? {
    val ui = uiState.value
    val time = playbackTimeline.value
    if (MusicVideoSession.owns(youtubeVideoId())) return null // It belongs to Music's queue
    val opened = PlayOnTv.requestOf(args) ?: return null
    val now = if (opened.kind != PlayOnTvRequest.Kind.TITLE) opened else opened.copy(
        // The player goes on to the next episode by itself.
        videoId = ui.currentVideoId ?: opened.videoId, season = ui.currentSeason ?: opened.season, episode = ui.currentEpisode ?: opened.episode,
        episodeName = ui.currentEpisodeTitle ?: opened.episodeName, title = ui.title.ifBlank { opened.title },
    )
    return now.copy(fromStart = false, chooseSource = false, movedAtMs = if (time.isLive) 0L else time.currentPosition.coerceAtLeast(0L))
}

/** Where a video that came from the other screen goes on ([MovedVideo]); null for any other. */
internal fun PlayerRuntimeController.movedProgress(season: Int?, episode: Int?): WatchProgress? {
    val id = contentId ?: return null
    val at = MovedVideo.startOf(id, season, episode)?.takeIf { it > 0L } ?: return null
    return currentWatchProgress(id, contentType ?: "movie", at, 0L, System.currentTimeMillis())
}

/** Sends the video to the other screen: to the TV from a phone, to the phone from a TV. Only there while that screen is. */
@Composable
internal fun MoveVideoButton(up: FocusRequester?, onDown: (() -> Unit)?, onFocused: () -> Unit) {
    val phone = rememberIsPhoneDevice()
    val hasPhone by TvLinkHost.canGive.collectAsStateWithLifecycle()
    val can = if (phone) VideoToTv.rememberCanGo() else hasPhone && TvLinkHost.player?.request() != null
    if (!can) return
    ControlButton(
        icon = if (phone) Icons.Default.Tv else Icons.Default.PhoneAndroid,
        contentDescription = stringResource(if (phone) R.string.tv_link_play_on_tv else R.string.tv_link_watch_on_phone),
        onClick = if (phone) VideoToTv::go else TvLinkHost::giveToPhone,
        upFocusRequester = up, onDownKey = onDown, onFocused = onFocused,
    )
}
