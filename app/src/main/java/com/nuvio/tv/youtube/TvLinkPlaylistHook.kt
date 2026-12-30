package com.nuvio.tv.youtube

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem
import com.nuvio.tv.core.tvlink.PlaylistOnTv
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.core.tvlink.WaitingVideo

/** Lets a phone that is this TV's remote see the rest of the playlist [videoId] is from, and pick from it. [onOpen] opens the player for the one picked. */
@Composable
internal fun TvLinkPlaylistHook(videoId: String, viewModel: YouTubeViewModel, onOpen: (YtItem) -> Unit) {
    val open by rememberUpdatedState(onOpen)
    DisposableEffect(videoId, viewModel) {
        val playlist = object : PlaylistOnTv {
            override fun rest() = viewModel.restOfPlaylist(videoId).map { it.toWaiting(queued = false) }
            override fun play(id: String): Boolean {
                val picked = viewModel.restOfPlaylist(videoId).firstOrNull { it.videoId == id } ?: return false
                viewModel.start(picked, viewModel.playlist) { open(it) }
                return true
            }
        }
        TvLinkHost.playlist = playlist
        onDispose { if (TvLinkHost.playlist === playlist) TvLinkHost.playlist = null }
    }
}

/** The playable videos after [videoId] in the playlist it was started from. */
internal fun YouTubeViewModel.restOfPlaylist(videoId: String): List<YtItem> =
    playlist.dropWhile { it.videoId != videoId }.drop(1).filter { it.videoId != null && !it.isLive }

/** A nuTube video as a phone and a TV send it to each other. */
internal fun YtItem.toWaiting(queued: Boolean = true): WaitingVideo {
    val (channel, facts) = cardInfoLines(this)
    return WaitingVideo(videoId.orEmpty(), title, channel ?: author, facts.takeIf { it.isNotBlank() }, badge, channelId, queued)
}

internal fun WaitingVideo.toItem() = YtItem(
    kind = YtKind.VIDEO, videoId = id, title = title, author = channel, meta = facts, thumbnail = "https://i.ytimg.com/vi/$id/hqdefault.jpg", badge = length,
    isLive = false, channelId = channelId, percentWatched = 0, source = YouTubeMediaItem.fromIds(id, channelId)
)
