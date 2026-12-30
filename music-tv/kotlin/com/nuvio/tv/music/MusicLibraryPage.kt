/*
 * Copyright (C) 2026 homelessbrian
 * Originally developed for Nuvio + IPTV
 * https://github.com/homelessbrian/NuvioPlusIPTV
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import androidx.compose.material.icons.filled.MoreVert
import com.nuvio.tv.mobile.MobileTopLine
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import com.nuvio.tv.ui.components.MenuButton
import com.nuvio.tv.ui.util.tryRequestFocus
import com.nuvio.tv.youtube.focusSoon
import com.nuvio.tv.ui.components.nuvioTileLook
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.music.spotifyweb.SpotifyPlaylist
import androidx.compose.ui.unit.Dp
import com.nuvio.tv.mobile.mobileDp
import com.nuvio.tv.mobile.mobileScrollX
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.mobile.touchHint
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.livetv.mui.MuiFocusBox
import com.nuvio.tv.livetv.mui.MuiItem
import com.nuvio.tv.livetv.mui.MuiMenu
import com.nuvio.tv.livetv.mui.MuiText
import com.nuvio.tv.livetv.mui.MuiTextPrompt
import com.nuvio.tv.livetv.mui.muiGlowPadding
import com.nuvio.tv.livetv.mui.muiGlowRoom
import com.music.bitchord.data.model.BrowseType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Music › Library on the TV (boards T3 and T4), like the phone's: one list of everything you keep. Chips filter it
 * (Playlists · Songs · Albums · Artists; OK again shows everything), with sort and grid/list on the right and + for a
 * new playlist. Liked songs, Downloaded and History are pinned at the top. YouTube Music and this TV's items sit in
 * one list with a badge saying where they live. Albums and artists are those of your songs (liked, downloaded, in your
 * playlists; MusicLibraryGroups) and open to those songs; beside the playlists only the ones with two or more show. Hold
 * OK on any: Open, Play, Download. Liked songs and History open one song list with Play, Shuffle, Download all, Search
 * and Sort.
 */

private enum class LibChip(val label: Int) {
    PLAYLISTS(R.string.music_section_playlists), SONGS(R.string.music_lib_songs),
    ALBUMS(R.string.music_lib_albums), ARTISTS(R.string.music_lib_artists),
}

private enum class LibSort(val label: Int) { RECENT(R.string.music_lib_recent), AZ(R.string.music_lib_az), MOST(R.string.music_lib_most) }

private enum class LibKind { PLAYLIST, ALBUM, ARTIST, SONG }

private class LibItem(
    val key: String,
    val kind: LibKind,
    val title: String,
    val sub: String,
    val art: String?,
    /** Null: its songs can be from several places. */
    val youtube: Boolean?,
    val spotify: Boolean = false,
    /** Lower = played more recently. */
    val recency: Int,
    val plays: Int,
    val open: () -> Unit,
    /** Its songs, for hold OK's Play and Download; null: it has neither. */
    val browse: (suspend () -> List<Song>)? = null,
    val song: Song? = null,
    /** What Pin to Your Music pins from its menu. */
    val pin: MusicHomePin? = null,
    /** An album or artist with a single song: only under its own chip. */
    val single: Boolean = false,
)


