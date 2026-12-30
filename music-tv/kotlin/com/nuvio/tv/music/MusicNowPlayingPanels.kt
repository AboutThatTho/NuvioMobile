/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicNowPlayingScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.mobile.mobileHold
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.listEdgeFade
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.ui.util.tryRequestFocus

/**
 * What plays after this song. OK jumps to one. On a TV, holding OK takes it out of the queue, and Add Songs stays under
 * the list ([onAdd]).
 */
@Composable
internal fun QueuePanel(
    state: MusicPlayerStore.State,
    /** Where Down goes from the last song. */
    below: FocusRequester,
    addFocus: FocusRequester? = null,
    onAdd: (() -> Unit)? = null
) {
    val tv = !rememberIsPhoneDevice()
    val songs = state.upNext
    // A song keeps its row, and the highlight, when one before it goes.
    val keys = remember(songs) { songKeys(songs) }
    val focus = remember { mutableMapOf<String, FocusRequester>() }
    // The hold that removed a song goes on over the next one, which it must not press.
    var holding by remember { mutableStateOf(false) }

    fun remove(at: Int) {
        holding = true
        val next = keys.getOrNull(at + 1) ?: keys.getOrNull(at - 1)
        if (next == null || focus[next]?.tryRequestFocus() != true) addFocus?.tryRequestFocus()
        MusicPlayer.removeFromQueue(state.index + 1 + at)
    }

    Column(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            val swallow = holding && (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
            if (swallow && (event.type == KeyEventType.KeyUp || event.nativeKeyEvent.repeatCount == 0)) holding = false
            swallow && (event.type == KeyEventType.KeyUp || event.nativeKeyEvent.repeatCount > 0)
        }
    ) {
        if (songs.isEmpty()) Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopStart) {
            Text(
                text = stringResource(if (state.repeatMode == RepeatMode.ALL) R.string.music_p2_the_queue_starts_over_when else R.string.music_p2_this_is_the_last_track),
                color = MusicPalette.textMuted,
                fontSize = MusicType.Small
            )
        } else {
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f).then(if (rememberIsMobileView()) Modifier.listEdgeFade(listState) else Modifier.listTopFade(listState)),
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(items = songs, key = { index, _ -> keys[index] }) { index, item ->
                    var menu by remember { mutableStateOf(false) }
                    val play = { MusicPlayer.jumpTo(state.index + 1 + index) }
                    if (menu) MusicSongMenu(item, onPlay = play, onClose = { menu = false })
                    QueueSongRow(
                        song = item,
                        modifier = Modifier.focusRequester(focus.getOrPut(keys[index]) { FocusRequester() }),
                        number = index + 1,
                        onDown = if (index == songs.lastIndex && onAdd == null) ({ below.tryRequestFocus() }) else null,
                        onHold = { if (tv) remove(index) else menu = true },
                        onClick = play
                    )
                }
            }
        }
        if (onAdd != null) GlassButtons {
            MusicButton(
                stringResource(R.string.tv_link_add_songs), onAdd,
                Modifier.fillMaxWidth().padding(top = 8.dp).then(if (addFocus != null) Modifier.focusRequester(addFocus) else Modifier),
                icon = Icons.Default.Add, lift = false
            )
        }
    }
}

/** A key for each song that stays its own when others come and go, also for one that is in the list twice. */
internal fun songKeys(songs: List<Song>): List<String> {
    val seen = mutableMapOf<String, Int>()
    return songs.map { song -> "${song.videoId}#${seen.merge(song.videoId, 1, Int::plus)}" }
}

/** A song beside the cover: in the queue with its place in it ([number]), and among the songs to add with what OK does ([trailing]). */
@Composable
internal fun QueueSongRow(
    song: Song,
    modifier: Modifier = Modifier,
    number: Int? = null,
    onDown: (() -> Boolean)? = null,
    onHold: (() -> Unit)? = null,
    trailing: (@Composable (ink: Color) -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val holdScope = rememberCoroutineScope()
    val hold = remember { MusicHold() }
    val ink = musicInk(focused)
    Row(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .onFocusChanged { focused = it.isFocused }
            .then(if (onHold == null) Modifier else Modifier.onPreviewKeyEvent { e -> hold.onKey(e, holdScope, onHold) }.mobileHold(onHold))
            .musicFrosted(focused)
            .onPreviewKeyEvent { event ->
                event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && onDown != null && onDown()
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (number != null) Text(
            text = number.toString(),
            color = ink.copy(alpha = 0.6f),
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
                color = ink,
                fontSize = MusicType.Body,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                color = ink.copy(alpha = 0.78f),
                fontSize = MusicType.Small,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        song.durationText?.let {
            Text(text = it, color = ink.copy(alpha = 0.6f), fontSize = MusicType.Small)
        }
        trailing?.invoke(ink)
    }
}
