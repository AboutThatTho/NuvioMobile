/*
 * Nuvio One by zoga2o3-ops, samde and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import com.nuvio.tv.ui.components.menuReturn
import com.nuvio.tv.ui.components.LocalNuvioDensity
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.radio.RadioTab
import com.nuvio.tv.ui.util.tryRequestFocus
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import com.nuvio.tv.livetv.modern.ModernPrefs
import com.nuvio.tv.livetv.mui.MuiTopClock
import com.nuvio.tv.livetv.mui.muiTopBarInset
import com.nuvio.tv.livetv.mui.MuiChrome

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nuvio.tv.core.util.knownText
import com.nuvio.tv.mobile.MobileTouchDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.YtMusicRepository
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.nuvio.tv.livetv.mui.muiNavPillInset
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NUVIO_TAB_ROUND
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.NuvioTabRow
import com.nuvio.tv.ui.theme.NuvioTheme
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.Song
import com.nuvio.tv.youtube.YouTubeAccountViewModel
import com.nuvio.tv.LocalOpenSidebar
import com.nuvio.tv.LocalSidebarExpanded
import com.nuvio.tv.mobile.MobileTopLine
import com.nuvio.tv.youtube.tabStripEdgeFade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One density scale for the whole Music section. */
private const val MUSIC_UI_SCALE = 0.88f

private data class MusicVideoRequest(val video: Song, val startPositionMs: Long)

/** A queue item that can open the full-screen video player instead of audio-only. */
private fun Song.hasMusicVideo(): Boolean =
    localUri == null &&
        !videoId.startsWith("local:") &&
        !videoId.startsWith("webdav:") &&
        !videoId.startsWith("navidrome:") &&
        !videoId.startsWith(MusicEmbyStore.PREFIX)

/** Queue picks and skip keys must start audio when there is no video to take over. */
internal fun selectMusicQueueItem(queue: List<Song>, index: Int, select: (Song, Boolean) -> Unit) {
    val song = queue.getOrNull(index) ?: return
    select(song, !song.hasMusicVideo())
}

/**
 * The Music section: YouTube Music browsing, search and an audio-first player, in BitChord's
 * Apple-Music-inspired layout.
 *
 * Ported from BitChord (GPL-3.0); see the Credits section of the README.
 */