@Composable
internal fun MusicLibraryScreen(
    liked: List<Song>,
    recents: List<Song>,
    playlists: List<StoredPlaylist>,
    accountName: String?,
    accountLiked: List<Song>,
    accountPlaylists: List<MusicAccountPlaylist>,
    spotifyPlaylists: List<SpotifyPlaylist>,
    onOpenSpotifyPlaylist: (SpotifyPlaylist) -> Unit,
    accountLoading: Boolean,
    onRefreshAccount: () -> Unit,
    onOpenAccountPlaylist: (MusicAccountPlaylist) -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylist: (StoredPlaylist) -> Unit,
    /** One of your artists or albums. */
    onOpenGroup: (MusicGroup) -> Unit,
    onOpenArtist: (Song) -> Unit,
    onOpenLocal: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onOpenLiked: () -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val downloads by MusicDownloads.state.collectAsState()
    var chip by rememberSaveable { mutableStateOf<LibChip?>(null) }
    var sort by rememberSaveable { mutableStateOf(LibSort.RECENT) }
    var grid by rememberSaveable { mutableStateOf(true) }
    var menuFor by remember { mutableStateOf<LibItem?>(null) }
    var songMenu by remember { mutableStateOf<Song?>(null) }
    var sorting by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val upright = rememberIsMobileView()

    // Opening the page shows the saved library and reads the account again when it's a few minutes old
    // (no Refresh button). A read that is already running carries on.
    LaunchedEffect(accountName) { if (accountName != null && !accountLoading) onRefreshAccount() }

    val downloaded = remember(downloads.items) { downloads.completed.map { it.song } }
    val accountIds = remember(accountLiked) { accountLiked.map { it.videoId }.toSet() }
    val likedAll = remember(liked, accountLiked) { allLiked(liked, accountLiked) }

    val playlistLabel = stringResource(R.string.music_lib_playlist)
    val albumLabel = stringResource(R.string.music_p2_album)
    val artistLabel = stringResource(R.string.music_p2_artist)
    val yours = remember(liked, accountLiked, playlists, downloaded) { yourSongs(liked, accountLiked, downloaded, playlists) }
    // Null until they are first sorted out.
    val groups by produceState<List<MusicGroup>?>(null, yours) { value = withContext(Dispatchers.Default) { byAlbum(yours) + byArtist(yours) } }
    val items = remember(yours, groups, accountPlaylists, spotifyPlaylists, recents) {
        val recency = HashMap<String, Int>()
        recents.forEachIndexed { i, s -> recency.putIfAbsent(s.videoId, i) }
        val plays = runCatching { MusicListeningStore.topTracks(1000).associate { it.videoId to it.plays } }.getOrDefault(emptyMap())
        fun rec(songs: List<Song>) = songs.mapNotNull { recency[it.videoId] }.minOrNull() ?: Int.MAX_VALUE
        fun played(songs: List<Song>) = songs.sumOf { plays[it.videoId] ?: 0 }
        val list = ArrayList<LibItem>()
        playlists.forEach { p ->
            val songs = p.songs.map { it.toSong() }
            list += LibItem("pl:" + p.id, LibKind.PLAYLIST, p.name, "$playlistLabel · ${songs.size}", songs.firstOrNull()?.thumbnailUrl,
                youtube = false, recency = rec(songs), plays = played(songs), open = { onOpenPlaylist(p) }, browse = { songs }, pin = MusicHomePin.of(p))
        }
        accountPlaylists.forEach { p ->
            list += LibItem("yt:" + p.id, LibKind.PLAYLIST, p.title, listOfNotNull(playlistLabel, p.count?.toString()).joinToString(" · "), p.thumbnailUrl,
                youtube = true, recency = Int.MAX_VALUE - 1, plays = 0, open = { onOpenAccountPlaylist(p) },
                browse = { musicBrowseSongs("account:playlist:" + p.id) },
                pin = MusicHomePin.of("account:playlist:" + p.id, p.title, playlistLabel, p.thumbnailUrl))
        }
        spotifyPlaylists.forEach { p ->
            val page = SPOTIFY_PAGE_PREFIX + p.id
            list += LibItem("sp:" + p.id, LibKind.PLAYLIST, p.name, listOfNotNull(playlistLabel, p.owner).joinToString(" · "), p.imageUrl,
                youtube = false, spotify = true, recency = Int.MAX_VALUE - 1, plays = 0, open = { onOpenSpotifyPlaylist(p) },
                pin = MusicHomePin.of(page, p.name, p.line, p.imageUrl))
        }
        groups.orEmpty().forEach { g ->
            val artist = g.type == BrowseType.ARTIST
            list += LibItem(g.pageId, if (artist) LibKind.ARTIST else LibKind.ALBUM, g.name,
                if (artist) artistLabel else listOfNotNull(albumLabel, g.artist.takeIf { it.isNotBlank() }).joinToString(" · "), g.picture,
                youtube = null, recency = rec(g.songs), plays = played(g.songs), open = { onOpenGroup(g) }, browse = { g.songs }, single = g.songs.size < 2)
        }
        yours.forEach { s ->
            list += LibItem("so:" + s.videoId, LibKind.SONG, s.title, s.artist, s.thumbnailUrl,
                youtube = s.localUri.isNullOrBlank() && s.videoId in accountIds, recency = recency[s.videoId] ?: Int.MAX_VALUE,
                plays = plays[s.videoId] ?: 0, open = {}, song = s)
        }
        list
    }
    val shown = remember(items, chip, sort) {
        val filtered = items.filter { i ->
            when (chip) {
                null -> i.kind != LibKind.SONG && !i.single
                LibChip.PLAYLISTS -> i.kind == LibKind.PLAYLIST
                LibChip.SONGS -> i.kind == LibKind.SONG
                LibChip.ALBUMS -> i.kind == LibKind.ALBUM
                LibChip.ARTISTS -> i.kind == LibKind.ARTIST
            }
        }
        when (sort) {
            LibSort.RECENT -> filtered.sortedBy { it.recency }
            LibSort.AZ -> filtered.sortedBy { it.title.lowercase() }
            LibSort.MOST -> filtered.sortedByDescending { it.plays }
        }
    }
    val shownSongs = shown.mapNotNull { it.song }
    val cover = rememberMusicCoverSize()
    val listening = remember(recents) { MusicListening.read() }

    Column(modifier.fillMaxSize().padding(horizontal = musicEdge(), vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(if (upright) 16.dp else NuvioTheme.spacing.none)) {
        val chips: @Composable () -> Unit = {
            LibChip.entries.forEach { c ->
                MusicSubTab(stringResource(c.label), selected = chip == c, onClick = { chip = if (chip == c) null else c })
            }
        }
        val viewLabel = stringResource(if (grid) R.string.music_lib_show_list else R.string.music_lib_show_grid)
        // An upright phone has one line: the rest is in More.
        if (upright) MobileTopLine(
            buttons = { MenuButton({ choosing = true }) { place, open -> MusicRoundButton(Icons.Filled.MoreVert, stringResource(R.string.mobile_more), open, place) } },
            tabs = chips
        ) else MusicNamed { MusicTextAndActions(
            text = { width -> Row(width.mobileScrollX(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) { chips() } },
            actions = {
                MenuButton({ sorting = true }) { place, open -> MusicButton(stringResource(sort.label), open, place, icon = Icons.Filled.SwapVert) }
                MusicRoundButton(if (grid) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView, viewLabel, onClick = { grid = !grid })
                MusicRoundButton(Icons.Filled.Add, stringResource(R.string.music_action_new_playlist), onClick = onCreatePlaylist)
            }
        ) }
        if (choosing) MuiMenu(
            title = stringResource(R.string.music_tab_library),
            items = listOf(MuiItem(stringResource(R.string.music_action_new_playlist)) { choosing = false; onCreatePlaylist() }) +
                // Songs are always a list.
                (if (chip == LibChip.SONGS) emptyList() else listOf(MuiItem(viewLabel) { choosing = false; grid = !grid })) +
                MuiItem(stringResource(R.string.music_lib_sort), header = true) {} +
                LibSort.entries.map { MuiItem(stringResource(it.label), selected = it == sort) { sort = it; choosing = false } },
            onClose = { choosing = false },
        )

        val gridState = rememberLazyGridState()
        LazyVerticalGrid(
            state = gridState,
            columns = if (grid && chip != LibChip.SONGS) GridCells.Adaptive(cover) else GridCells.Fixed(1),
            modifier = Modifier.fillMaxWidth().weight(1f).muiGlowRoom().listTopFade(gridState),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalArrangement = Arrangement.spacedBy(if (grid) 20.dp else 6.dp),
            contentPadding = muiGlowPadding(bottom = 32.dp),
        ) {
            if (chip == null || chip == LibChip.PLAYLISTS) item(key = "pins", span = { GridItemSpan(maxLineSpan) }) {
                val pins: @Composable (Modifier) -> Unit = { width ->
                    PinCard(width, Icons.Filled.Favorite, MusicPalette.accent, stringResource(R.string.music_p2_liked_songs),
                        pluralStringResource(R.plurals.music_dl_songs, likedAll.size, likedAll.size) + " · " + stringResource(com.nuvio.tv.mobile.touchHint(R.string.music_lib_liked_where, R.string.music_lib_liked_where_device)), onClick = onOpenLiked)
                    PinCard(width, Icons.Filled.Download, MusicPalette.accent.copy(alpha = 0.7f), stringResource(R.string.music_dl_downloaded),
                        pluralStringResource(R.plurals.music_dl_songs, downloads.items.size, downloads.items.size) + " · " + stringResource(R.string.music_lib_offline),
                        onClick = onOpenLocal)
                    PinCard(width, Icons.Filled.History, MusicPalette.error, stringResource(R.string.music_lib_history), stringResource(R.string.music_lib_history_sub), onClick = onOpenHistory)
                }
                if (upright) Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) { pins(Modifier) }
                else Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { pins(Modifier.weight(1f)) }
            }
            if (chip == null && listening != null) item(key = "listening", span = { GridItemSpan(maxLineSpan) }) {
                ListeningStats(listening, onOpenArtist, onPlay = { top -> onPlay(listOf((recents + likedAll).firstOrNull { it.videoId == top.videoId } ?: top), 0) }, onHistory = onOpenHistory)
            }
            if (shown.isEmpty() && (groups != null || chip == LibChip.PLAYLISTS || chip == LibChip.SONGS)) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                MuiText(stringResource(R.string.music_lib_empty), size = 14, color = MusicPalette.textSecondary, maxLines = 3)
            }
            items(shown, key = { it.key }) { item ->
                val song = item.song
                val long: (() -> Unit)? = when {
                    song != null -> ({ songMenu = song })
                    item.browse != null || item.pin != null -> ({ menuFor = item })
                    else -> null
                }
                val click: () -> Unit = if (song != null) ({
                    onPlay(shownSongs, shownSongs.indexOfFirst { it.videoId == song.videoId }.coerceAtLeast(0))
                }) else item.open
                if (grid && chip != LibChip.SONGS) LibCard(item, cover, onLong = long, onClick = click) else LibRow(item, onLong = long, onClick = click)
            }
        }
    }

    if (sorting) MuiMenu(
        title = stringResource(R.string.music_lib_sort),
        items = LibSort.entries.map { MuiItem(stringResource(it.label), selected = it == sort) { sort = it; sorting = false } },
        focusIndex = sort.ordinal,
        onClose = { sorting = false },
    )
    menuFor?.let { item ->
        MusicCollectionMenu(
            title = item.title,
            subtitle = item.sub,
            onOpen = item.open,
            onPlay = if (item.browse != null) ({ songs -> onPlay(songs, 0) }) else null,
            loadSongs = item.browse,
            onClose = { menuFor = null },
            pin = item.pin,
        )
    }
    songMenu?.let { song ->
        MusicSongMenu(
            song,
            onPlay = { onPlay(shownSongs, shownSongs.indexOfFirst { it.videoId == song.videoId }.coerceAtLeast(0)) },
            onClose = { songMenu = null },
        )
    }
}

