/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicNowPlayingScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.mobile.mobileHold
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.ui.util.tryRequestFocus

/** What plays after this song. OK jumps to it. */
@Composable
internal fun QueuePanel(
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

/** The song's album, length and source. */
@Composable
internal fun NowInfoPanel(song: Song?, state: MusicPlayerStore.State, isLiked: Boolean) {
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

/** How large lyrics are: under the player on a phone, beside it, or over the whole screen. */
internal enum class LyricsSize(val sung: TextUnit, val others: TextUnit) {
    SMALL(MusicType.Large, MusicType.Title),
    SIDE(MusicType.Big, MusicType.Large),
    FULL(MusicType.Display, MusicType.Headline)
}

/** The song's lyrics, the line being sung large and in the middle, the others fainter the further they are from it. */
@Composable
internal fun LyricsPanel(
    state: MusicLyricsViewModel.State,
    positionMs: Long,
    size: LyricsSize,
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
                LaunchedEffect(current, lyrics.lines.size, size) {
                    if (timed && current >= 0) {
                        runCatching {
                            // Just opened, the list has no height to be in the middle of yet.
                            val viewport = snapshotFlow { listState.layoutInfo.viewportSize.height }.first { it > 0 }
                            // On a phone near the top, clear of the fade.
                            val centerOffset = if (size == LyricsSize.SMALL) -viewport / 5 else -(viewport / 2 - 60)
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
                    verticalArrangement = Arrangement.spacedBy(if (size == LyricsSize.SMALL) 9.dp else 14.dp)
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
                            Spacer(Modifier.height(if (size == LyricsSize.SMALL) 10.dp else 16.dp))
                        } else {
                            val isCurrent = index == current
                            val nextLineTime = lyrics.lines.getOrNull(index + 1)?.timeMs
                            val baseColor = when {
                                !timed -> MusicLook.OnImage.copy(alpha = 0.62f)
                                else -> MusicLook.OnImage.copy(alpha = when (kotlin.math.abs(index - current)) { 1 -> 0.55f; 2 -> 0.42f; 3 -> 0.32f; else -> 0.24f })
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
                            val fontSize = if (isCurrent) size.sung else size.others
                            val lineHeight = MusicType.HeadingLine
                            val weight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                            var textLayout by remember(line.text, fontSize) {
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
                                    fontFamily = MusicDisplay,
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
