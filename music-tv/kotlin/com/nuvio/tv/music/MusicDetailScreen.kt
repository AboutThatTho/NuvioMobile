/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicDetailScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music


import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeShelf
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.ui.util.tryRequestFocus

@Composable
internal fun MusicDetailScreen(
    state: MusicDetailState,
    onBack: () -> Unit,
    onPlay: (Int) -> Unit,
    onRetry: () -> Unit,
    onShelfItemClick: (HomeShelf, Int) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playback by MusicPlayer.state.collectAsState()
    val downloads by MusicDownloads.state.collectAsState()
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, state.songs.size) {
        if (nearEnd) onLoadMore()
    }
    val playFocus = remember { FocusRequester() }
    val firstTrackFocus = remember { FocusRequester() }
    val downloadable = state.songs.filter { it.videoId.isNotBlank() }
    val downloadedCount = downloadable.count { song ->
        downloads.entry(song.videoId)?.status == MusicDownloadStatus.COMPLETE
    }
    val downloadActive = downloadable.any { song ->
        downloads.starting.containsKey(song.videoId) ||
            downloads.entry(song.videoId)?.status == MusicDownloadStatus.DOWNLOADING ||
            downloads.entry(song.videoId)?.status == MusicDownloadStatus.QUEUED ||
            downloads.entry(song.videoId)?.status == MusicDownloadStatus.PAUSED
    }
    val allDownloaded = downloadable.isNotEmpty() &&
        downloadedCount == downloadable.size
    val downloadProgress = if (downloadable.isEmpty()) {
        0f
    } else {
        downloadable.sumOf { song ->
            val entry = downloads.entry(song.videoId)
            when (entry?.status) {
                MusicDownloadStatus.COMPLETE -> 1.0
                MusicDownloadStatus.DOWNLOADING,
                MusicDownloadStatus.PAUSED -> entry.progress.toDouble()
                else -> 0.0
            }
        }.div(downloadable.size).toFloat()
    }
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(state.browseId, state.loading) {
        if (!state.loading && state.songs.isNotEmpty()) {
            playFocus.tryRequestFocus()
        } else {
            // The card that opened this page is gone: hold the remote on Back while it loads, or if it can't.
            backFocus.tryRequestFocus()
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().listTopFade(listState),
        contentPadding = PaddingValues(top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "detail-header") {
            MusicDetailHeader(
                state = state,
                backFocus = backFocus,
                playFocus = playFocus,
                firstTrackFocus = firstTrackFocus,
                downloadedCount = downloadedCount,
                downloadActive = downloadActive,
                downloadProgress = downloadProgress,
                allDownloaded = allDownloaded,
                onBack = onBack,
                onPlay = { onPlay(0) },
                onDownload = {
                    if (!allDownloaded) {
                        MusicDownloads.downloadAll(downloadable.filter { song ->
                            downloads.entry(song.videoId)?.status !=
                                MusicDownloadStatus.COMPLETE
                        })
                    }
                }
            )
        }
        if (state.type == BrowseType.ARTIST &&
            !state.loading && state.error == null && state.songs.isNotEmpty()
        ) {
            item(key = "detail-popular") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 26.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.music_p2_popular),
                        color = MusicPalette.text,
                        fontFamily = MusicDisplay,
                        fontSize = MusicType.Large,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.spokenHeading()
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = state.songs.size.toString(),
                        color = MusicPalette.textMuted,
                        fontSize = MusicType.Small
                    )
                }
            }
        }
        when {
            state.loading -> item(key = "detail-loading") {
                MusicLoading(Modifier.fillMaxWidth().height(240.dp))
            }
            state.error != null -> item(key = "detail-error") {
                MusicErrorState(
                    message = state.error,
                    onRetry = onRetry,
                    modifier = Modifier.fillMaxWidth().height(260.dp)
                )
            }
            state.songs.isEmpty() && state.sections.isEmpty() -> item(key = "detail-empty") {
                MusicEmptyState(
                    title = stringResource(R.string.music_p2_nothing_to_play),
                    message = stringResource(R.string.music_p2_this_page_didn_t_list),
                    modifier = Modifier.fillMaxWidth().height(300.dp),
                    onRetry = onRetry
                )
            }
            state.songs.isEmpty() -> Unit
            else -> {
                itemsIndexed(
                    items = state.songs,
                    key = { index, song -> "${song.videoId}#$index" }
                ) { index, song ->
                    MusicTrackRow(
                        song = song,
                        index = index,
                        isCurrent = playback.song?.videoId == song.videoId,
                        isPlaying = playback.isPlaying && playback.song?.videoId == song.videoId,
                        onClick = { onPlay(index) },
                        modifier = Modifier
                            .padding(horizontal = 26.dp)
                            .then(
                                if (index == 0) Modifier.focusRequester(firstTrackFocus)
                                else Modifier
                            )
                    )
                }
                if (state.loadingMore) {
                    item(key = "detail-more") {
                        Box(
                            Modifier.fillMaxWidth().padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.material3.CircularProgressIndicator(
                                color = MusicPalette.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }
        }
        // An artist can have no top songs but still list releases and playlists.
        if (!state.loading && state.error == null && state.sections.isNotEmpty()) {
            item(key = "detail-sections") {
                Spacer(Modifier.height(18.dp))
            }
            itemsIndexed(
                items = state.sections,
                key = { index, shelf -> "s:${shelf.title}#$index" }
            ) { _, shelf ->
                MusicShelfRow(
                    shelf = shelf,
                    onItemClick = { _, index -> onShelfItemClick(shelf, index) },
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun MusicDetailHeader(
    state: MusicDetailState,
    backFocus: FocusRequester,
    playFocus: FocusRequester,
    firstTrackFocus: FocusRequester,
    downloadedCount: Int,
    downloadActive: Boolean,
    downloadProgress: Float,
    allDownloaded: Boolean,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    val animatedDownloadProgress by animateFloatAsState(
        targetValue = downloadProgress.coerceIn(0f, 1f),
        animationSpec = tween(360),
        label = "musicDetailDownloadProgress"
    )

    Column(Modifier.fillMaxWidth().padding(horizontal = 26.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MusicBackButton(onBack, Modifier.focusRequester(backFocus))
            Spacer(Modifier.size(14.dp))
            Text(
                text = when (state.type) {
                    BrowseType.ALBUM -> stringResource(R.string.music_p2_album)
                    BrowseType.ARTIST -> stringResource(R.string.music_p2_artist)
                    BrowseType.PLAYLIST -> stringResource(R.string.music_screen_playlist)
                    BrowseType.OTHER -> stringResource(R.string.music_nav_label)
                }.uppercase(),
                color = MusicPalette.textSecondary,
                fontSize = MusicType.Small,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(18.dp))
        val art = if (rememberIsPhoneDevice()) 150.dp else 236.dp
        val cover: @Composable () -> Unit = {
            MusicArtwork(
                url = state.thumbnailUrl,
                name = state.title,
                modifier = Modifier.size(art),
                cornerRadius = if (state.type == BrowseType.ARTIST) art / 2 else 16.dp,
                iconSize = 54.dp,
                artworkPx = 1080
            )
        }
        val words: @Composable (Modifier) -> Unit = { width ->
            Column(width) {
                Text(
                    text = state.title,
                    color = MusicPalette.text,
                    fontFamily = MusicDisplay,
                    fontSize = MusicType.Display,
                    lineHeight = MusicType.HeadingLine,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.spokenHeading()
                )
                val detailSubtitle = state.subtitle.withoutMusicServiceBrand()
                if (detailSubtitle.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = detailSubtitle,
                        color = MusicPalette.textSecondary,
                        fontSize = MusicType.Title,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.songs.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = pluralStringResource(R.plurals.music_track_count, state.songs.size, state.songs.size),
                        color = MusicPalette.textMuted,
                        fontSize = MusicType.Body
                    )
                }
                if ((state.type == BrowseType.ARTIST || state.type == BrowseType.ALBUM) &&
                    state.description.isNotBlank()
                ) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = state.description,
                        color = MusicPalette.textSecondary,
                        fontSize = MusicType.Small,
                        lineHeight = MusicType.SmallLine,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(22.dp))
                // Down goes to the first song, whichever button you are on.
                val toSongs = Modifier.onPreviewKeyEvent { event ->
                    event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && firstTrackFocus.tryRequestFocus()
                }
                MusicActions {
                    MusicButton(
                        icon = Icons.Default.PlayArrow,
                        label = stringResource(R.string.music_action_play),
                        modifier = Modifier.focusRequester(playFocus).then(toSongs),
                        onClick = onPlay
                    )
                    MusicButton(
                        icon = if (allDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                        label = when {
                            allDownloaded -> stringResource(R.string.music_p2_downloaded)
                            downloadActive -> {
                                val percent = (downloadProgress * 100).roundToInt()
                                if (percent > 0) {
                                    stringResource(R.string.music_dl_downloading_pct, percent)
                                } else {
                                    stringResource(R.string.music_p2_preparing)
                                }
                            }
                            downloadedCount > 0 -> stringResource(R.string.music_p2_download_rest)
                            else -> stringResource(R.string.music_p2_download_all)
                        },
                        modifier = toSongs,
                        active = allDownloaded,
                        progress = if (downloadActive) animatedDownloadProgress else null,
                        onClick = onDownload
                    )
                    val context = LocalContext.current
                    androidx.compose.runtime.remember(context) { MusicHomePins.init(context) }
                    val pins by MusicHomePins.pins.collectAsState()
                    MusicHomePin.of(state.browseId, state.title, state.subtitle, state.thumbnailUrl)?.let { pin ->
                        val pinned = pins.any { it.key == pin.key }
                        MusicButton(
                            icon = Icons.Default.PushPin,
                            label = stringResource(if (pinned) R.string.music_pinned else R.string.music_pin),
                            modifier = toSongs,
                            active = pinned,
                            onClick = { MusicHomePins.toggle(context, pin) }
                        )
                    }
                }
            }
        }
        if (rememberIsMobileView()) Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            cover()
            words(Modifier.fillMaxWidth())
        } else Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(30.dp)
        ) {
            cover()
            words(Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
    }
}