@Composable
private fun PinCard(modifier: Modifier, icon: ImageVector, color: Color, title: String, sub: String, onClick: () -> Unit) {
    MuiFocusBox(modifier, scale = 1f, ring = false, onClick = onClick) { focused ->
        Row(
            Modifier.fillMaxWidth().height(92.dp).musicHighlight(focused, RoundedCornerShape(16.dp), MusicPalette.surfaceRaised).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(color), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = musicInkOn(color), modifier = Modifier.size(28.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MuiText(title, size = 17, strong = true)
                MuiText(sub, size = 13, color = MusicPalette.textSecondary)
            }
        }
    }
}

/** Where a song or list is from. On a phone only what is from elsewhere is marked. */
@Composable
private fun Badge(youtube: Boolean?, spotify: Boolean = false) {
    if (youtube == null) return
    if (!youtube && !spotify && rememberIsPhoneDevice()) return
    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(MusicPalette.text.copy(alpha = 0.8f)).padding(horizontal = 5.dp, vertical = 1.dp)) {
        MuiText(if (spotify) "Spotify" else stringResource(if (youtube) R.string.music_lib_badge_yt else R.string.music_lib_badge_tv), size = 10, strong = true, color = MusicPalette.background)
    }
}

@Composable
private fun LibCard(item: LibItem, cover: Dp, onLong: (() -> Unit)?, onClick: () -> Unit) {
    val corner = if (item.kind == LibKind.ARTIST) cover / 2 else com.nuvio.tv.ui.components.pageCorner(NuvioTheme.radii.md)
    MuiFocusBox(Modifier.width(cover), scale = 1f, onLong = onLong, onClick = onClick, ring = false) { focused ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MusicArtwork(
                url = item.art,
                name = item.title,
                modifier = Modifier.size(cover).nuvioTileLook(focused, RoundedCornerShape(corner)),
                cornerRadius = corner, artworkPx = 480
            )
            MuiText(item.title, size = 15, strong = true)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Badge(item.youtube, item.spotify)
                MuiText(item.sub, size = 13, color = MusicPalette.textSecondary)
            }
        }
    }
}