@Composable
fun MusicScreen(
    viewModel: MusicViewModel,
    accountViewModel: YouTubeAccountViewModel
) {
    val state by viewModel.state.collectAsState()
    val playback by MusicPlayer.state.collectAsState()
    val liked by MusicLibrary.liked.collectAsState()
    val recents by MusicLibrary.recents.collectAsState()
    val playlists by MusicLibrary.playlists.collectAsState()
    val party by MusicPartyManager.state.collectAsState()
    val account by accountViewModel.state.collectAsState()
    val homeRows by MusicHomeRows.config.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val videoLookup = remember(scope) { MusicVideoLookup(scope) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var musicVideo by remember { mutableStateOf<MusicVideoRequest?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showParty by remember { mutableStateOf(false) }
    var showWebDav by remember { mutableStateOf(false) }
    var showIntegrations by remember { mutableStateOf(MusicLaunch.takeIntegrations()) }
    var showSources by remember { mutableStateOf(false) }
    val gemini by MusicGemini.state.collectAsState()
    val geminiOn by MusicGeminiSettings.state.collectAsState()
    LaunchedEffect(Unit) { MusicGemini.init(context) }
    var showNavidrome by remember { mutableStateOf(false) }
    var showEmby by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var lastAccountKey by remember { mutableStateOf<String?>(null) }
    var openPlaylistId by remember { mutableStateOf<String?>(null) }
    val topNavFocus = remember { FocusRequester() }
    // The top bar's own buttons, and the one whose window is open: closing it goes back there, not to the tab.
    val barButtons = remember { MusicBarButtons() }
    var cameFrom by remember { mutableStateOf<FocusRequester?>(null) }
    // The Search page's search bar: Down from the top bar goes straight to it while the Search page is showing.
    val searchBoxFocus = remember { FocusRequester() }
    var searchBoxShown by remember { mutableStateOf(false) }
    val openNuvioSidebar = LocalOpenSidebar.current
    val sidebarExpanded = LocalSidebarExpanded.current
    val openPlaylist = playlists.firstOrNull { it.id == openPlaylistId }
    val view = LocalView.current

    // A TV treats a paused video surface as idle and starts its screensaver. Keep the window
    // awake while music is actually playing (or between tracks), while a party is waiting for
    // guests, and let it sleep again when playback stops or the Music section is left.
    val keepAwake = playback.isPlaying || playback.isBuffering || party.running
    DisposableEffect(keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }


    // Leaving Nuvio for the TV launcher (or another app) must not leave audio running.
    // Pause instead of stop so the queue and position survive for the next visit.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                MusicPlayer.persistNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        MusicPlayer.init(context)
        MusicLibrary.init(context)
        MusicDownloads.init(context)
        accountViewModel.refresh()
    }

    LaunchedEffect(account.checked, account.signedIn, account.accountName, account.accounts) {
        if (!account.checked) return@LaunchedEffect
        val key = buildString {
            append(account.signedIn)
            append(':')
            append(account.accountName)
            account.accounts.firstOrNull { it.selected }?.let {
                append(':')
                append(it.id)
            }
        }
        if (key != lastAccountKey) {
            lastAccountKey = key
            viewModel.reloadForAccount()
        }
    }

    fun play(items: List<Song>, index: Int) {
        if (items.isEmpty()) return
        viewModel.play(items, index.coerceIn(0, items.lastIndex))
        showNowPlaying = true
    }

    fun openShelfItem(shelf: HomeShelf, index: Int) {
        val item = shelf.items.getOrNull(index) ?: return
        // Playlist/mix cards can carry a preview track. Open the playlist itself rather than
        // playing that one preview and leaving the rest of the mix behind.
        val playlistId = item.browseId?.takeIf {
            it.startsWith("account:playlist:") ||
                it.startsWith("VL") || it.startsWith("PL") || it.startsWith("OLAK5uy_") ||
                it.startsWith("RD") || it.startsWith("MPRE")
        }
        if (playlistId != null) {
            val isAlbum = playlistId.startsWith("MPRE")
            val detailId = if (playlistId.startsWith("account:") ||
                playlistId.startsWith("VL") || isAlbum
            ) {
                playlistId
            } else {
                "VL$playlistId"
            }
            viewModel.openDetail(
                browseId = detailId,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
                type = if (isAlbum) BrowseType.ALBUM else BrowseType.PLAYLIST
            )
        } else if (item.videoId != null) {
            viewModel.playShelfItem(shelf, index)
            showNowPlaying = true
        } else {
            item.browseId?.let { id ->
                viewModel.openDetail(
                    browseId = id,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = browseTypeOf(id)
                )
            }
        }
    }

    fun showVideoFor(song: Song, startMs: Long) {
        // A local track has no YouTube video; leave the video screen and let its audio play.
        if (!song.hasMusicVideo()) {
            videoLookup.cancel()
            musicVideo = null
            showNowPlaying = true
            return
        }
        videoLookup.select(song, resolve = { track ->
            withContext(Dispatchers.IO) { YtMusicRepository.resolveVideo(track) }
        }) { video ->
            if (musicVideo != null && MusicPlayer.state.value.song?.videoId == song.videoId) {
                musicVideo = MusicVideoRequest(video, startMs)
            }
        }
    }

    fun selectVideoQueue(index: Int) {
        selectMusicQueueItem(MusicPlayer.state.value.queue, index) { song, playAudio ->
            MusicPlayer.jumpTo(index, play = playAudio)
            showVideoFor(song, 0L)
        }
    }

    fun skipVideo(direction: Int, auto: Boolean = false) {
        val s = MusicPlayer.state.value
        if (s.queue.isEmpty() || s.index !in s.queue.indices) return
        val target = when {
            direction > 0 && s.index < s.queue.lastIndex -> s.index + 1
            direction < 0 && s.index > 0 -> s.index - 1
            direction > 0 && s.repeatMode == RepeatMode.ALL -> 0
            direction < 0 && s.repeatMode == RepeatMode.ALL -> s.queue.lastIndex
            else -> null
        }
        if (target == null) {
            // End of the queue. Let the audio player do its usual autoplay/stop, then
            // hand back to Now Playing because there is no next video to show.
            if (auto && direction > 0) {
                videoLookup.cancel()
                MusicPlayer.next(auto = true)
                musicVideo = null
                showNowPlaying = true
            }
            return
        }
        selectVideoQueue(target)
    }

    fun closeVideo(videoPositionMs: Long) {
        val request = musicVideo ?: return
        videoLookup.cancel()
        val mapped = MusicPlayer.audioPositionForVideo(request.video.videoId, videoPositionMs)
        musicVideo = null
        showNowPlaying = true
        MusicPlayer.jumpTo(MusicPlayer.state.value.index, mapped, play = true)
    }

    fun selectTab(tab: MusicTab) {
        openPlaylistId = null
        showIntegrations = false
        showWebDav = false
        showSources = false
        showNavidrome = false
        showEmby = false
        // Leave a mood/genre detail instead of keeping it as a hidden overlay that would
        // swallow the first Back press on the new tab.
        if (state.explore.selected != null) viewModel.closeMood()
        if (state.detail.open) viewModel.closeDetail()
        viewModel.selectTab(tab)
    }

    // Sent here from elsewhere: open on Local (Settings › Downloads › Google Drive), or play something and show Now playing (the Downloads page's Music tab).
    LaunchedEffect(Unit) {
        if (MusicLaunch.takeLocal()) selectTab(MusicTab.LOCAL)
        launch {
            MusicLaunch.radio.collect { asked ->
                if (!asked) return@collect
                MusicLaunch.radio.value = false
                showNowPlaying = false
                selectTab(MusicTab.RADIO)
            }
        }
        MusicLaunch.takePlay()?.let { (songs, index) ->
            MusicPlayer.init(context)
            play(songs, index)
        }
        launch {
            MusicLaunch.nowPlaying.collect { asked ->
                if (asked && MusicPlayer.state.value.song != null) showNowPlaying = true
                MusicLaunch.nowPlaying.value = false
            }
        }
        launch {
            MusicLaunch.search.collect { words ->
                if (words == null) return@collect
                MusicLaunch.search.value = null
                showNowPlaying = false
                selectTab(MusicTab.SEARCH)
                viewModel.submitSearch(words)
            }
        }
        MusicLaunch.page.collect { item ->
            if (item == null) return@collect
            MusicLaunch.page.value = null
            showNowPlaying = false
            viewModel.openDetail(item.browseId, item.title, item.subtitle, item.thumbnailUrl, item.type)
        }
    }

    val musicOverlayOpen = showNowPlaying || state.detail.open ||
        state.explore.selected != null || openPlaylistId != null ||
        showSettings || showParty || showWebDav ||
        showIntegrations || showSources || showNavidrome || showEmby || showAccount || musicVideo != null

    // Re-anchor focus to the selected top tab whenever the tab changes or an overlay closes.
    // Without this, tapping a tab (which does not move focus) or closing Integrations leaves
    // the remote with no focused control, and the next D-pad press lands somewhere random.
    LaunchedEffect(state.tab, musicOverlayOpen) {
        if (!musicOverlayOpen) {
            kotlinx.coroutines.delay(250)
            (cameFrom ?: topNavFocus).tryRequestFocus()
            cameFrom = null
        }
    }

    BackHandler(
        enabled = showNowPlaying || state.detail.open ||
            state.explore.selected != null || openPlaylistId != null
    ) {
        when {
            showNowPlaying -> showNowPlaying = false
            state.detail.open -> viewModel.closeDetail()
            openPlaylistId != null -> openPlaylistId = null
            else -> viewModel.closeMood()
        }
    }

    // Music is a menu page like Live TV/Sports. At its root, Back opens Nuvio's side menu
    // instead of letting the navigation stack pop back to Home. Overlays and the open menu
    // keep their own Back handling.
    // Like Home: the first Back takes the highlight to the first card of its row, the next one opens the menu.
    val rowBack = com.nuvio.tv.livetv.mui.rememberMuiRowBack()
    BackHandler(enabled = !musicOverlayOpen && !sidebarExpanded) {
        if (!rowBack()) openNuvioSidebar()
    }

    MusicTextTheme {
        Column(
            Modifier
                .fillMaxSize()
                .menuReturn()
                .pageBackground(NuvioTheme.colors.Page)
        ) {
            MusicTopNavigation(
                selectedTab = state.tab,
                onTabSelected = ::selectTab,
                playback = playback,
                accountName = account.accountName,
                accountAvatar = account.accounts.firstOrNull { it.selected }?.avatar,
                partyRunning = party.running,
                onOpenNowPlaying = { showNowPlaying = true },
                onStopAndClear = { MusicPlaybackService.stopAndClear(context) },
                onOpenAccount = { cameFrom = barButtons.account; showAccount = true },
                onOpenSettings = { cameFrom = barButtons.settings; showSettings = true },
                onOpenParty = { cameFrom = barButtons.party; showParty = true },
                onOpenNuvioMenu = { openNuvioSidebar() },
                barButtons = barButtons,
                initialFocus = topNavFocus,
                downTarget = if (searchBoxShown) searchBoxFocus else null
            )
            if (playback.error != null && playback.song == null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 26.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MusicPalette.error.copy(alpha = 0.2f))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = knownText(playback.error.orEmpty()),
                        color = MusicPalette.error,
                        fontSize = MusicType.Body
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    showWebDav -> MusicWebDavScreen(
                        onClose = {
                            showWebDav = false
                            showIntegrations = true
                        },
                        onPlay = { songs, index ->
                            showWebDav = false
                            showIntegrations = false
                            MusicPlayer.playQueue(songs, index)
                            showNowPlaying = true
                        }
                    )
                    showNavidrome -> MusicNavidromeScreen(
                        onClose = {
                            showNavidrome = false
                            showIntegrations = true
                        },
                        onPlay = { songs, index ->
                            showNavidrome = false
                            showIntegrations = false
                            MusicPlayer.playQueue(songs, index)
                            showNowPlaying = true
                        }
                    )
                    showEmby -> MusicEmbyScreen(
                        onClose = {
                            showEmby = false
                            showIntegrations = true
                        },
                        onPlay = { songs, index ->
                            showEmby = false
                            showIntegrations = false
                            MusicPlayer.playQueue(songs, index)
                            showNowPlaying = true
                        }
                    )
                    showSources -> MusicSourcesScreen(
                        onClose = {
                            showSources = false
                            showIntegrations = true
                        }
                    )
                    showIntegrations -> MusicIntegrationsScreen(
                        onClose = { showIntegrations = false },
                        onOpenWebDav = {
                            showIntegrations = false
                            showWebDav = true
                        },
                        onOpenNavidrome = {
                            showIntegrations = false
                            showNavidrome = true
                        },
                        onOpenEmby = {
                            showIntegrations = false
                            showEmby = true
                        },
                        onOpenSources = {
                            showIntegrations = false
                            showSources = true
                        }
                    )
                    state.detail.open -> MusicDetailScreen(
                        state = state.detail,
                        onBack = viewModel::closeDetail,
                        onPlay = { index ->
                            viewModel.playDetail(index)
                            showNowPlaying = true
                        },
                        onRetry = {
                            val detail = state.detail
                            viewModel.openDetail(
                                browseId = detail.browseId,
                                title = detail.title,
                                subtitle = detail.subtitle,
                                thumbnailUrl = detail.thumbnailUrl,
                                type = detail.type
                            )
                        },
                        onShelfItemClick = ::openShelfItem,
                        onLoadMore = viewModel::loadMoreDetail
                    )
                    state.tab == MusicTab.HOME -> MusicHomeScreen(
                        state = state.home,
                        onShelfItemClick = ::openShelfItem,
                        onHeroDetails = { item ->
                            item.browseId?.let { id ->
                                viewModel.openDetail(
                                    browseId = id,
                                    title = item.title,
                                    subtitle = item.subtitle,
                                    thumbnailUrl = item.thumbnailUrl,
                                    type = browseTypeOf(id)
                                )
                            }
                        },
                        onLoadMore = viewModel::loadMoreHome,
                        onRetry = viewModel::loadHome,
                        recentSongs = recents.map { it.toSong() },
                        localPlaylists = playlists,
                        accountPlaylists = state.accountLibrary.playlists,
                        geminiPicks = if (geminiOn.enabled) gemini.picks else GeminiMusicPicks(),
                        geminiGenerating = gemini.generating,
                        homeRows = homeRows,
                        onPlayCurated = { songs, index -> play(songs, index) },
                        onPlayMix = { mix -> play(mix.tracks, 0) },
                        onOpenLocalPlaylist = { playlist ->
                            openPlaylistId = playlist.id
                            viewModel.selectTab(MusicTab.LIBRARY)
                        },
                        onOpenAccountPlaylist = { playlist ->
                            viewModel.openDetail(
                                browseId = "account:playlist:${playlist.id}",
                                title = playlist.title,
                                subtitle = context.getString(R.string.music_screen_playlist),
                                thumbnailUrl = playlist.thumbnailUrl,
                                type = BrowseType.PLAYLIST
                            )
                        }
                    )
                    state.tab == MusicTab.DISCOVER -> MusicDiscoverScreen(
                        curation = state.home.curation,
                        loading = state.home.curationLoading,
                        onPlaySongs = { songs, index -> play(songs, index) },
                        onOpenRelease = { release ->
                            viewModel.openDetail(
                                browseId = release.browseId,
                                title = release.title,
                                subtitle = release.artist,
                                thumbnailUrl = release.thumbnailUrl,
                                type = BrowseType.ALBUM
                            )
                        },
                        onOpenArtist = { artist ->
                            viewModel.openDetail(
                                browseId = artist.browseId,
                                title = artist.name,
                                subtitle = context.getString(R.string.music_p2_artist),
                                thumbnailUrl = artist.thumbnailUrl,
                                type = BrowseType.ARTIST
                            )
                        }
                    )
                    state.tab == MusicTab.EXPLORE -> MusicExploreScreen(
                        state = state.explore,
                        onMoodClick = viewModel::openMood,
                        onMoodBack = viewModel::closeMood,
                        onShelfItemClick = ::openShelfItem,
                        onPlayShelfItem = { shelf, index ->
                            viewModel.playShelfItem(shelf, index)
                            showNowPlaying = true
                        },
                        onRetry = viewModel::loadExplore
                    )
                    state.tab == MusicTab.LIBRARY && openPlaylist != null ->
                        MusicLocalPlaylistScreen(
                            playlist = openPlaylist,
                            onBack = { openPlaylistId = null },
                            onPlay = { index ->
                                play(openPlaylist.songs.map { it.toSong() }, index)
                            },
                            onDelete = {
                                MusicLibrary.deletePlaylist(openPlaylist.id)
                                openPlaylistId = null
                            }
                        )
                    state.tab == MusicTab.LIBRARY -> MusicLibraryScreen(
                        liked = liked.map { it.toSong() },
                        recents = recents.map { it.toSong() },
                        playlists = playlists,
                        accountName = account.accountName,
                        accountLiked = state.accountLibrary.liked,
                        accountPlaylists = state.accountLibrary.playlists,
                        accountLoading = state.accountLibrary.loading,
                        onRefreshAccount = { viewModel.loadAccountLibrary() },
                        onOpenAccountPlaylist = { playlist ->
                            viewModel.openDetail(
                                browseId = "account:playlist:${playlist.id}",
                                title = playlist.title,
                                subtitle = context.getString(R.string.music_screen_youtube_account),
                                thumbnailUrl = playlist.thumbnailUrl,
                                type = BrowseType.PLAYLIST
                            )
                        },
                        onCreatePlaylist = {
                            val created = MusicLibrary.createPlaylist()
                            openPlaylistId = created.id
                        },
                        onOpenPlaylist = { playlist -> openPlaylistId = playlist.id },
                        onOpenAlbum = { song -> viewModel.openAlbum(song) },
                        onOpenArtist = { song -> viewModel.openArtist(song) },
                        onOpenLocal = { selectTab(MusicTab.LOCAL) },
                        onPlay = { songs, index -> play(songs, index) },
                    )
                    state.tab == MusicTab.LOCAL -> MusicLocalScreen(
                        onPlay = { songs, index -> play(songs, index) }
                    )
                    state.tab == MusicTab.RADIO -> RadioTab(onPlayed = { showNowPlaying = true })
                    else -> MusicSearchScreen(
                        state = state.search,
                        onQueryChange = viewModel::onSearchQueryChanged,
                        onSubmit = { query ->
                            viewModel.submitSearch(query)
                        },
                        onFilterChange = viewModel::setSearchFilter,
                        onTrackClick = { song ->
                            val songs = state.search.songs
                            val index = songs.indexOfFirst { it.videoId == song.videoId }
                                .coerceAtLeast(0)
                            play(songs, index)
                        },
                        onBrowseClick = { item ->
                            viewModel.openDetail(
                                browseId = item.browseId,
                                title = item.title,
                                subtitle = item.subtitle,
                                thumbnailUrl = item.thumbnailUrl,
                                type = item.type
                            )
                        },
                        onLoadMore = viewModel::loadMoreSearch,
                        onStationPlayed = { showNowPlaying = true },
                        boxFocus = searchBoxFocus,
                        onBoxShown = { searchBoxShown = it }
                    )
                }
            }
        }
    }

    if (showNowPlaying) {
        MusicNowPlayingDialog(onClose = { showNowPlaying = false }) { panels ->
            MusicNowPlayingScreen(
                panels = panels,
                onClose = { showNowPlaying = false },
                onOpenSettings = { showSettings = true },
                onOpenMusicVideo = { video, startPositionMs ->
                    videoLookup.cancel()
                    MusicPlayer.pause()
                    musicVideo = MusicVideoRequest(video, startPositionMs)
                    showNowPlaying = false
                },
                onOpenArtist = { song ->
                    viewModel.openArtist(song) { showNowPlaying = false }
                },
                onOpenAlbum = { song ->
                    viewModel.openAlbum(song) { showNowPlaying = false }
                }
            )
        }
    }

    musicVideo?.let { request ->
        MusicOverlayDialog(onDismiss = {
            videoLookup.cancel()
            musicVideo = null
            showNowPlaying = true
            if (!MusicPlayer.state.value.isPlaying) MusicPlayer.toggle()
        }) {
            MusicVideoPlayerScreen(
                video = request.video,
                startPositionMs = request.startPositionMs,
                onClose = ::closeVideo,
                onSkip = { skipVideo(it) },
                onSelectQueue = ::selectVideoQueue,
                onEnded = { skipVideo(1, auto = true) }
            )
        }
    }

    if (showSettings) {
        // Its own window already: inside a second one, the highlight came back to Home instead of ⚙.
        MusicSettingsScreen(
            onClose = { showSettings = false },
            // Integrations (Last.fm, music sources, your own server) live in ⚙ now, not in the tab row.
            onOpenIntegrations = {
                showSettings = false
                showIntegrations = true
                showWebDav = false
                showNavidrome = false
                showEmby = false
            }
        )
    }

    // A song was picked to download before any download folder was chosen: ask where downloads go, then carry on.
    val songsWaiting by MusicDownloads.state.collectAsState()
    val folderProfile = com.nuvio.tv.livetv.ondemand.activeDownloadProfile()
    if (songsWaiting.needsFolder.isNotEmpty() && folderProfile != null) {
        com.nuvio.tv.livetv.ondemand.PlaylistDownloadFolderPicker(
            profile = folderProfile,
            onChosen = { MusicDownloads.folderAnswered(true) },
            onDismiss = { MusicDownloads.folderAnswered(false) },
        )
    }

    if (showParty) {
        MusicOverlayDialog(onDismiss = { showParty = false }) {
            MusicPartyScreen(onClose = { showParty = false })
        }
    }

    if (showAccount) {
        MusicOverlayDialog(onDismiss = { showAccount = false }) {
            MusicAccountScreen(
                account = account,
                onClose = { showAccount = false },
                onSignIn = { accountViewModel.startSignIn() },
                onCancelSignIn = { accountViewModel.cancelSignIn() },
                onSelectAccount = { id ->
                    accountViewModel.selectAccount(id) { viewModel.reloadForAccount() }
                },
                onAddAccount = { accountViewModel.startSignIn() },
                onSignOut = {
                    accountViewModel.signOut { viewModel.reloadForAccount() }
                }
            )
        }
    }
}

