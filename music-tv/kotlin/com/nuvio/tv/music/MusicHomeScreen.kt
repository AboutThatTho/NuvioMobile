/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicHomeScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import androidx.compose.ui.res.stringResource
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import com.nuvio.tv.R
import com.nuvio.tv.radio.RadioLibrary
import com.nuvio.tv.radio.RadioMusicHomeRow
import com.nuvio.tv.radio.prepareRadio
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.core.util.knownText
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.ui.util.spokenHeading

@Composable
internal fun MusicHomeScreen(
    state: MusicHomeState,
    onShelfItemClick: (HomeShelf, Int) -> Unit,
    onHeroDetails: (ShelfItem) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    recentSongs: List<Song> = emptyList(),
    localPlaylists: List<StoredPlaylist> = emptyList(),
    accountPlaylists: List<MusicAccountPlaylist> = emptyList(),
    geminiPicks: GeminiMusicPicks = GeminiMusicPicks(),
    geminiGenerating: Boolean = false,
    homeRows: MusicHomeRowConfig = MusicHomeRowConfig(),
    onPlayCurated: (List<Song>, Int) -> Unit = { _, _ -> },
    onPlayMix: (MusicCuratedMix) -> Unit = {},
    onOpenLocalPlaylist: (StoredPlaylist) -> Unit = {},
    onOpenAccountPlaylist: (MusicAccountPlaylist) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val hasPersonal = !state.curation.isEmpty || recentSongs.isNotEmpty() ||
        localPlaylists.isNotEmpty() || accountPlaylists.isNotEmpty() || !geminiPicks.isEmpty
    when {
        state.loading && state.shelves.isEmpty() && !hasPersonal ->
            MusicLoading(modifier.fillMaxSize())
        state.error != null && state.shelves.isEmpty() && !hasPersonal ->
            MusicErrorState(state.error, onRetry, modifier)
        state.shelves.isEmpty() && !hasPersonal -> MusicEmptyState(
            title = stringResource(R.string.music_p2_no_music_yet),
            message = stringResource(R.string.music_p2_the_music_service_didn_t),
            modifier = modifier,
            onRetry = onRetry
        )
        else -> MusicHomeFeed(
            state = state,
            onShelfItemClick = onShelfItemClick,
            onHeroDetails = onHeroDetails,
            onLoadMore = onLoadMore,
            recentSongs = recentSongs,
            localPlaylists = localPlaylists,
            accountPlaylists = accountPlaylists,
            geminiPicks = geminiPicks,
            geminiGenerating = geminiGenerating,
            homeRows = homeRows,
            onPlayCurated = onPlayCurated,
            onPlayMix = onPlayMix,
            onOpenLocalPlaylist = onOpenLocalPlaylist,
            onOpenAccountPlaylist = onOpenAccountPlaylist,
            modifier = modifier
        )
    }
}