@Composable
private fun LibRow(item: LibItem, onLong: (() -> Unit)?, onClick: () -> Unit) {
    val round = item.kind == LibKind.ARTIST
    MuiFocusBox(Modifier.fillMaxWidth(), scale = 1f, ring = false, onLong = onLong, onClick = onClick) { focused ->
        Row(
            Modifier.fillMaxWidth().height(64.dp).musicHighlight(focused, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            MusicArtwork(url = item.art, modifier = Modifier.size(48.dp), cornerRadius = if (round) 24.dp else 8.dp, iconSize = 20.dp, name = item.title)
            Column(Modifier.weight(1f)) {
                MuiText(item.title, size = 15, strong = true)
                MuiText(item.sub, size = 13, color = MusicPalette.textSecondary)
            }
            Badge(item.youtube, item.spotify)
        }
    }
}

private enum class SongSort(val label: Int) { ADDED(R.string.music_lib_sort_added), TITLE(R.string.music_lib_sort_title), ARTIST(R.string.music_lib_sort_artist) }
private enum class SongFilter(val label: Int) { ALL(R.string.music_lib_all), YOUTUBE(R.string.music_lib_youtube), TV(R.string.music_lib_this_tv), DOWNLOADED(R.string.music_dl_downloaded) }
/** On a phone "This TV" is the phone itself. */
private val SongFilter.shownLabel get() = if (this == SongFilter.TV) touchHint(label, R.string.iptv_storage_this_device) else label
/** From this width on, in dp, a phone has room for a full Play button beside the song list's five round ones. */
private const val ROOMY_PHONE = 400

/** What you listen to, counted on this TV: the numbers over Library. */
internal class MusicListening(val plays: Int, val artists: Int, val topArtist: MusicArtistListen?, val topSong: MusicTrackListen?) {
    companion object {
        /** Null until something has been heard. */
        fun read(): MusicListening? = runCatching {
            MusicListeningStore.let { MusicListening(it.totalPlays, it.artistCount, it.topArtists(1).firstOrNull(), it.topTracks(1).firstOrNull()) }
        }.getOrNull()?.takeIf { it.plays > 0 }
    }
}

/** Library's listening numbers as four tiles: plays and artists open History, the top artist their page, the top song plays. */
@Composable
internal fun ListeningStats(stats: MusicListening, onOpenArtist: (Song) -> Unit, onPlay: (Song) -> Unit, onHistory: () -> Unit) {
    val tiles: @Composable (Modifier) -> Unit = { width ->
        StatTile(width, stringResource(R.string.music_stat_plays), stats.plays.toString(), onHistory)
        StatTile(width, stringResource(R.string.music_stat_artists), stats.artists.toString(), onHistory)
        stats.topArtist?.let { top ->
            StatTile(width, stringResource(R.string.music_stat_top_artist), top.name) {
                onOpenArtist(Song(videoId = "", title = top.name, artist = top.name, thumbnailUrl = null, artistId = top.artistId))
            }
        }
        stats.topSong?.let { top ->
            StatTile(width, stringResource(R.string.music_stat_top_song), top.title) {
                onPlay(Song(videoId = top.videoId, title = top.title, artist = top.artist, thumbnailUrl = null, artistId = top.artistId))
            }
        }
    }
    if (rememberIsMobileView()) Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) { tiles(Modifier) }
    else Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { tiles(Modifier.weight(1f)) }
}

