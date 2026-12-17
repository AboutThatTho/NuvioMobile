package com.nuvio.tv.music

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.media.NowPlayingInfo
import com.nuvio.tv.core.media.NowPlayingSource
import com.nuvio.tv.ui.screens.home.NowPlayingCardHost
import com.nuvio.tv.youtube.OneTubeBackground

private const val SLIDE_MS = 350

/**
 * Music's mini player (docs/MUSIC_REDESIGN.md, "Mini player"): the same card as Home's top bar
 * ([NowPlayingCardHost]), fed by Music's own player so it shows whenever a song is loaded, paused or not.
 * It slides in from the right edge.
 */
@Composable
internal fun MusicNowPlayingCard(
    playback: MusicPlayer.State,
    onOpen: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    val packageName = LocalContext.current.packageName
    val label = stringResource(R.string.music_nav_label)
    val song = playback.song
    val playing = playback.isPlaying || playback.isBuffering
    val info = remember(song, playing, label) {
        song?.let {
            // A OneTube video carried on as audio is one video, not a queue.
            val queue = !OneTubeBackground.owns(it)
            NowPlayingInfo(
                packageName = packageName,
                appLabel = label,
                title = it.title,
                subtitle = it.artist,
                art = null,
                artUrl = it.thumbnailUrl,
                isPlaying = playing,
                canSkipPrevious = queue,
                canSkipNext = queue,
                source = NowPlayingSource.MUSIC,
                videoId = it.videoId
            )
        }
    }
    NowPlayingCardHost(
        info = info,
        onStop = onStop,
        modifier = modifier,
        focusRequester = focusRequester,
        onOpen = onOpen,
        onPlayPause = MusicPlayer::toggle,
        onSkipNext = { MusicPlayer.next() },
        titleMaxWidth = 110.dp,
        enter = slideInHorizontally(tween(SLIDE_MS)) { it / 2 } + fadeIn(tween(SLIDE_MS)),
        exit = slideOutHorizontally(tween(SLIDE_MS)) { it / 2 } + fadeOut(tween(SLIDE_MS))
    )
}

/** Width the tabs leave free on the right for the card and the account and settings buttons, with or without a song. */
internal val MusicTopBarReserveWithCard = 248.dp
internal val MusicTopBarReserve = 104.dp
