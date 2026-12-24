/*
 * Nuvio One by zoga2o3-ops, samde and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicLibraryScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import com.nuvio.tv.ui.components.NuvioPageTop
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.ui.util.tryRequestFocus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R


@Composable
internal fun MusicLocalPlaylistScreen(
    playlist: StoredPlaylist,
    onBack: () -> Unit,
    onPlay: (Int) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playback by MusicPlayer.state.collectAsState()
    val songs = remember(playlist.songs) { playlist.songs.map { it.toSong() } }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(playlist.id) {
        withFrameNanos { }
        firstFocus.tryRequestFocus()
    }

    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().listTopFade(listState),
        contentPadding = PaddingValues(top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        item(key = "local-playlist-header") {
            NuvioPageTop(
                playlist.name,
                Modifier.padding(horizontal = 26.dp).padding(bottom = 12.dp),
                stringResource(R.string.music_library_playlist_label) + " \u2022 " + pluralStringResource(R.plurals.music_track_count, songs.size, songs.size),
                leading = { MusicBackButton(onBack) },
                actions = {
                    MusicButton(
                        icon = Icons.Default.PlayArrow,
                        label = stringResource(R.string.music_action_play),
                        modifier = Modifier.focusRequester(firstFocus),
                        onClick = { if (songs.isNotEmpty()) onPlay(0) }
                    )
                    MusicButton(
                        icon = Icons.Default.Delete,
                        label = stringResource(R.string.music_p2_delete_playlist),
                        onClick = onDelete
                    )
                }
            )
        }
        if (songs.isEmpty()) {
            item(key = "local-playlist-empty") {
                MusicEmptyState(
                    title = stringResource(R.string.music_p2_no_songs_yet),
                    message = stringResource(R.string.music_p2_add_songs_from_now_playing),
                    modifier = Modifier.fillMaxWidth().height(280.dp)
                )
            }
        } else {
            itemsIndexed(
                items = songs,
                key = { index, song -> "${song.videoId}#$index" }
            ) { index, song ->
                MusicTrackRow(
                    song = song,
                    index = index,
                    isCurrent = playback.song?.videoId == song.videoId,
                    isPlaying = playback.isPlaying && playback.song?.videoId == song.videoId,
                    onClick = { onPlay(index) },
                    modifier = Modifier.padding(horizontal = 26.dp)
                )
            }
        }
    }
}
