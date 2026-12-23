/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicNowPlayingScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.ui.util.tryRequestFocus

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.nuvio.tv.R
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.livetv.mui.MuiItem
import com.nuvio.tv.livetv.mui.MuiMenu
import com.nuvio.tv.mobile.mobileHold
import com.nuvio.tv.radio.RadioLiveBar
import com.nuvio.tv.radio.RadioNowPlayingBackdrop
import com.nuvio.tv.radio.RadioNowPlayingInfo
import com.nuvio.tv.radio.RadioSongLike
import com.nuvio.tv.radio.RadioStation
import com.nuvio.tv.radio.rememberRadioLiked
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.livetv.ui.spokenSeekBar
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.core.util.knownText

private enum class NowPlayingTab(@androidx.annotation.StringRes val labelRes: Int) {
    LYRICS(R.string.music_p2_lyrics),
    QUEUE(R.string.music_p2_up_next),
    INFO(R.string.music_p2_info)
}

@Composable
internal fun MusicNowPlayingScreen(
    panels: NowPlayingPanels,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMusicVideo: (Song, Long) -> Unit,
    onOpenArtist: (Song) -> Unit,
    onOpenAlbum: (Song) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by MusicPlayer.state.collectAsState()
    val liked by MusicLibrary.liked.collectAsState()
    val playlists by MusicLibrary.playlists.collectAsState()
    val downloads by MusicDownloads.state.collectAsState()
    val scope = rememberCoroutineScope()
    val lyricsViewModel = androidx.lifecycle.viewmodel.compose.viewModel<MusicLyricsViewModel> { MusicLyricsViewModel() }
    val lyricsState by lyricsViewModel.state.collectAsState()
    val song = state.song
    // A radio station: live, so nothing to seek, shuffle or read along to, and Like is for the song on air.
    val station = song?.takeIf { RadioStation.isRadio(it) }
    val context = LocalContext.current
    val isLiked = if (station != null) rememberRadioLiked(station, liked) else song?.videoId?.let { id -> liked.any { it.videoId == id } } == true
    val downloadEntry = song?.videoId?.let { downloads.entry(it) }
    val downloadStarting = song?.videoId?.let { downloads.starting.containsKey(it) } == true
    val downloadActive = downloadStarting ||
        downloadEntry?.status == MusicDownloadStatus.DOWNLOADING ||
        downloadEntry?.status == MusicDownloadStatus.QUEUED ||
        downloadEntry?.status == MusicDownloadStatus.PAUSED
    val downloaded = downloadEntry?.status == MusicDownloadStatus.COMPLETE
    val downloadProgress: Float? = when {
        downloaded -> 1f
        downloadStarting -> 0f
        downloadEntry?.status == MusicDownloadStatus.DOWNLOADING ||
            downloadEntry?.status == MusicDownloadStatus.QUEUED ||
            downloadEntry?.status == MusicDownloadStatus.PAUSED ->
            downloadEntry.progress
        else -> null
    }
    val sizes = rememberNowPlayingSizes()
    val onPhone = com.nuvio.tv.mobile.rememberIsMobileView()
    val playFocus = remember { FocusRequester() }
    val artistFocus = remember { FocusRequester() }
    val likeFocus = remember { FocusRequester() }
    val canOpenArtist = station == null && song?.artist?.isNotBlank() == true
    var artistFocused by remember { mutableStateOf(false) }
    // Account/home rows don't always carry the album; the watch queue entry does.
    var albumInfo by remember(song?.videoId) { mutableStateOf<Pair<String?, String?>?>(null) }
    LaunchedEffect(song?.videoId, song?.albumId, song?.albumName) {
        val current = song ?: return@LaunchedEffect
        if ((!current.albumId.isNullOrBlank() && !current.albumName.isNullOrBlank()) ||
            current.localUri != null
        ) {
            return@LaunchedEffect
        }
        albumInfo = withContext(Dispatchers.IO) {
            YtMusicRepository.trackLinks(current.videoId).getOrNull()
                ?.let { it.albumId to it.albumName }
        }
    }
    val albumId = song?.albumId?.takeIf { it.isNotBlank() } ?: albumInfo?.first
    val albumName = song?.albumName?.takeIf { it.isNotBlank() } ?: albumInfo?.second
    val canOpenAlbum = albumId != null && song?.localUri == null
    val albumLabel = albumName?.takeIf { it.isNotBlank() }
        ?: if (canOpenAlbum) stringResource(R.string.music_p2_album) else null
    val albumFocus = remember { FocusRequester() }
    var albumFocused by remember { mutableStateOf(false) }
    val windowInfo = LocalWindowInfo.current
    val colors = musicAuroraColors()
    var nowTab by remember { mutableStateOf(NowPlayingTab.LYRICS) }
    val tabs = if (station != null) listOf(NowPlayingTab.INFO) else NowPlayingTab.entries

    DisposableEffect(Unit) {
        MusicPlayer.setFastProgress(true)
        onDispose { MusicPlayer.setFastProgress(false) }
    }

    LaunchedEffect(song?.videoId) {
        panels.lyricsExpanded = false
        nowTab = tabs.first()
        lyricsViewModel.load(song.takeIf { station == null })
        if (station == null) MusicPlayer.prepareVideoForCurrentTrack()
    }

    LaunchedEffect(windowInfo) {
        // A dialog's window receives focus after its content composes. Wait for that focus,
        // then hand the remote to the play button.
        snapshotFlow { windowInfo.isWindowFocused }.collect { isWindowFocused ->
            if (isWindowFocused) {
                playFocus.tryRequestFocus()
            }
        }
    }

    Box(modifier.fillMaxSize().pageBackground(NuvioTheme.colors.Page)) {
        if (station != null) RadioNowPlayingBackdrop(station) else MusicAuroraBackground(
            modifier = Modifier.fillMaxSize()
        )
        if (station == null) Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MusicPalette.background.copy(alpha = 0.33f),
                            MusicPalette.background.copy(alpha = 0.8f),
                            MusicPalette.background
                        )
                    )
                )
        )

        Column(Modifier.fillMaxSize().padding(horizontal = sizes.sidePadding, vertical = 14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicRoundButton(
                    icon = Icons.Default.KeyboardArrowDown,
                    label = stringResource(R.string.music_p2_close),
                    modifier = Modifier.focusProperties { down = playFocus },
                    onClick = onClose
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = stringResource(R.string.music_p2_now_playing),
                    color = MusicLook.OnImage.copy(alpha = 0.62f),
                    fontSize = MusicType.Small,
                    letterSpacing = MusicType.LabelSpacing,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                if (song != null && song.localUri.isNullOrBlank()) {
                    MusicRoundButton(
                        icon = when {
                            downloaded -> Icons.Default.DownloadDone
                            downloadActive || downloadStarting -> Icons.Default.Close
                            downloadEntry?.status == MusicDownloadStatus.FAILED ->
                                Icons.Default.Refresh
                            else -> Icons.Default.Download
                        },
                        label = when {
                            downloaded -> stringResource(R.string.music_p2_downloaded)
                            downloadActive || downloadStarting -> stringResource(R.string.music_p2_cancel_download)
                            downloadEntry?.status == MusicDownloadStatus.FAILED ->
                                stringResource(R.string.music_p2_retry_download)
                            else -> stringResource(R.string.music_p2_download_this_track)
                        },
                        active = downloaded,
                        progress = downloadProgress,
                        onClick = {
                            when {
                                downloaded -> Unit
                                downloadActive || downloadStarting ->
                                    MusicDownloads.cancel(song.videoId)
                                downloadEntry?.status == MusicDownloadStatus.FAILED ->
                                    MusicDownloads.retry(downloadEntry)
                                else -> MusicDownloads.download(song)
                            }
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                }
                if (station == null) MusicRoundButton(
                    icon = if (panels.lyricsExpanded) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    label = if (panels.lyricsExpanded) stringResource(R.string.music_p2_exit_canvas) else stringResource(R.string.music_p2_canvas_lyrics),
                    active = panels.lyricsExpanded,
                    onClick = {
                        panels.lyricsExpanded = !panels.lyricsExpanded
                        if (panels.lyricsExpanded) nowTab = NowPlayingTab.LYRICS
                    }
                )
                Spacer(Modifier.width(8.dp))
                MusicRoundButton(
                    icon = Icons.Default.Settings,
                    label = stringResource(R.string.music_settings_screen_title),
                    onClick = onOpenSettings
                )
            }

            Spacer(Modifier.height(10.dp))

            if (panels.lyricsExpanded) {
                LyricsPanel(
                    state = lyricsState,
                    positionMs = state.positionMs,
                    expanded = true,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            } else {
                NowPlayingHalves(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    sizes = sizes,
                    artwork = { width ->
                        androidx.compose.foundation.layout.BoxWithConstraints(
                            width,
                            contentAlignment = Alignment.CenterStart
                        ) {
                            // With a big Interface size the artwork shrinks to fit the height instead of
                            // being cut off; at normal sizes it stays as it is.
                            val art = (if (constraints.hasBoundedHeight) minOf(sizes.art, maxHeight - 12.dp) else sizes.art).coerceAtLeast(140.dp)
                            val f = art / 300.dp
                            Box(
                                Modifier.size(art),
                                contentAlignment = Alignment.Center
                            ) {
                                MusicVinyl(
                                    colors = colors,
                                    modifier = Modifier
                                        .size(246.dp * f)
                                        .offset(x = 44.dp * f, y = 8.dp * f),
                                    spinning = state.isPlaying
                                )
                                MusicArtwork(
                                    url = song?.thumbnailUrl,
                                    name = song?.title,
                                    modifier = Modifier.size(art),
                                    cornerRadius = 20.dp,
                                    iconSize = 72.dp,
                                    artworkPx = 1200
                                )
                            }
                        }
                    },
                    details = { width ->
                        Column(width, verticalArrangement = Arrangement.Center) {
                            val source = song?.let {
                                state.playbackSource?.takeIf { name -> name.isNotBlank() }
                                    ?: when {
                                        station != null -> stringResource(R.string.radio_nav_label)
                                        it.videoId.startsWith("webdav:") -> stringResource(R.string.music_integrations_webdav)
                                        it.videoId.startsWith("navidrome:") -> stringResource(R.string.music_integrations_navidrome)
                                        it.videoId.startsWith(MusicEmbyStore.PREFIX) -> stringResource(R.string.music_emby_name)
                                        it.localUri != null || it.videoId.startsWith("local:") -> stringResource(R.string.music_p2_this_device)
                                        else -> "YouTube"
                                    }
                            }
                            Text(
                                text = source?.let { stringResource(R.string.music_p2_playing_from_source, it.uppercase()) }
                                    ?: stringResource(R.string.music_p2_playing_from_nuvio_music),
                                color = MusicPalette.accent,
                                fontSize = MusicType.Tiny,
                                letterSpacing = MusicType.LabelSpacing,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = song?.title ?: stringResource(R.string.music_p2_nothing_playing),
                                color = MusicPalette.text,
                                fontFamily = MusicDisplay,
                                fontSize = MusicType.Display,
                                lineHeight = MusicType.HeadingLine,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.spokenHeading()
                            )
                            Spacer(Modifier.height(4.dp))
                            val artistName = song?.artist.orEmpty()
                            val artistModifier = if (canOpenArtist) {
                                Modifier
                                    .musicHighlight(artistFocused, RoundedCornerShape(8.dp))
                                    .focusRequester(artistFocus)
                                    .onFocusChanged { artistFocused = it.isFocused }
                                    .onPreviewKeyEvent { event ->
                                        if (event.type == KeyEventType.KeyDown &&
                                            event.key == Key.DirectionDown
                                        ) {
                                            val next = if (canOpenAlbum) albumFocus else likeFocus
                                            next.tryRequestFocus()
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    .clickable(role = Role.Button) { song?.let(onOpenArtist) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            } else {
                                Modifier
                            }
                            Box(artistModifier) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = artistName,
                                        color = if (artistFocused) MusicPalette.accent
                                        else MusicLook.OnImage.copy(alpha = 0.78f),
                                        fontSize = MusicType.Title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    if (canOpenArtist) Icon(
                                        Icons.Default.KeyboardArrowRight,
                                        contentDescription = stringResource(R.string.music_p2_open_artist),
                                        tint = if (artistFocused) MusicPalette.accent
                                        else MusicLook.OnImage.copy(alpha = 0.35f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            albumLabel?.let { name ->
                                Spacer(Modifier.height(3.dp))
                                val albumModifier = if (canOpenAlbum) {
                                    Modifier
                                        .musicHighlight(albumFocused, RoundedCornerShape(8.dp))
                                        .focusRequester(albumFocus)
                                        .onFocusChanged { albumFocused = it.isFocused }
                                        .onPreviewKeyEvent { event ->
                                            if (event.type != KeyEventType.KeyDown) {
                                                return@onPreviewKeyEvent false
                                            }
                                            when (event.key) {
                                                Key.DirectionUp -> {
                                                    val target = if (canOpenArtist) artistFocus else playFocus
                                                    target.tryRequestFocus()
                                                    true
                                                }
                                                Key.DirectionDown -> {
                                                    likeFocus.tryRequestFocus()
                                                    true
                                                }
                                                else -> false
                                            }
                                        }
                                        .clickable(role = Role.Button) {
                                            song?.let {
                                                onOpenAlbum(it.copy(albumId = albumId, albumName = name))
                                            }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                } else {
                                    Modifier
                                }
                                Box(albumModifier) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = name,
                                            color = if (albumFocused) MusicPalette.accent
                                            else MusicLook.OnImage.copy(alpha = 0.44f),
                                            fontSize = MusicType.Small,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (canOpenAlbum) {
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                Icons.Default.KeyboardArrowRight,
                                                contentDescription = stringResource(R.string.music_p2_open_album),
                                                tint = if (albumFocused) MusicPalette.accent
                                                else MusicLook.OnImage.copy(alpha = 0.30f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                // clip-check: ok: its buttons keep their size when highlighted (lift = false)
                                modifier = Modifier.horizontalScroll(rememberScrollState()).then(if (canOpenArtist) {
                                    Modifier.onPreviewKeyEvent { event ->
                                        if (event.type == KeyEventType.KeyDown &&
                                            event.key == Key.DirectionUp
                                        ) {
                                            artistFocus.tryRequestFocus()
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                } else {
                                    Modifier
                                })
                            ) {
                                MusicButton(
                                    compact = true,
                                    lift = false,
                                    icon = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    label = if (isLiked) stringResource(R.string.music_p2_liked) else stringResource(R.string.music_p2_like),
                                    modifier = Modifier.focusRequester(likeFocus),
                                    active = isLiked,
                                    onClick = { if (station != null) RadioSongLike.likeOnAir(context, station) else song?.let(MusicLikes::toggle) }
                                )
                                MusicButton(
                                    compact = true,
                                    lift = false,
                                    icon = Icons.Default.PlaylistAdd,
                                    label = stringResource(R.string.music_screen_playlist),
                                    onClick = { if (song != null) panels.showPlaylistPicker = true }
                                )
                                song?.let { MusicNowPlayingPins(it) }
                                if (song?.localUri == null) {
                                    MusicButton(
                                        compact = true,
                                        lift = false,
                                        icon = Icons.Default.Radio,
                                        label = stringResource(R.string.music_p2_radio),
                                        onClick = { song?.let { MusicPlayer.startRadio(it) } }
                                    )
                                }
                                if (station == null) MusicButton(
                                    compact = true,
                                    lift = false,
                                    icon = Icons.Default.Shuffle,
                                    label = if (state.shuffle) stringResource(R.string.music_p2_shuffle_on) else stringResource(R.string.music_p2_shuffle),
                                    active = state.shuffle,
                                    onClick = { MusicPlayer.setShuffle(!state.shuffle) }
                                )
                                if (station == null) MusicButton(
                                    compact = true,
                                    lift = false,
                                    icon = if (state.repeatMode == RepeatMode.ONE) {
                                        Icons.Default.RepeatOne
                                    } else {
                                        Icons.Default.Repeat
                                    },
                                    label = when (state.repeatMode) {
                                        RepeatMode.OFF -> stringResource(R.string.music_p2_repeat)
                                        RepeatMode.ALL -> stringResource(R.string.music_p2_repeat_all)
                                        RepeatMode.ONE -> stringResource(R.string.music_p2_repeat_one)
                                    },
                                    active = state.repeatMode != RepeatMode.OFF,
                                    onClick = { MusicPlayer.cycleRepeat() }
                                )
                                if (state.videoAvailable && state.videoSong != null && song?.localUri == null) {
                                    MusicButton(
                                        compact = true,
                                        lift = false,
                                        icon = Icons.Default.Videocam,
                                        label = stringResource(R.string.music_p2_music_video),
                                        active = false,
                                        onClick = {
                                            state.videoSong?.let { video ->
                                                MusicPlayer.pause()
                                                onOpenMusicVideo(video, MusicPlayer.videoStartPositionMs())
                                            }
                                        }
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            val duration = state.durationMs.coerceAtLeast(1L)
                            if (station != null) RadioLiveBar() else NowSeekBar(
                                progress = (state.positionMs.toFloat() / duration).coerceIn(0f, 1f),
                                onSeekFraction = { fraction ->
                                    MusicPlayer.seekTo((fraction * duration).toLong())
                                },
                                modifier = Modifier.fillMaxWidth().spokenSeekBar(state.positionMs, state.durationMs) { MusicPlayer.seekTo(it) }
                            )
                            Spacer(Modifier.height(4.dp))
                            if (station == null) Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = formatMusicTime(state.positionMs),
                                    color = MusicLook.OnImage.copy(alpha = 0.6f),
                                    fontSize = MusicType.Tiny
                                )
                                Text(
                                    text = formatMusicTime(state.durationMs),
                                    color = MusicLook.OnImage.copy(alpha = 0.6f),
                                    fontSize = MusicType.Tiny
                                )
                            }

                            Spacer(Modifier.height(4.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = if (onPhone) Arrangement.Center else Arrangement.Start,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MusicPlayerButton(Icons.Default.SkipPrevious, stringResource(R.string.music_p2_previous), onClick = { MusicPlayer.previous() })
                                Spacer(Modifier.width(16.dp))
                                MusicPlayerButton(
                                    if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    if (state.isPlaying) stringResource(R.string.music_p2_pause) else stringResource(R.string.music_action_play),
                                    onClick = { MusicPlayer.toggle() },
                                    focusRequester = playFocus
                                )
                                Spacer(Modifier.width(16.dp))
                                MusicPlayerButton(Icons.Default.SkipNext, stringResource(R.string.music_p2_next), onClick = { MusicPlayer.next() })
                            }

                            // Room for the name under the highlighted button (Pause), clear of the tabs.
                            Spacer(Modifier.height(28.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                tabs.forEach { tab ->
                                    MusicSubTab(
                                        label = stringResource(tab.labelRes),
                                        selected = nowTab == tab,
                                        onClick = { nowTab = tab }
                                    )
                                }
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    // On a TV the lyrics give way when a long title leaves them less room.
                                .then(if (sizes.scrolls) Modifier.height(sizes.panel) else Modifier.weight(1f, fill = false).heightIn(max = sizes.panel))
                                    .padding(top = 7.dp)
                            ) {
                                when (nowTab) {
                                    NowPlayingTab.LYRICS -> LyricsPanel(
                                        state = lyricsState,
                                        positionMs = state.positionMs,
                                        expanded = false,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    NowPlayingTab.QUEUE -> QueuePanel(
                                        state = state,
                                        playFocus = playFocus
                                    )
                                    NowPlayingTab.INFO -> if (station != null) RadioNowPlayingInfo(station) else NowInfoPanel(
                                        song = song,
                                        state = state,
                                        isLiked = isLiked
                                    )
                                }
                            }
                            state.error?.let { error ->
                                Text(
                                    text = knownText(error),
                                    color = MusicPalette.error,
                                    fontSize = MusicType.Small,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                )
            }
        }

        if (panels.showPlaylistPicker) {
            val addTo: (String) -> Unit = { id ->
                if (station != null) RadioSongLike.saveOnAir(context, station, id) else song?.let { MusicLibrary.addToPlaylist(id, it) }
                panels.showPlaylistPicker = false
            }
            MuiMenu(
                title = stringResource(R.string.music_p2_add_to_playlist),
                items = listOf(MuiItem(stringResource(R.string.music_action_new_playlist)) { addTo(MusicLibrary.createPlaylist().id) }) +
                    playlists.map { playlist -> MuiItem(playlist.name) { addTo(playlist.id) } },
                onClose = { panels.showPlaylistPicker = false }
            )
        }
    }
}


@Composable
private fun QueuePanel(
    state: MusicPlayerStore.State,
    playFocus: FocusRequester
) {
    if (state.upNext.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
            Text(
                text = if (state.repeatMode == RepeatMode.ALL) {
                    stringResource(R.string.music_p2_the_queue_starts_over_when)
                } else {
                    stringResource(R.string.music_p2_this_is_the_last_track)
                },
                color = MusicPalette.textMuted,
                fontSize = MusicType.Small
            )
        }
        return
    }
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().listTopFade(listState),
        contentPadding = PaddingValues(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        itemsIndexed(
            items = state.upNext,
            key = { index, item -> "${item.videoId}#$index" }
        ) { index, item ->
            UpNextRow(
                song = item,
                index = index,
                onDown = if (index == state.upNext.lastIndex) {
                    { playFocus.tryRequestFocus() }
                } else {
                    null
                },
                onClick = { MusicPlayer.jumpTo(state.index + 1 + index) }
            )
        }
    }
}

@Composable
private fun NowSeekBar(
    progress: Float,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val seek by rememberUpdatedState(onSeekFraction)
    val accent = MusicPalette.accent
    var focused by remember { mutableStateOf(false) }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(24.dp)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        onSeekFraction((progress - 0.015f).coerceIn(0f, 1f))
                        true
                    }
                    Key.DirectionRight -> {
                        onSeekFraction((progress + 0.015f).coerceIn(0f, 1f))
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset -> if (size.width > 0) seek((offset.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) seek((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
            .focusable()
    ) {
        val centerY = size.height / 2f
        val clamped = progress.coerceIn(0f, 1f)
        val knobX = (size.width * clamped).coerceIn(7.dp.toPx(), size.width - 7.dp.toPx())
        drawLine(
            color = MusicLook.OnImage.copy(alpha = 0.16f),
            start = Offset(0f, centerY),
            end = Offset(size.width, centerY),
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = MusicLook.OnImage.copy(alpha = if (focused) 1f else 0.92f),
            start = Offset(0f, centerY),
            end = Offset(knobX, centerY),
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round
        )
        if (focused) {
            drawCircle(
                color = accent.copy(alpha = 0.28f),
                radius = 12.dp.toPx(),
                center = Offset(knobX, centerY)
            )
        }
        drawCircle(
            color = MusicLook.OnImage,
            radius = 6.dp.toPx(),
            center = Offset(knobX, centerY)
        )
    }
}

@Composable
private fun NowInfoPanel(song: Song?, state: MusicPlayerStore.State, isLiked: Boolean) {
    val duration = if (state.durationMs > 0L) {
        formatMusicTime(state.durationMs)
    } else {
        song?.durationText.orEmpty()
    }
    val fields = listOf(
        stringResource(R.string.music_p2_album) to (song?.albumName ?: stringResource(R.string.music_p2_single)),
        stringResource(R.string.music_p2_artist) to (song?.artist ?: stringResource(R.string.music_p2_unknown_artist)),
        stringResource(R.string.music_p2_duration) to duration.ifBlank { "—" },
        stringResource(R.string.music_p2_source) to if (song?.localUri != null) stringResource(R.string.music_p2_this_device) else stringResource(R.string.music_p2_streaming),
        stringResource(R.string.music_p2_format) to if (song?.isVideo == true) stringResource(R.string.music_p2_video_upload) else stringResource(R.string.music_p2_catalogue_track),
        stringResource(R.string.music_tab_library) to if (isLiked) stringResource(R.string.music_p2_liked) else stringResource(R.string.music_p2_not_liked)
    )
    Column(
        Modifier.fillMaxSize().padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        fields.chunked(2).forEach { pair ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                pair.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = label.uppercase(),
                            color = MusicLook.OnImage.copy(alpha = 0.6f),
                            fontSize = MusicType.Tiny,
                            letterSpacing = MusicType.LabelSpacing,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = value,
                            color = MusicLook.OnImage.copy(alpha = 0.82f),
                            fontSize = MusicType.Small,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsPanel(
    state: MusicLyricsViewModel.State,
    positionMs: Long,
    expanded: Boolean,
    modifier: Modifier = Modifier
) {
    val sung = MusicPalette.accent
    Column(modifier.fillMaxHeight()) {
        when (state) {
            MusicLyricsViewModel.State.Idle -> Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.TopStart
            ) {
                Text(
                    text = stringResource(R.string.music_p2_play_a_track_to_see),
                    color = MusicPalette.textMuted,
                    fontSize = MusicType.Body
                )
            }
            MusicLyricsViewModel.State.Loading -> Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = MusicPalette.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(26.dp)
                )
            }
            MusicLyricsViewModel.State.Unavailable -> Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.TopStart
            ) {
                Text(
                    text = stringResource(R.string.music_lyrics_none),
                    color = MusicPalette.textMuted,
                    fontSize = MusicType.Body
                )
            }
            is MusicLyricsViewModel.State.Ready -> {
                val lyrics = state.lyrics
                val listState = rememberLazyListState()
                val timed = lyrics.hasTiming
                val current = if (timed) {
                    lyrics.lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
                } else {
                    -1
                }
                LaunchedEffect(current, lyrics.lines.size, expanded) {
                    if (timed && current >= 0) {
                        runCatching {
                            val viewport = listState.layoutInfo.viewportSize.height
                            val centerOffset = if (expanded && viewport > 0) {
                                -(viewport / 2 - 60)
                            } else {
                                0
                            }
                            listState.animateScrollToItem(
                                current.coerceIn(0, lyrics.lines.lastIndex.coerceAtLeast(0)),
                                scrollOffset = centerOffset
                            )
                        }
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth().listTopFade(listState),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    if (!timed) {
                        item(key = "lyrics-untimed") {
                            Text(
                                text = stringResource(R.string.music_p2_lyrics_aren_t_time_synced),
                                color = MusicPalette.textMuted,
                                fontSize = MusicType.Tiny
                            )
                        }
                    }
                    itemsIndexed(
                        items = lyrics.lines,
                        key = { index, line -> "$index:${line.timeMs}" }
                    ) { index, line ->
                        if (line.isGap) {
                            Spacer(Modifier.height(if (expanded) 16.dp else 10.dp))
                        } else {
                            val isCurrent = index == current
                            val nextLineTime = lyrics.lines.getOrNull(index + 1)?.timeMs
                            val baseColor = when {
                                !timed -> MusicLook.OnImage.copy(alpha = 0.62f)
                                line.timeMs < positionMs -> MusicLook.OnImage.copy(alpha = 0.20f)
                                else -> MusicLook.OnImage.copy(alpha = 0.36f)
                            }
                            // A left-to-right wipe instead of a whole-line fill. Word timings
                            // drive it where the provider has them; line-synced lyrics sweep
                            // across their own slot up to the next stamp.
                            val sweepTarget = if (isCurrent) {
                                if (line.isWordSynced) {
                                    line.revealedChars(positionMs) /
                                        line.text.length.coerceAtLeast(1)
                                } else {
                                    val start = line.timeMs
                                    val end = line.sungUntilMs ?: nextLineTime ?: (start + 4_000L)
                                    (positionMs - start).toFloat() /
                                        (end - start).coerceAtLeast(1L)
                                }.coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            // The player reports position twice a second; tween between
                            // those updates so the wipe travels instead of stepping.
                            val sweep by animateFloatAsState(
                                targetValue = sweepTarget,
                                animationSpec = tween(durationMillis = 200, easing = LinearEasing),
                                label = "lyric-sweep"
                            )
                            val fontSize = when {
                                isCurrent && expanded -> MusicType.Display
                                isCurrent -> MusicType.Large
                                expanded -> MusicType.Headline
                                else -> MusicType.Title
                            }
                            val lineHeight = if (expanded) MusicType.DisplayLine else MusicType.TitleLine
                            val weight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                            var textLayout by remember(line.text, fontSize, expanded) {
                                mutableStateOf<TextLayoutResult?>(null)
                            }
                            Box(Modifier.fillMaxWidth()) {
                                Text(
                                    text = line.text,
                                    color = if (isCurrent) {
                                        MusicLook.OnImage.copy(alpha = 0.6f)
                                    } else {
                                        baseColor
                                    },
                                    fontFamily = if (expanded) MusicDisplay else null,
                                    fontSize = fontSize,
                                    fontWeight = weight,
                                    lineHeight = lineHeight,
                                    onTextLayout = { textLayout = it },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                val layout = textLayout
                                if (isCurrent && layout != null) {
                                    Canvas(Modifier.matchParentSize()) {
                                        val totalChars = line.text.length.coerceAtLeast(1)
                                        val revealed = sweep * totalChars
                                        for (lineIndex in 0 until layout.lineCount) {
                                            val start = layout.getLineStart(lineIndex)
                                            val end = layout.getLineEnd(lineIndex, visibleEnd = true)
                                            if (end <= start) continue
                                            val lineFraction = (
                                                (revealed - start) / (end - start).toFloat()
                                                ).coerceIn(0f, 1f)
                                            if (lineFraction <= 0f) continue
                                            val left = layout.getLineLeft(lineIndex)
                                            val right = layout.getLineRight(lineIndex)
                                            clipRect(
                                                left = left,
                                                top = layout.getLineTop(lineIndex),
                                                right = left + (right - left) * lineFraction,
                                                bottom = layout.getLineBottom(lineIndex)
                                            ) {
                                                drawText(
                                                    layout,
                                                    color = sung,
                                                    topLeft = Offset.Zero
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun UpNextRow(
    song: com.music.bitchord.data.model.Song,
    index: Int,
    modifier: Modifier = Modifier,
    onDown: (() -> Boolean)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    // Hold OK: the song's menu (Play, Download…).
    var menu by remember { mutableStateOf(false) }
    val holdScope = androidx.compose.runtime.rememberCoroutineScope()
    val hold = remember { MusicHold() }
    if (menu) MusicSongMenu(song, onPlay = onClick, onClose = { menu = false })
    Row(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e -> hold.onKey(e, holdScope) { menu = true } }
            .mobileHold { menu = true }
            .musicHighlight(focused, RoundedCornerShape(9.dp))
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    event.key == Key.DirectionDown &&
                    onDown != null
                ) {
                    if (onDown.invoke()) true else false
                } else false
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = (index + 1).toString(),
            color = MusicPalette.textMuted,
            fontSize = MusicType.Small,
            modifier = Modifier.width(18.dp)
        )
        MusicArtwork(
            url = song.thumbnailUrl,
            name = song.title,
            modifier = Modifier.size(40.dp),
            cornerRadius = 6.dp,
            iconSize = 16.dp
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = MusicPalette.text,
                fontSize = MusicType.Body,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                color = MusicPalette.textSecondary,
                fontSize = MusicType.Small,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        song.durationText?.let {
            Text(text = it, color = MusicPalette.textMuted, fontSize = MusicType.Small)
        }
    }
}