@Composable
internal fun MusicTextTheme(content: @Composable () -> Unit) {
    val base = LocalTextStyle.current
    val density = LocalDensity.current
    // Music's text follows the app's font (Settings > Appearance > Fonts) like the other pages.
    androidx.tv.material3.MaterialTheme.typography.bodyMedium.fontFamily?.let { MusicFonts.family = it }
    CompositionLocalProvider(
        LocalNuvioDensity provides density,
        LocalTextStyle provides base.copy(fontFamily = MusicSans),
        // Music is a dense, editorial section; the TV UI reads better slightly tighter than
        // the host shell. One scale here keeps every screen, row and overlay consistent.
        // Interface size (Settings) makes the whole section bigger or smaller, like the other pages.
        LocalDensity provides Density(
            density = density.density * MUSIC_UI_SCALE * ModernPrefs.sizeFactor,
            fontScale = density.fontScale
        )
    ) {
        content()
    }
}

internal class NowPlayingPanels {
    var showPlaylistPicker by mutableStateOf(false)
    var lyricsExpanded by mutableStateOf(false)
}

// Keep Back registration in the dialog window, outside the rapidly recomposing
// player. Read the current panel at dispatch time, including during track changes.
@Composable
internal fun MusicNowPlayingDialog(
    onClose: () -> Unit,
    content: @Composable (NowPlayingPanels) -> Unit
) {
    val panels = remember { NowPlayingPanels() }
    MusicOverlayDialog(
        dismissOnBackPress = true,
        holdScreenSaver = true,
        onDismiss = {
            when {
                panels.showPlaylistPicker -> panels.showPlaylistPicker = false
                panels.lyricsExpanded -> panels.lyricsExpanded = false
                else -> onClose()
            }
        }
    ) {
        content(panels)
    }
}

