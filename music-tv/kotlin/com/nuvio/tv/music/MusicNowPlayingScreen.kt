/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicNowPlayingScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.unit.TextUnit
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.ui.components.MenuButton
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.tv.material3.Text
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.core.util.knownText
import com.nuvio.tv.livetv.mui.MuiItem
import com.nuvio.tv.livetv.mui.MuiMenu
import com.nuvio.tv.mobile.behindStatusBar
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.radio.RadioCards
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
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.ui.util.tryRequestFocus
import com.nuvio.tv.youtube.focusSoon
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class NowPlayingTab(@androidx.annotation.StringRes val labelRes: Int) {
    LYRICS(R.string.music_p2_lyrics),
    QUEUE(R.string.iptv_od_queue),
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
    val playlists by MusicLibrary.playlists.collectAsState()
    val scope = rememberCoroutineScope()
    val lyricsContext = LocalContext.current
    val lyricsViewModel = androidx.lifecycle.viewmodel.compose.viewModel<MusicLyricsViewModel> { MusicLyricsViewModel(MusicLyricsChoices(lyricsContext)) }
    val lyricsState by lyricsViewModel.state.collectAsState()
    val song = state.song
    // A radio station: live, so nothing to seek, shuffle or read along to, and Like is for the song on air.
    val station = song?.takeIf { RadioStation.isRadio(it) }
    val context = LocalContext.current
    val isLiked = if (station != null) rememberRadioLiked(station) else library.rememberLiked(song?.videoId)
    val download = rememberSongDownload(song)
    val sizes = rememberNowPlayingSizes()
    val onPhone = com.nuvio.tv.mobile.rememberIsMobileView()
    val touch = rememberIsPhoneDevice()
    val playFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }
    val tabFocus = remember { FocusRequester() }
    val sourceFocus = remember { FocusRequester() }
    val panelFocus = remember { FocusRequester() }
    val stationFocus = remember { FocusRequester() }
    val cleanFocus = remember { FocusRequester() }
    val cleanButton = remember { FocusRequester() }
    val addFocus = remember { FocusRequester() } // The queue's Add Songs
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
    val windowInfo = LocalWindowInfo.current
    val (tint, onArt) = rememberArtTint(song?.thumbnailUrl)
    val colors = tint?.let { lerp(it, MusicPalette.background, 0.6f) to it } ?: musicAuroraColors()
    val noLyrics = station == null && lyricsState is MusicLyricsViewModel.State.Unavailable
    // The tab picked for this song; until then its lyrics, or the queue when it has none.
    var pickedTab by remember { mutableStateOf<NowPlayingTab?>(null) }
    val nowTab = pickedTab ?: if (noLyrics) NowPlayingTab.QUEUE else NowPlayingTab.LYRICS
    // Songs are being added to the queue: the next song doesn't take that away.
    var adding by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        MusicPlayer.setFastProgress(true)
        onDispose { MusicPlayer.setFastProgress(false) }
    }

    var onLyricsSource by remember { mutableStateOf(false) }
    LaunchedEffect(song?.videoId) {
        // The next song's lyrics take the way to another source away: the remote goes back to Play.
        val leaveSource = onLyricsSource
        if (onPhone) panels.lyricsExpanded = false
        if (!adding) pickedTab = null
        lyricsViewModel.load(song.takeIf { station == null })
        if (station == null) MusicPlayer.prepareVideoForCurrentTrack()
        if (leaveSource) focusSoon(playFocus)
    }

    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(windowInfo) {
        // A dialog's window receives focus after its content composes. Wait for that focus,
        // then hand the remote to the play button. A menu that closes gives it back to its own button.
        var opened = false
        snapshotFlow { windowInfo.isWindowFocused }.collect { isWindowFocused ->
            if (isWindowFocused && !(opened && hasFocus)) playFocus.tryRequestFocus()
            opened = opened || isWindowFocused
        }
    }

    // The clean view: the cover, the song, its lyrics and the seek bar, and nothing else. A phone has only the lyrics there.
    val clean = panels.lyricsExpanded && station == null && !onPhone
    var wasClean by remember { mutableStateOf(false) }
    LaunchedEffect(clean) {
        if (clean) focusSoon(cleanFocus) else if (wasClean) focusSoon(if (noLyrics) playFocus else cleanButton)
        wasClean = clean
    }

    // Its lyrics turn out not to exist while the clean view's button was highlighted: that one goes grey.
    LaunchedEffect(noLyrics) {
        if (!noLyrics) return@LaunchedEffect
        repeat(3) { withFrameNanos { } }
        if (!hasFocus && windowInfo.isWindowFocused) focusSoon(playFocus)
    }
    // Back from adding songs, to the button that opened it.
    var toAdd by remember { mutableStateOf(false) }
    LaunchedEffect(toAdd) { if (toAdd) { focusSoon(addFocus); toAdd = false } }

    val like: () -> Unit = { if (station != null) RadioSongLike.toggleOnAir(context, station) else song?.let(MusicLikes::toggle) }
    val openVideo: (() -> Unit)? = state.videoSong?.takeIf { state.videoAvailable && song?.localUri == null }?.let { video ->
        {
            MusicPlayer.pause()
            onOpenMusicVideo(video, MusicPlayer.videoStartPositionMs())
        }
    }

    // The settings button, drawn again in the quick settings panel, which closes round it.
    val settingsButton: @Composable () -> Unit = {
        MusicNuvioSize { GlassButtons { MusicRoundButton(Icons.Default.Settings, stringResource(R.string.music_settings_screen_title), onOpenSettings) } }
    }
    var settingsAt by remember { mutableStateOf(Rect.Zero) }
    val topButtons: @Composable (Modifier) -> Unit = { cleanShape ->
        MusicNuvioSize { GlassButtons { Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            download?.let { MusicRoundButton(it.icon, it.label, it.onClick, active = it.active, progress = it.progress) }
            if (station == null) MusicRoundButton(
                icon = Icons.Default.Fullscreen,
                label = stringResource(R.string.music_clean_view),
                modifier = cleanShape,
                enabled = !noLyrics,
                onClick = { panels.lyricsExpanded = true }
            )
            Box(Modifier.onGloballyPositioned { settingsAt = Rect(it.positionOnScreen(), it.size.toSize()) }) { settingsButton() }
        } } }
    }
    var phoneButton by remember { mutableStateOf<(@Composable () -> Unit)?>(null) } // An upright phone has one button there.
    settings?.invoke(MenuBar(settingsAt, phoneButton.takeIf { onPhone } ?: settingsButton))

    var artEnds by remember { mutableFloatStateOf(0f) }
    val artwork: @Composable (Modifier) -> Unit = { width ->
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
                Modifier.size(art).onGloballyPositioned { artEnds = it.boundsInRoot().bottom },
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
    }
    val name: @Composable (Modifier) -> Unit = { room ->
        // The seek bar starts a little further in than the name, so by itself the remote would skip it.
        Column(room.remoteStep(Key.DirectionDown) { seekFocus.tryRequestFocus() || playFocus.tryRequestFocus() }) {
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
            val opens = canOpenArtist && !clean
            // A station's cards say what is on.
            if (station == null) NowPlayingLink(
                song?.artist.orEmpty(), stringResource(R.string.music_p2_open_artist),
                // A link has room round it for its highlight; its name still starts right under the title's.
                Modifier.offset(x = if (opens) -LINK_ROOM else 0.dp),
                onClick = if (opens) ({ song?.let(onOpenArtist) }) else null, room = if (touch) 8.dp else 2.dp
            )
            state.error?.let { error ->
                Text(
                    text = knownText(error), color = MusicPalette.error, fontSize = MusicType.Small,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }

    val songButtons: @Composable () -> Unit = {
        MusicPlayerButton(
            icon = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            label = if (isLiked) stringResource(R.string.music_p2_liked) else stringResource(R.string.music_p2_like),
            active = isLiked,
            onClick = like
        )
        MenuButton({ if (song != null) panels.showPlaylistPicker = true }) { place, open ->
            Box(place) { MusicPlayerButton(Icons.Default.PlaylistAdd, stringResource(R.string.music_screen_playlist), open) }
        }
    }
    val playButtons: @Composable () -> Unit = {
        if (station == null) {
            ShuffleButton(state)
            RepeatButton(state)
        }
        if (song?.localUri == null) {
            MusicPlayerButton(
                icon = Icons.Outlined.Radio,
                label = stringResource(R.string.music_p2_radio),
                onClick = { song?.let { MusicPlayer.startRadio(it) } }
            )
        }
        openVideo?.let { MusicPlayerButton(Icons.Outlined.Videocam, stringResource(R.string.music_p2_music_video), it) }
    }

    val cleanView: @Composable () -> Unit = {
        NowPlayingHalves(
            // A finger anywhere leaves it, like Back.
            modifier = Modifier.fillMaxSize().mobileTap(onClick = { panels.lyricsExpanded = false }).padding(horizontal = sizes.sidePadding, vertical = 28.dp),
            sizes = sizes, artwork = artwork, name = name, centered = true,
            details = { width ->
                Box(width) {
                    NowPlayingProgress(
                        state, live = false, beside = true,
                        bar = Modifier.focusRequester(cleanFocus).onPreviewKeyEvent { event ->
                            val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                            if (ok && event.type == KeyEventType.KeyUp) MusicPlayer.toggle()
                            ok
                        }
                    )
                }
            },
            panel = { shape -> LyricsPanel(lyricsState, state.positionMs, if (sizes.scrolls) LyricsSize.SMALL else LyricsSize.FULL, shape) }
        )
    }

    Box(modifier.fillMaxSize().onFocusChanged { hasFocus = it.hasFocus }.pageBackground(NuvioTheme.colors.Page)) {
        if (station != null) RadioNowPlayingBackdrop(station) else NowPlayingBackdrop(tint, song?.thumbnailUrl)

        if (onPhone) NowPlayingUpright(
            state = state, lyrics = lyricsState, onTryAnotherLyrics = lyricsViewModel::tryAnotherSource, panels = panels, station = station,
            album = albumName, liked = isLiked, download = download, playFocus = playFocus, onArt = onArt,
            onLike = like, onClose = onClose, onOpenVideo = openVideo, onOpenSettings = onOpenSettings, onSettingsAt = { button, at -> phoneButton = button; settingsAt = at },
            onOpenArtist = if (canOpenArtist) ({ song?.let(onOpenArtist) }) else null,
            onOpenAlbum = if (albumId != null && song?.localUri == null) ({ song?.let { onOpenAlbum(it.copy(albumId = albumId, albumName = albumName)) } }) else null,
            info = {
                if (station != null) RadioNowPlayingInfo(station)
                else NowInfoPanel(song, albumId, albumName, onOpenArtist = if (canOpenArtist) ({ song?.let(onOpenArtist) }) else null, onOpenAlbum = onOpenAlbum)
            }
        ) else Crossfade(clean, animationSpec = tween(300), label = "nowPlayingView") { showsClean -> if (showsClean) cleanView() else Column( // theme-check: ok: an animation name, not shown
            Modifier.fillMaxSize().padding(horizontal = sizes.sidePadding, vertical = 14.dp)
        ) {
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
                Text(
                    text = playingFrom(state),
                    color = MusicLook.OnImage.copy(alpha = 0.62f),
                    fontSize = MusicType.Small,
                    letterSpacing = MusicType.LabelSpacing,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                topButtons(Modifier.focusRequester(cleanButton))
            }

            Spacer(Modifier.height(10.dp))

            NowPlayingHalves(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                sizes = sizes,
                artwork = artwork,
                name = name,
                details = { width ->
                    // Up from the seek bar (the buttons, with a radio station) goes to the lyrics' source, or to what the tab shows.
                    val up = { stationFocus.tryRequestFocus() || addFocus.tryRequestFocus() || sourceFocus.tryRequestFocus() || (nowTab != NowPlayingTab.LYRICS && panelFocus.tryRequestFocus()) || tabFocus.tryRequestFocus() }
                    Column(width.stayInRow()) {
                        NowPlayingProgress(
                            state, live = station != null, beside = true,
                            bar = Modifier.focusRequester(seekFocus).focusProperties { down = playFocus }.remoteStep(Key.DirectionUp, up)
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier.fillMaxWidth().remoteStep(Key.DirectionUp) { if (station == null) seekFocus.tryRequestFocus() else up() },
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicPlayerButton(
                                if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                if (state.isPlaying) stringResource(R.string.music_p2_pause) else stringResource(R.string.music_action_play),
                                onClick = { MusicPlayer.toggle() },
                                focusRequester = playFocus
                            )
                            MusicPlayerButton(Icons.Default.SkipPrevious, stringResource(R.string.music_p2_previous), onClick = { MusicPlayer.previous() })
                            MusicPlayerButton(Icons.Default.SkipNext, stringResource(R.string.music_p2_next), onClick = { MusicPlayer.next() })
                            if (station == null) songButtons()
                            if (!sizes.scrolls) playButtons()
                        }
                        // A phone on its side has no room for them all in one row.
                        if (sizes.scrolls) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { playButtons() }
                        // Room for the name under the highlighted button.
                        Spacer(Modifier.height(20.dp))
                    }
                },
                panel = { shape ->
                    if (station != null) RadioCards(
                        station, stationFocus, playFocus, songButtons, { MusicStationButtons(station) },
                        // On a sideways phone they come right under Pause and its name.
                        shape.padding(top = if (sizes.scrolls) 12.dp else 0.dp).focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Down) playFocus.tryRequestFocus() } }.focusGroup()
                    ) else Column(shape) {
                        Row(
                            Modifier.fillMaxWidth().then(if (nowTab == NowPlayingTab.LYRICS) Modifier.remoteStep(Key.DirectionDown) { sourceFocus.tryRequestFocus() || seekFocus.tryRequestFocus() || playFocus.tryRequestFocus() } else Modifier),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicNuvioSize { GlassButtons {
                                NuvioTabRow {
                                    NowPlayingTab.entries.forEach { tab ->
                                        NuvioTab(
                                            stringResource(tab.labelRes), selected = nowTab == tab, onClick = { pickedTab = tab; adding = false },
                                            modifier = if (nowTab == tab) Modifier.focusRequester(tabFocus) else Modifier
                                        )
                                    }
                                }
                            } }
                        }
                        var panelAt by remember { mutableStateOf(Rect.Zero) }
                        Box(Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp).onGloballyPositioned { panelAt = it.boundsInRoot() }.focusRequester(panelFocus).focusProperties {
                            onExit = { if (requestedFocusDirection == FocusDirection.Down) seekFocus.tryRequestFocus() || playFocus.tryRequestFocus() }
                        }.focusGroup()) {
                            when (nowTab) {
                                NowPlayingTab.LYRICS -> LyricsPanel(
                                    state = lyricsState,
                                    positionMs = state.positionMs,
                                    size = when {
                                        sizes.scrolls -> LyricsSize.SMALL
                                        sizes.low -> LyricsSize.SIDE
                                        else -> LyricsSize.FULL // A tablet on its side has the room.
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                    // The last line ends with the cover, and only the source is lower, unless the cover is too small for them.
                                    captionRoom = with(LocalDensity.current) {
                                        val least = if (touch) 40.dp else 28.dp
                                        if (!sizes.scrolls && (artEnds - panelAt.top).toDp() >= LYRICS_LEAST) (panelAt.bottom - artEnds).toDp().coerceAtLeast(least) else least
                                    },
                                    // Where they come from, and OK for the next source.
                                    caption = { ready ->
                                        NowPlayingLink(
                                            lyricsSource(ready), stringResource(R.string.music_lyrics_try_another),
                                            Modifier.offset(x = if (ready.others) -LINK_ROOM else 0.dp)
                                                .focusRequester(sourceFocus).onFocusChanged { onLyricsSource = it.isFocused }
                                                .remoteStep(Key.DirectionUp) { tabFocus.tryRequestFocus() }
                                                .remoteStep(Key.DirectionRight) { true }, // Nothing is beside it there.
                                            onClick = if (ready.others) lyricsViewModel::tryAnotherSource else null,
                                            room = if (touch) 8.dp else 2.dp, size = MusicType.Small, rest = 0.6f
                                        )
                                    }
                                )
                                NowPlayingTab.QUEUE -> if (adding) MusicAddSongs(song, state.upNext) { adding = false; toAdd = true }
                                    else QueuePanel(state, below = seekFocus, addFocus = addFocus, onAdd = { pickedTab = NowPlayingTab.QUEUE; adding = true })
                                NowPlayingTab.INFO -> NowInfoPanel(
                                    song, albumId, albumName, onOpenArtist = if (canOpenArtist) ({ song?.let(onOpenArtist) }) else null, onOpenAlbum = onOpenAlbum
                                )
                            }
                        }
                    }
                }
            )
        } }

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
internal fun GlassButtons(content: @Composable () -> Unit) = CompositionLocalProvider(LocalGlassButtons provides true, content = content)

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

/** [key] pressed on anything in here does [go]: the seek bar is as wide as the page, so by itself the remote would skip it. */
internal fun Modifier.remoteStep(key: Key, go: () -> Boolean) = onPreviewKeyEvent { it.type == KeyEventType.KeyDown && it.key == key && go() }

internal val LINK_ROOM = 6.dp

/** Lower than this, five lines of lyrics are too small to read from a sofa. */
private val LYRICS_LEAST = 160.dp

/** A name that opens something when there is an [onClick] (the song's artist, the next lyrics source). [room]: above and below the name, in the highlight and for a finger. [rest]: how strong it is when not highlighted. */
@Composable
internal fun NowPlayingLink(name: String, opens: String, modifier: Modifier, onClick: (() -> Unit)?, room: Dp = 2.dp, size: TextUnit = MusicType.Title, rest: Float = 0.78f) {
    var focused by remember { mutableStateOf(false) }
    val color = musicInk(focused).copy(alpha = if (focused) 1f else rest)
    val link = if (onClick == null) Modifier else Modifier
        .musicFrosted(focused, RoundedCornerShape(8.dp))
        .onFocusChanged { focused = it.isFocused }
        .clickable(role = Role.Button, onClickLabel = opens, onClick = onClick)
        .padding(horizontal = LINK_ROOM, vertical = room)
    Text(name, color = color, fontSize = size, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.then(link))
}