@Composable
private fun StatTile(modifier: Modifier, label: String, value: String, onClick: () -> Unit) {
    MuiFocusBox(modifier, scale = 1f, ring = false, onClick = onClick) { focused ->
        Column(
            Modifier.fillMaxWidth().musicHighlight(focused, RoundedCornerShape(16.dp), MusicPalette.surfaceRaised).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MuiText(label, size = 13, color = MusicPalette.textSecondary)
            MuiText(value, size = 20, strong = true)
        }
    }
}

/** The songs liked on this TV and in the YouTube account, each once. */
internal fun allLiked(liked: List<Song>, accountLiked: List<Song>): List<Song> {
    // A Spotify song that didn't play yet has another id than the account's: those are told by their names.
    val named = if (accountLiked.isEmpty()) emptySet() else liked.filter { it.isUnmatchedSpotify }.mapTo(HashSet()) { MusicMatchKeys.song(it.title, it.artist) }
    val account = if (named.isEmpty()) accountLiked else accountLiked.filter { MusicMatchKeys.song(it.title, it.artist) !in named }
    return (liked + account).distinctBy { it.videoId }
}

/** Liked Songs, opened from Library and from Home's card. */
@Composable
internal fun MusicLikedSongsScreen(
    liked: List<Song>,
    accountLiked: List<Song>,
    onBack: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    pageArt: MusicPageArt,
    modifier: Modifier = Modifier,
) {
    val accountIds = remember(accountLiked) { accountLiked.map { it.videoId }.toSet() }
    SongListPage(
        title = stringResource(R.string.music_p2_liked_songs),
        icon = Icons.Filled.Favorite,
        tint = MusicPalette.accent,
        songs = remember(liked, accountLiked) { allLiked(liked, accountLiked) },
        isYoutube = { it.videoId in accountIds },
        onBack = onBack,
        onPlay = onPlay,
        pageArt = pageArt,
        modifier = modifier,
    )
}

