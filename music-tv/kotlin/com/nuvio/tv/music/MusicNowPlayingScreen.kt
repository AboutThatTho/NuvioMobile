/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicNowPlayingScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.tv.material3.Text
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.core.util.knownText
import com.nuvio.tv.livetv.mui.MuiItem
import com.nuvio.tv.livetv.mui.MuiMenu
import com.nuvio.tv.livetv.ui.spokenSeekBar
import com.nuvio.tv.mobile.behindStatusBar
import com.nuvio.tv.radio.RadioLiveBar
import com.nuvio.tv.radio.RadioNowPlayingBackdrop
import com.nuvio.tv.radio.RadioNowPlayingInfo
import com.nuvio.tv.radio.RadioSongLike
import com.nuvio.tv.radio.RadioStation
import com.nuvio.tv.radio.rememberRadioLiked
import com.nuvio.tv.ui.components.LocalGlassButtons
import com.nuvio.tv.ui.components.MenuBar
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.NuvioTabRow
import com.nuvio.tv.ui.components.blurredArt
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.screens.player.LocalControlLabelAbove
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    /** Quick settings while they are open, given the top buttons they close round. */
    settings: (@Composable (MenuBar) -> Unit)?,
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
    val windowInfo = LocalWindowInfo.current
    val (tint, onArt) = rememberArtTint(song?.thumbnailUrl)
    val colors = tint?.let { lerp(it, MusicPalette.background, 0.6f) to it } ?: musicAuroraColors()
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

    // The top right buttons, drawn again in the quick settings panel, which closes round them.
    val topButtons: @Composable () -> Unit = {
        MusicNuvioSize { GlassButtons { Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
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
            MusicRoundButton(
                icon = Icons.Default.Settings,
                label = stringResource(R.string.music_settings_screen_title),
                onClick = onOpenSettings
            )
        } } }
    }
    var topButtonsAt by remember { mutableStateOf(Rect.Zero) }
    settings?.invoke(MenuBar(topButtonsAt, topButtons))

    Box(modifier.fillMaxSize().pageBackground(NuvioTheme.colors.Page)) {
        if (station != null) RadioNowPlayingBackdrop(station) else NowPlayingBackdrop(tint, song?.thumbnailUrl)

        Column(Modifier.fillMaxSize().padding(horizontal = sizes.sidePadding, vertical = 14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassButtons {
                    MusicRoundButton(
                        icon = Icons.Default.KeyboardArrowDown,
                        label = stringResource(R.string.music_p2_close),
                        modifier = Modifier.focusProperties { down = playFocus },
                        onClick = onClose
                    )
                }
                Spacer(Modifier.width(14.dp))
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
                        ?: stringResource(R.string.music_p2_now_playing),
                    color = MusicLook.OnImage.copy(alpha = 0.62f),
                    fontSize = MusicType.Small,
                    letterSpacing = MusicType.LabelSpacing,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Box(Modifier.onGloballyPositioned { topButtonsAt = Rect(it.positionOnScreen(), it.size.toSize()) }) { topButtons() }
            }

            Spacer(Modifier.height(10.dp))

            if (panels.lyricsExpanded) {
                LyricsPanel(
                    state = lyricsState,
                    positionMs = state.positionMs,
                    size = LyricsSize.FULL,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            } else {
                NowPlayingHalves(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    sizes = sizes,
                    artwork = { width ->
                        androidx.compose.foundation.layout.BoxWithConstraints(
                            width,
                            // Beside the lyrics its top is level with their tabs.
                            contentAlignment = if (sizes.scrolls) Alignment.CenterStart else Alignment.TopStart
                        ) {
                            // With a big Interface size the artwork shrinks to fit the height instead of
                            // being cut off; at normal sizes it stays as it is.
                            val art = (if (constraints.hasBoundedHeight) minOf(sizes.art, maxHeight - 12.dp, maxWidth / 1.07f) else sizes.art).coerceAtLeast(140.dp)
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
                                    artworkPx = 1200,
                                    onArtColor = onArt
                                )
                            }
                        }
                    },
                    details = { width ->
                        Column(width, verticalArrangement = Arrangement.Center) {
                            Text(
                                text = song?.title ?: stringResource(R.string.music_p2_nothing_playing),
                                color = MusicPalette.text,
                                fontFamily = MusicDisplay,
                                fontSize = MusicType.Big,
                                lineHeight = MusicType.HeadingLine,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.spokenHeading()
                            )
                            Spacer(Modifier.height(4.dp))
                            // Up from the buttons comes back to the artist, whichever is right above.
                            Row(
                                // A link has room round it for its highlight; its name still starts right under the title's.
                                Modifier.offset(x = if (canOpenArtist) -LINK_ROOM else 0.dp).onPreviewKeyEvent { it.type == KeyEventType.KeyDown && it.key == Key.DirectionDown && likeFocus.tryRequestFocus() },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                NowPlayingLink(
                                    song?.artist.orEmpty(), stringResource(R.string.music_p2_open_artist),
                                    Modifier.weight(1f, fill = false).then(if (canOpenArtist) Modifier.focusRequester(artistFocus) else Modifier),
                                    onClick = if (canOpenArtist) ({ song?.let(onOpenArtist) }) else null
                                )
                                albumLabel?.let { name ->
                                    Text(" · ", color = MusicLook.OnImage.copy(alpha = 0.44f), fontSize = MusicType.Title)
                                    NowPlayingLink(
                                        name, stringResource(R.string.music_p2_open_album), Modifier.weight(1f, fill = false),
                                        onClick = if (canOpenAlbum) ({ song?.let { onOpenAlbum(it.copy(albumId = albumId, albumName = name)) } }) else null
                                    )
                                }
                            }
                            // Room for the name over the highlighted button, clear of the artist.
                            Spacer(Modifier.height(20.dp))
                            CompositionLocalProvider(LocalControlLabelAbove provides true) { Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp, if (onPhone) Alignment.CenterHorizontally else Alignment.Start),
                                modifier = Modifier.fillMaxWidth().then(if (canOpenArtist) {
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
                                MusicPlayerButton(
                                    icon = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    label = if (isLiked) stringResource(R.string.music_p2_liked) else stringResource(R.string.music_p2_like),
                                    focusRequester = likeFocus,
                                    active = isLiked,
                                    onClick = { if (station != null) RadioSongLike.likeOnAir(context, station) else song?.let(MusicLikes::toggle) }
                                )
                                MusicPlayerButton(
                                    icon = Icons.Default.PlaylistAdd,
                                    label = stringResource(R.string.music_screen_playlist),
                                    onClick = { if (song != null) panels.showPlaylistPicker = true }
                                )
                                song?.let { MusicNowPlayingPins(it) }
                                if (song?.localUri == null) {
                                    MusicPlayerButton(
                                        icon = Icons.Outlined.Radio,
                                        label = stringResource(R.string.music_p2_radio),
                                        onClick = { song?.let { MusicPlayer.startRadio(it) } }
                                    )
                                }
                                if (state.videoAvailable && state.videoSong != null && song?.localUri == null) {
                                    MusicPlayerButton(
                                        icon = Icons.Outlined.Videocam,
                                        label = stringResource(R.string.music_p2_music_video),
                                        onClick = {
                                            state.videoSong?.let { video ->
                                                MusicPlayer.pause()
                                                onOpenMusicVideo(video, MusicPlayer.videoStartPositionMs())
                                            }
                                        }
                                    )
                                }
                            } }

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
                                MusicPlayerButton(
                                    if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    if (state.isPlaying) stringResource(R.string.music_p2_pause) else stringResource(R.string.music_action_play),
                                    onClick = { MusicPlayer.toggle() },
                                    focusRequester = playFocus
                                )
                                Spacer(Modifier.width(16.dp))
                                MusicPlayerButton(Icons.Default.SkipPrevious, stringResource(R.string.music_p2_previous), onClick = { MusicPlayer.previous() })
                                Spacer(Modifier.width(16.dp))
                                MusicPlayerButton(Icons.Default.SkipNext, stringResource(R.string.music_p2_next), onClick = { MusicPlayer.next() })
                                if (station == null) {
                                    Spacer(Modifier.width(16.dp))
                                    MusicPlayerButton(
                                        Icons.Default.Shuffle,
                                        stringResource(if (state.shuffle) R.string.music_p2_shuffle_on else R.string.music_p2_shuffle),
                                        onClick = { MusicPlayer.setShuffle(!state.shuffle) },
                                        active = state.shuffle
                                    )
                                    Spacer(Modifier.width(16.dp))
                                    MusicPlayerButton(
                                        if (state.repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                        stringResource(
                                            when (state.repeatMode) {
                                                RepeatMode.OFF -> R.string.music_p2_repeat
                                                RepeatMode.ALL -> R.string.music_p2_repeat_all
                                                RepeatMode.ONE -> R.string.music_p2_repeat_one
                                            }
                                        ),
                                        onClick = { MusicPlayer.cycleRepeat() },
                                        active = state.repeatMode != RepeatMode.OFF
                                    )
                                }
                            }

                            // Room for the name under the highlighted button (Pause), clear of the tabs.
                            Spacer(Modifier.height(28.dp))
                            state.error?.let { error ->
                                Text(
                                    text = knownText(error),
                                    color = MusicPalette.error,
                                    fontSize = MusicType.Small,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    },
                    panel = { shape ->
                        Column(shape) {
                            MusicNuvioSize { GlassButtons {
                                NuvioTabRow(compact = onPhone) {
                                    tabs.forEach { tab ->
                                        NuvioTab(stringResource(tab.labelRes), selected = nowTab == tab, onClick = { nowTab = tab }, compact = onPhone)
                                    }
                                }
                            } }
                            Box(Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp)) {
                                when (nowTab) {
                                    NowPlayingTab.LYRICS -> LyricsPanel(
                                        state = lyricsState,
                                        positionMs = state.positionMs,
                                        size = when {
                                            sizes.scrolls -> LyricsSize.SMALL
                                            sizes.below -> LyricsSize.FULL // A tablet on its side has the room.
                                            else -> LyricsSize.SIDE
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    NowPlayingTab.QUEUE -> QueuePanel(state = state, playFocus = playFocus)
                                    NowPlayingTab.INFO -> if (station != null) RadioNowPlayingInfo(station) else NowInfoPanel(
                                        song, albumId, albumName, onOpenArtist = if (canOpenArtist) ({ song?.let(onOpenArtist) }) else null, onOpenAlbum = onOpenAlbum
                                    )
                                }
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

/** Now Playing's buttons, as glass that takes on the song's colour ([LocalGlassButtons]). */
@Composable
private fun GlassButtons(content: @Composable () -> Unit) = CompositionLocalProvider(LocalGlassButtons provides true, content = content)

/**
 * The song's cover as frosted light behind its player, changing slowly from song to song: a tiny copy, blurred once per
 * song ([blurredArt]) and then only drawn. The cover's main colour stands in until it is there.
 */
@Composable
private fun NowPlayingBackdrop(tint: Color?, cover: String?) {
    val page = MusicPalette.background
    val context = LocalContext.current
    // The last song's stays until the next one is ready, so the page doesn't blink.
    val light by produceState<ImageBitmap?>(null, cover) {
        value = cover?.takeIf { it.isNotBlank() }?.let { url -> runCatching { blurredArt(context, url) }.onFailure { if (it is CancellationException) throw it }.getOrNull() }
    }
    val colour by animateColorAsState(tint ?: MusicPalette.surfaceRaised, tween(600))
    Box(
        Modifier.fillMaxSize().behindStatusBar().drawBehind {
            drawRect(Brush.linearGradient(listOf(lerp(colour, page, 0.45f), lerp(colour, page, 0.72f), lerp(colour, page, 0.9f))))
        }
    )
    Crossfade(light, Modifier.fillMaxSize().behindStatusBar(), tween(600), label = "nowPlayingLight") { art -> // theme-check: ok: an animation name, not shown
        // Darkened, more so at the bottom, so white text and buttons read over any cover.
        if (art != null) Image(
            art, null,
            Modifier.fillMaxSize().drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(listOf(page.copy(alpha = 0.3f), page.copy(alpha = 0.55f))))
            },
            contentScale = ContentScale.Crop
        )
    }
}

private val LINK_ROOM = 6.dp

/** The song's artist or album: opens their page when there is one ([onClick]). */
@Composable
private fun NowPlayingLink(name: String, opens: String, modifier: Modifier, onClick: (() -> Unit)?) {
    var focused by remember { mutableStateOf(false) }
    val color = if (focused) MusicPalette.accent else MusicLook.OnImage.copy(alpha = 0.78f)
    val link = if (onClick == null) Modifier else Modifier
        .musicHighlight(focused, RoundedCornerShape(8.dp))
        .onFocusChanged { focused = it.isFocused }
        .clickable(role = Role.Button, onClickLabel = opens, onClick = onClick)
        .padding(horizontal = LINK_ROOM, vertical = 2.dp)
    Text(name, color = color, fontSize = MusicType.Title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.then(link))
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