@Composable
private fun MusicHomeFeed(
    state: MusicHomeState,
    onShelfItemClick: (HomeShelf, Int) -> Unit,
    onHeroDetails: (ShelfItem) -> Unit,
    onLoadMore: () -> Unit,
    recentSongs: List<Song>,
    localPlaylists: List<StoredPlaylist>,
    accountPlaylists: List<MusicAccountPlaylist>,
    geminiPicks: GeminiMusicPicks,
    geminiGenerating: Boolean,
    homeRows: MusicHomeRowConfig,
    onPlayCurated: (List<Song>, Int) -> Unit,
    onPlayMix: (MusicCuratedMix) -> Unit,
    onOpenLocalPlaylist: (StoredPlaylist) -> Unit,
    onOpenAccountPlaylist: (MusicAccountPlaylist) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, state.shelves.size) {
        if (nearEnd) onLoadMore()
    }

    val heroShelf = state.shelves.firstOrNull { it.items.isNotEmpty() }
    val heroItem = heroShelf?.items?.firstOrNull()
    val curatedIds = remember(state.curation) {
        buildSet {
            addAll(state.curation.quickPicks.map { it.videoId })
            state.curation.dailyMixes.forEach { addAll(it.tracks.map { track -> track.videoId }) }
            addAll(state.curation.onRepeat.map { it.videoId })
            state.curation.because.forEach { addAll(it.tracks.map { track -> track.videoId }) }
            addAll(state.curation.forgotten.map { it.videoId })
        }
    }
    val context = LocalContext.current
    remember(context) { MusicHomePins.init(context); prepareRadio(context) }
    val pins by MusicHomePins.pins.collectAsState()
    val stationFavorites by RadioLibrary.favorites.collectAsState()
    val stationRecents by RadioLibrary.recents.collectAsState()
    val hasStations = stationFavorites.isNotEmpty() || stationRecents.isNotEmpty()
    val jumpBackSongs = recentSongs.filterNot { it.videoId in curatedIds }

    // The feed fills in over a few moments: Jump back in can arrive before the hero, Quick picks and the daily
    // mixes. The list keeps its place on whatever was first, so it opened scrolled down past them. Until you press
    // a key in the feed, go back to the top whenever something new lands above.
    var feedUsed by remember { mutableStateOf(false) }
    val rows = homeRows.visibleRows()
    val topSections = listOf(heroItem != null) + rows.map { row ->
        when (row) {
            MusicHomeRow.PINS -> pins.isNotEmpty()
            MusicHomeRow.QUICK_PICKS -> state.curation.quickPicks.isNotEmpty()
            MusicHomeRow.DAILY_MIXES -> state.curation.dailyMixes.isNotEmpty()
            MusicHomeRow.JUMP_BACK -> jumpBackSongs.isNotEmpty()
            MusicHomeRow.PLAYLISTS -> localPlaylists.isNotEmpty()
            else -> false
        }
    }
    LaunchedEffect(topSections) {
        if (!feedUsed && listState.firstVisibleItemIndex + listState.firstVisibleItemScrollOffset > 0) listState.scrollToItem(0)
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().listTopFade(listState).onPreviewKeyEvent { feedUsed = true; false },
        contentPadding = PaddingValues(top = 22.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        if (heroShelf != null && heroItem != null) {
            item(key = "hero") {
                MusicHero(
                    shelf = heroShelf,
                    item = heroItem,
                    onClick = { onHeroDetails(heroItem) },
                    onPlay = {
                        // A card that carries a playlist/mix id opens as that full queue;
                        // [onShelfItemClick] also plays a plain track card directly.
                        onShelfItemClick(heroShelf, 0)
                    }
                )
            }
        }
        val curation = state.curation
        rows.forEach { row ->
            when (row) {
                MusicHomeRow.PINS -> if (pins.isNotEmpty()) {
                    item(key = "your-music") { MusicPinsRow(pins) }
                }
                MusicHomeRow.RADIO -> if (hasStations) {
                    item(key = "radio-stations") { RadioMusicHomeRow(onPlayed = {}) }
                }
                MusicHomeRow.QUICK_PICKS -> if (curation.quickPicks.isNotEmpty()) {
                    item(key = "curated-quick") {
                        MusicCuratedSongsRow(
                            title = stringResource(R.string.music_home_quick_picks),
                            subtitle = stringResource(R.string.music_home_quick_picks_sub),
                            songs = curation.quickPicks,
                            onPlay = onPlayCurated
                        )
                    }
                }
                MusicHomeRow.DAILY_MIXES -> if (curation.dailyMixes.isNotEmpty()) {
                    item(key = "curated-mixes") {
                        MusicCuratedMixesRow(
                            title = stringResource(R.string.music_home_daily_mixes),
                            subtitle = stringResource(R.string.music_home_daily_mixes_sub),
                            mixes = curation.dailyMixes, onPlay = onPlayMix
                        )
                    }
                }
                MusicHomeRow.JUMP_BACK -> if (jumpBackSongs.isNotEmpty()) {
                    item(key = "curated-recents") {
                        MusicCuratedSongsRow(
                            title = stringResource(R.string.music_home_jump_back),
                            songs = jumpBackSongs,
                            onPlay = onPlayCurated
                        )
                    }
                }
                MusicHomeRow.ON_REPEAT -> if (curation.onRepeat.isNotEmpty()) {
                    item(key = "curated-repeat") {
                        MusicCuratedSongsRow(
                            title = stringResource(R.string.music_home_on_repeat),
                            subtitle = stringResource(R.string.music_home_on_repeat_sub),
                            songs = curation.onRepeat,
                            onPlay = onPlayCurated
                        )
                    }
                }
                MusicHomeRow.BECAUSE -> curation.because.forEachIndexed { index, feed ->
                    item(key = "curated-because-$index") {
                        MusicCuratedSongsRow(
                            title = knownText(feed.title),
                            songs = feed.tracks,
                            onPlay = onPlayCurated
                        )
                    }
                }
                MusicHomeRow.FORGOTTEN -> if (curation.forgotten.isNotEmpty()) {
                    item(key = "curated-forgotten") {
                        MusicCuratedSongsRow(
                            title = stringResource(R.string.music_home_forgotten),
                            subtitle = stringResource(R.string.music_home_forgotten_sub),
                            songs = curation.forgotten,
                            onPlay = onPlayCurated
                        )
                    }
                }
                MusicHomeRow.GEMINI_TRACKS -> if (geminiPicks.tracks.isNotEmpty()) {
                    item(key = "gemini-tracks") {
                        MusicCuratedSongsRow(
                            title = stringResource(R.string.music_gemini_picks_title),
                            subtitle = stringResource(R.string.music_gemini_picks_subtitle),
                            songs = geminiPicks.tracks,
                            onPlay = onPlayCurated
                        )
                    }
                }
                MusicHomeRow.GEMINI_ALBUMS -> if (geminiPicks.albums.isNotEmpty()) {
                    item(key = "gemini-albums") {
                        MusicCuratedMixesRow(
                            title = stringResource(R.string.music_gemini_albums_title), subtitle = null,
                            mixes = geminiPicks.albums, onPlay = onPlayMix
                        )
                    }
                }
                MusicHomeRow.PLAYLISTS -> if (localPlaylists.isNotEmpty()) {
                    item(key = "curated-playlists") {
                        MusicCuratedPlaylistsRow(
                            playlists = localPlaylists,
                            onOpen = onOpenLocalPlaylist
                        )
                    }
                }
                MusicHomeRow.ACCOUNT_PLAYLISTS -> if (accountPlaylists.isNotEmpty()) {
                    item(key = "curated-account-playlists") {
                        MusicCuratedAccountPlaylistsRow(
                            playlists = accountPlaylists,
                            onOpen = onOpenAccountPlaylist
                        )
                    }
                }
            }
        }
        if (geminiGenerating) {
            item(key = "gemini-building") {
                Text(
                    text = stringResource(R.string.music_gemini_generating),
                    color = MusicPalette.textSecondary,
                    fontSize = MusicType.Tiny,
                    modifier = Modifier.padding(horizontal = 26.dp)
                )
            }
        }
        if (state.curationLoading) {
            item(key = "curated-building") {
                Text(
                    text = stringResource(R.string.music_home_building),
                    color = MusicPalette.textSecondary,
                    fontSize = MusicType.Tiny,
                    modifier = Modifier.padding(horizontal = 26.dp)
                )
            }
        }
        if (state.shelves.isNotEmpty()) {
            item(key = "yt-header") {
                Text(
                    text = stringResource(R.string.music_home_from_youtube),
                    color = MusicPalette.textMuted,
                    fontSize = MusicType.Tiny,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = MusicType.LabelSpacing,
                    modifier = Modifier.padding(horizontal = 26.dp, vertical = 2.dp)
                )
            }
        }
        itemsIndexed(
            items = state.shelves,
            key = { index, shelf -> "${shelf.title}#$index" }
        ) { _, shelf ->
            MusicShelfRow(
                shelf = shelf,
                onItemClick = { _, index -> onShelfItemClick(shelf, index) }
            )
        }
        if (state.loadingMore) {
            item(key = "loading-more") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator(
                        color = MusicPalette.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

/** Your Music: what you pinned, newest first. OK plays it, hold OK opens its menu. */
@Composable
private fun MusicPinsRow(pins: List<MusicHomePin>) {
    val context = LocalContext.current
    MusicShelfRow(
        shelf = HomeShelf(
            title = stringResource(R.string.home_rows_music_pins_title),
            items = pins.map { ShelfItem(title = it.title, subtitle = it.subtitle, thumbnailUrl = it.imageUrl, videoId = it.key, browseId = null) }
        ),
        onItemClick = { _, index -> pins.getOrNull(index)?.let { MusicHomePins.play(context, it) } },
        onItemHold = { _, index ->
            pins.getOrNull(index)?.let { pin -> MusicItemMenu.openPin(pin, fromHome = false) { MusicHomePins.play(context, pin) } }
        }
    )
}

@Composable
internal fun MusicCuratedSongsRow(
    title: String,
    subtitle: String? = null,
    songs: List<Song>,
    onPlay: (List<Song>, Int) -> Unit
) {
    if (songs.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(title = title, subtitle = subtitle)
        Spacer(Modifier.height(10.dp))
        MusicCardRow(resetKey = songs, square = songs.any { !it.isVideo }) { first ->
            itemsIndexed(
                items = songs,
                key = { index, song -> "${song.videoId}#$index" }
            ) { index, song ->
                MusicCard(
                    modifier = if (index == 0) first else Modifier,
                    item = song.toCuratedShelfItem(),
                    onClick = { onPlay(songs, index) }
                )
            }
        }
    }
}

@Composable
private fun MusicCuratedMixesRow(
    title: String,
    subtitle: String?,
    mixes: List<MusicCuratedMix>,
    onPlay: (MusicCuratedMix) -> Unit
) {
    if (mixes.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(title = title, subtitle = subtitle)
        Spacer(Modifier.height(10.dp))
        MusicCardRow(resetKey = mixes) { first ->
            itemsIndexed(mixes, key = { _, mix -> mix.id }) { cardIndex, mix ->
                val cover = mix.tracks.firstOrNull()
                MusicCard(
                    modifier = if (cardIndex == 0) first else Modifier,
                    item = ShelfItem(
                        title = knownText(mix.name),
                        subtitle = mix.artists.joinToString(" · "),
                        thumbnailUrl = cover?.thumbnailUrl,
                        videoId = cover?.videoId,
                        browseId = mix.id,
                        isVideo = false
                    ),
                    onClick = { onPlay(mix) }
                )
            }
        }
    }
}

@Composable
private fun MusicCuratedPlaylistsRow(
    playlists: List<StoredPlaylist>,
    onOpen: (StoredPlaylist) -> Unit
) {
    if (playlists.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(title = stringResource(R.string.music_home_your_playlists))
        Spacer(Modifier.height(10.dp))
        MusicCardRow { first ->
            itemsIndexed(playlists, key = { _, playlist -> playlist.id }) { cardIndex, playlist ->
                MusicCard(
                    modifier = if (cardIndex == 0) first else Modifier,
                    item = ShelfItem(
                        title = playlist.name,
                        subtitle = pluralStringResource(
                            R.plurals.music_song_count,
                            playlist.songs.size,
                            playlist.songs.size
                        ),
                        thumbnailUrl = playlist.songs.firstOrNull()?.thumbnailUrl,
                        videoId = null,
                        browseId = playlist.id,
                        isVideo = false
                    ),
                    onClick = { onOpen(playlist) }
                )
            }
        }
    }
}

@Composable
private fun MusicCuratedAccountPlaylistsRow(
    playlists: List<MusicAccountPlaylist>,
    onOpen: (MusicAccountPlaylist) -> Unit
) {
    if (playlists.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(title = stringResource(R.string.music_home_from_account))
        Spacer(Modifier.height(10.dp))
        MusicCardRow { first ->
            itemsIndexed(playlists, key = { _, playlist -> playlist.id }) { cardIndex, playlist ->
                MusicCard(
                    modifier = if (cardIndex == 0) first else Modifier,
                    item = ShelfItem(
                        title = playlist.title,
                        subtitle = playlist.count?.let { count ->
                            pluralStringResource(R.plurals.music_song_count, count, count)
                        } ?: stringResource(R.string.music_screen_playlist),
                        thumbnailUrl = playlist.thumbnailUrl,
                        videoId = null,
                        browseId = "account:playlist:${playlist.id}",
                        isVideo = false
                    ),
                    onClick = { onOpen(playlist) }
                )
            }
        }
    }
}

private fun Song.toCuratedShelfItem(): ShelfItem = ShelfItem(
    title = title,
    subtitle = artist,
    thumbnailUrl = thumbnailUrl,
    videoId = videoId,
    browseId = null,
    isVideo = isVideo
)

@Composable
private fun MusicHero(
    shelf: HomeShelf,
    item: ShelfItem,
    onClick: () -> Unit,
    onPlay: () -> Unit
) {
    val colors = musicAuroraColors()
    val (first, second) = colors
    val shelfSubtitle = shelf.subtitle.withoutMusicServiceBrand()
    val heroSubtitle = item.subtitle.withoutMusicServiceBrand()

    // The big picture at the top shrinks with a smaller Interface size but never grows past its
    // normal size, so a bigger Interface size can't push the rows under it off the screen.
    val outer = androidx.compose.ui.platform.LocalDensity.current
    val grow = com.nuvio.tv.livetv.modern.ModernPrefs.sizeFactor.coerceAtLeast(1f)
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(outer.density / grow, outer.fontScale)
    ) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 26.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        first.copy(alpha = 0.34f),
                        MusicPalette.surface,
                        MusicPalette.background
                    )
                )
            )
            .border(1.dp, MusicLook.OnImage.copy(alpha = 0.08f), RoundedCornerShape(19.dp))
            .padding(horizontal = 18.dp, vertical = 18.dp)
    ) {
        // Artwork (with the record peeking out) and the text sit together as one group, centred in the hero,
        // instead of being split into two halves; on an upright phone one under the other.
        val upright = rememberIsMobileView()
        val art = if (rememberIsPhoneDevice()) 150.dp else 212.dp
        val picture: @Composable () -> Unit = {
            Box(
                Modifier.width(art * 1.2f),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    Modifier.size(art),
                    contentAlignment = Alignment.Center
                ) {
                    MusicVinyl(
                        colors = colors,
                        modifier = Modifier
                            .size(art * 0.88f)
                            .offset(x = art * 0.26f, y = art * 0.03f),
                        spinning = true
                    )
                    MusicArtwork(
                        url = item.thumbnailUrl,
                        name = item.title,
                        modifier = Modifier.size(art),
                        cornerRadius = 14.dp,
                        iconSize = 52.dp,
                        artworkPx = 1080
                    )
                }
            }
        }
        val words: @Composable (Modifier) -> Unit = { width ->
            Column(width) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MusicTag(
                        text = if (item.isVideo) stringResource(R.string.music_p2_video) else stringResource(R.string.music_p2_featured),
                        color = MusicPalette.accent
                    )
                    if (shelfSubtitle.isNotBlank()) {
                        MusicTag(shelfSubtitle)
                    }
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    text = item.title,
                    color = MusicPalette.text,
                    fontFamily = MusicDisplay,
                    fontSize = if (upright) MusicType.Display else MusicType.Hero,
                    lineHeight = MusicType.HeroLine,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.spokenHeading()
                )
                if (heroSubtitle.isNotBlank()) {
                    Spacer(Modifier.height(7.dp))
                    Text(
                        text = heroSubtitle,
                        color = MusicPalette.textSecondary,
                        fontSize = MusicType.Body,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(19.dp))
                MusicActions {
                    MusicButton(
                        icon = Icons.Default.PlayArrow,
                        label = if (item.videoId != null) stringResource(R.string.music_action_play) else stringResource(R.string.music_p2_open),
                        onClick = onPlay
                    )
                    if (item.browseId != null) {
                        MusicButton(
                            icon = Icons.Default.ChevronRight,
                            label = stringResource(R.string.music_p2_details),
                            onClick = onClick
                        )
                    }
                }
            }
        }
        if (upright) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            picture()
            words(Modifier.fillMaxWidth())
        } else Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(40.dp, Alignment.CenterHorizontally)
        ) {
            picture()
            words(Modifier.widthIn(max = 520.dp).weight(1f, fill = false))
        }
    }
    }
}