/** The songs played last, laid out like Liked Songs. */
@Composable
internal fun MusicHistoryScreen(recents: List<Song>, onBack: () -> Unit, onPlay: (List<Song>, Int) -> Unit, pageArt: MusicPageArt, modifier: Modifier = Modifier) = SongListPage(
    title = stringResource(R.string.music_lib_history),
    icon = Icons.Filled.History,
    tint = MusicPalette.error,
    songs = recents,
    isYoutube = { it.localUri.isNullOrBlank() },
    onBack = onBack,
    onPlay = onPlay,
    pageArt = pageArt,
    modifier = modifier,
)

/** One song list (Liked Songs, History), laid out like a playlist, with Search, Sort and filters by where the songs are. */
@Composable
private fun SongListPage(
    title: String,
    icon: ImageVector,
    tint: Color,
    songs: List<Song>,
    isYoutube: (Song) -> Boolean,
    onBack: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    pageArt: MusicPageArt,
    modifier: Modifier,
) {
    val downloads by MusicDownloads.state.collectAsState()
    val playing by rememberPlayingSong()
    val saved = remember(downloads.items) { downloads.completed.map { it.videoId }.toSet() }
    var filter by rememberSaveable { mutableStateOf(SongFilter.ALL) }
    var sort by rememberSaveable { mutableStateOf(SongSort.ADDED) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    var filtering by remember { mutableStateOf(false) }
    val upright = rememberIsMobileView()
    val list = remember(songs, filter, sort, query, saved) {
        val q = query.trim().lowercase()
        songs.filter { s ->
            when (filter) {
                SongFilter.ALL -> true
                SongFilter.YOUTUBE -> isYoutube(s)
                SongFilter.TV -> !isYoutube(s)
                SongFilter.DOWNLOADED -> s.videoId in saved
            } && (q.isEmpty() || s.title.lowercase().contains(q) || s.artist.lowercase().contains(q))
        }.let { l ->
            when (sort) {
                SongSort.ADDED -> l
                SongSort.TITLE -> l.sortedBy { it.title.lowercase() }
                SongSort.ARTIST -> l.sortedBy { it.artist.lowercase() }
            }
        }
    }
    // What you are likely to play next is ready by then.
    LaunchedEffect(list.firstOrNull()?.title, query, sort, filter) { MusicSpotify.lookAhead(list, withLink = query.isNotBlank()) }
    val minutes = remember(songs) {
        songs.sumOf { s ->
            s.durationText?.split(':')?.mapNotNull { it.trim().toIntOrNull() }?.fold(0) { acc, n -> acc * 60 + n } ?: 0
        } / 60
    }
    val columns = rememberTrackColumns(songs)
    val playFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val firstSong = remember { FocusRequester() }
    val sortFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    pageArt.Show(photo = null, tint = tint, list = listState, onBack = onBack)
    LaunchedEffect(Unit) {
        focusSoon(if (list.isEmpty()) backFocus else playFocus)
    }
    val page = Modifier.padding(horizontal = musicEdge())
    MusicHeaderScroll(listState, pageArt) { LazyColumn(
        modifier.fillMaxSize().listTopFade(listState),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
    ) {
        item(key = "header") {
            MusicCollectionHeader(
                kind = stringResource(R.string.music_tab_library),
                title = title,
                line = listOfNotNull(
                    pluralStringResource(R.plurals.music_dl_songs, songs.size, songs.size),
                    minutes.takeIf { it > 0 }?.let { if (it >= 60) "${it / 60} h ${it % 60} min" else "$it min" },
                ).joinToString(" · "),
                description = "",
                pageArt = pageArt,
                onBack = onBack,
                backFocus = backFocus,
                playFocus = playFocus,
                firstSong = firstSong,
                cover = { size -> MusicCollectionCover(size, title, url = null, icon = icon, tint = tint) },
            ) {
                if (list.isNotEmpty()) {
                    MusicPlayButtons(playFocus, compact = upright && LocalConfiguration.current.screenWidthDp < ROOMY_PHONE, onPlay = { onPlay(list, 0) }, onShuffle = { onPlay(list.shuffled(), 0) })
                    MusicDownloadAllButton(list)
                }
                MusicRoundButton(Icons.Filled.Search, stringResource(R.string.music_lib_search), active = query.isNotBlank(), onClick = { searching = true })
                // Elsewhere these two are over the list.
                if (upright) MenuButton({ sorting = true }) { place, open ->
                    MusicRoundButton(Icons.Filled.SwapVert, stringResource(R.string.music_lib_sort), open, place)
                }
                if (upright) MenuButton({ filtering = true }) { place, open ->
                    MusicRoundButton(Icons.Filled.FilterList, stringResource(R.string.sources_title), open, place, active = filter != SongFilter.ALL)
                }
            }
        }
        if (!upright) item(key = "filters") {
            MusicTextAndActions(
                modifier = page.padding(bottom = 8.dp).focusProperties {
                    onExit = {
                        if (requestedFocusDirection == FocusDirection.Down) firstSong.tryRequestFocus()
                        else if (requestedFocusDirection == FocusDirection.Up) playFocus.tryRequestFocus() || backFocus.tryRequestFocus()
                    }
                }.focusGroup(),
                text = { width ->
                    Row(width.mobileScrollX(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                        SongFilter.entries.forEach { f ->
                            MusicSubTab(stringResource(f.shownLabel), selected = filter == f, onClick = { filter = f })
                        }
                    }
                },
                actions = {
                    MenuButton({ sorting = true }) { place, open ->
                        MusicButton(stringResource(R.string.music_lib_sorted_by, stringResource(sort.label)), open, place.focusRequester(sortFocus), icon = Icons.Filled.SwapVert)
                    }
                }
            )
        }
        if (list.isEmpty()) item(key = "none") { MuiText(stringResource(R.string.music_lib_no_match), size = 14, color = MusicPalette.textSecondary, modifier = page) }
        else if (columns != null) item(key = "columns") { MusicTrackColumnNames(columns, page) }
        itemsIndexed(list, key = { i, s -> s.videoId + "#" + i }) { i, s ->
            MusicTrackRow(
                song = s,
                index = i,
                isCurrent = playing.videoId == s.videoId,
                isPlaying = playing.running && playing.videoId == s.videoId,
                onClick = { onPlay(list, i) },
                columns = columns,
                // Up from the list is its sort menu, at the end of the line over it.
                modifier = musicSongRow().then(if (i == 0) Modifier.focusRequester(firstSong).focusProperties { if (!upright) up = sortFocus } else Modifier),
                numbered = !upright,
                cover = if (upright) 52.dp else 44.dp,
                trailing = {
                    if (s.videoId in saved) MuiText("✓", size = 14, color = MusicPalette.accent, strong = true)
                    Badge(isYoutube(s))
                },
            )
        }
    } }
    if (sorting) MuiMenu(
        title = stringResource(R.string.music_lib_sort),
        items = SongSort.entries.map { MuiItem(stringResource(it.label), selected = it == sort) { sort = it; sorting = false } },
        focusIndex = sort.ordinal,
        onClose = { sorting = false },
    )
    if (filtering) MuiMenu(
        title = stringResource(R.string.sources_title),
        items = SongFilter.entries.map { MuiItem(stringResource(it.shownLabel), selected = it == filter) { filter = it; filtering = false } },
        focusIndex = filter.ordinal,
        onClose = { filtering = false },
    )
    if (searching) MuiTextPrompt(
        title = stringResource(R.string.music_lib_search),
        initial = query,
        onDone = { query = it; searching = false },
        onClose = { searching = false },
    )
}