@Composable
private fun MusicOverlayDialog(
    onDismiss: () -> Unit,
    dismissOnBackPress: Boolean = false,
    holdScreenSaver: Boolean = false,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = false
        )
    ) {
        // Remote presses here count as activity; Now playing also keeps the screen saver away while open.
        com.nuvio.tv.ui.screens.ambient.AmbientWatchingWindow(watching = holdScreenSaver)
        MusicTextTheme {
            Box(Modifier.fillMaxSize()) {
                content()
            }
        }
    }
}

private val MusicTopTabs = listOf(
    MusicTab.HOME to R.string.music_tab_home,
    MusicTab.DISCOVER to R.string.music_tab_discover,
    MusicTab.EXPLORE to R.string.music_tab_explore,
    MusicTab.LIBRARY to R.string.music_tab_library,
    MusicTab.LOCAL to R.string.music_tab_local,
    MusicTab.RADIO to R.string.radio_nav_label,
    MusicTab.SEARCH to R.string.music_tab_search,
)

/** The tabs and the room they need to grow when focused. */
private val TopBarHeight = NUVIO_TAB_ROUND + NUVIO_TAB_LIFT_ROOM * 2

/** Music's top bar: its tabs, then what is playing, Party, the account, settings and the time. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun MusicTopNavigation(
    selectedTab: MusicTab,
    onTabSelected: (MusicTab) -> Unit,
    playback: MusicPlayerStore.State,
    accountName: String?,
    accountAvatar: String?,
    partyRunning: Boolean,
    onOpenNowPlaying: () -> Unit,
    /** Holding Now Playing stops the music and clears the queue. */
    onStopAndClear: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenParty: () -> Unit,
    onOpenNuvioMenu: () -> Unit,
    barButtons: MusicBarButtons,
    initialFocus: FocusRequester,
    downTarget: FocusRequester? = null
) {
    val upright = rememberIsMobileView()
    // On the Search page, Down from any top-bar button lands on the search bar, not on the filters under it.
    val toSearch = if (downTarget != null) Modifier.focusProperties { down = downTarget } else Modifier
    val tabScroll = rememberScrollState()
    val playing = playback.song != null
    // Beside the navigation pill or with a song on, the tabs can run out of room. Until every tab is in full view, the bar
    // gives up, in turn: the song's name (its cover stays), the clock, and only then the tabs' size (docs/THEME.md: one size).
    var squeeze by remember(playing, LocalConfiguration.current) { mutableIntStateOf(0) }
    val coverOnly = squeeze >= 1
    val compact = squeeze >= 3
    if (!upright) LaunchedEffect(tabScroll.maxValue, playing, squeeze) {
        repeat(2) { withFrameNanos { } } // The last step is laid out before the room is judged again.
        if (squeeze < 3 && tabScroll.maxValue in 1 until Int.MAX_VALUE) squeeze = if (playing) squeeze + 1 else maxOf(squeeze + 1, 2) // No song: its name is no step.
    }
    val tabs: @Composable (Modifier) -> Unit = { width ->
        // Room inside the scrolling strip, so a focused tab's lift isn't cut at its edges.
        // Up from the page lands on the tab you're on, not on whichever is right above.
        val entry = Modifier.focusProperties {
            enter = { if (it == FocusDirection.Up && MusicTopTabs.any { tab -> tab.first == selectedTab }) initialFocus else FocusRequester.Default }
        }.focusGroup()
        NuvioTabRow(width.then(entry).then(if (!upright) Modifier.tabStripEdgeFade(tabScroll).horizontalScroll(tabScroll).padding(NUVIO_TAB_LIFT_ROOM) else Modifier.padding(NUVIO_TAB_LIFT_ROOM)), compact = compact) {
            MusicTopTabs.forEachIndexed { index, (tab, label) ->
                NuvioTab(
                    stringResource(label),
                    selected = selectedTab == tab,
                    onClick = { onTabSelected(tab) },
                    modifier = toSearch
                        .then(if (selectedTab == tab) Modifier.focusRequester(initialFocus) else Modifier)
                        // Left from the first tab opens Nuvio's menu, like the other pages.
                        .then(if (index > 0) Modifier else Modifier.onPreviewKeyEvent { event ->
                            (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft).also { if (it) onOpenNuvioMenu() }
                        }),
                    compact = compact
                )
            }
        }
    }
    val chip: @Composable () -> Unit = {
        if (playing) NowPlayingChip(playback, onOpenNowPlaying, onLongClick = onStopAndClear, modifier = toSearch, coverOnly = coverOnly)
    }
    val buttons: @Composable () -> Unit = {
        // Party stays lit while a party is running.
        MusicRoundButton(Icons.Default.Groups, stringResource(R.string.music_sidebar_party), onOpenParty, toSearch.focusRequester(barButtons.party), active = partyRunning)
        MusicRoundButton(
            Icons.Default.AccountCircle, accountName ?: stringResource(R.string.music_p2_sign_in_to_youtube_music),
            onOpenAccount, toSearch.focusRequester(barButtons.account), picture = accountAvatar
        )
        MusicRoundButton(Icons.Default.Settings, stringResource(R.string.music_settings_content_description), onOpenSettings, toSearch.focusRequester(barButtons.settings))
    }
    MusicNuvioSize {
        if (upright) Column(Modifier.padding(horizontal = NuvioTheme.spacing.sm)) {
            MobileTopLine(Modifier.padding(end = NUVIO_TAB_LIFT_ROOM), buttons = buttons) { tabs(Modifier) }
            // What is playing, under the line and only while something is.
            Box(Modifier.padding(horizontal = NUVIO_TAB_LIFT_ROOM)) { chip() }
        } else Row(
            // Level with the navigation pill when there is one, like the other pages' top bars.
            Modifier.muiTopBarInset(MuiChrome.reserveNavPill, NuvioTheme.spacing.sm, TopBarHeight)
                .padding(start = NuvioTheme.spacing.sm, end = NuvioTheme.spacing.xl)
                .fillMaxWidth()
                .height(TopBarHeight)
                .muiNavPillInset(MuiChrome.reserveNavPill, NuvioTheme.spacing.sm, gap = NuvioTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            tabs(Modifier.weight(1f))
            chip()
            buttons()
            if (squeeze < 2) MuiTopClock()
        }
    }
}


/** The top bar's round buttons, so closing the window one opened can go back to it. */
internal class MusicBarButtons {
    val party = FocusRequester()
    val account = FocusRequester()
    val settings = FocusRequester()
}

/** The browse id prefixes YouTube Music uses, for cards that don't carry a type. */
private fun browseTypeOf(browseId: String): BrowseType = when {
    browseId.startsWith("MPREb") -> BrowseType.ALBUM
    browseId.startsWith("UC") -> BrowseType.ARTIST
    browseId.startsWith("VL") || browseId.startsWith("PL") ||
        browseId.startsWith("OLAK5uy_") -> BrowseType.PLAYLIST
    else -> BrowseType.OTHER
}
