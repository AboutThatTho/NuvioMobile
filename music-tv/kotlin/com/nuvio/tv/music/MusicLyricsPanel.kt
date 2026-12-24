package com.nuvio.tv.music

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.music.bitchord.data.lyrics.LyricLine
import com.nuvio.tv.R
import com.nuvio.tv.core.performance.PerformanceMode
import com.nuvio.tv.ui.components.listTopFade

/** How large lyrics are: under the player on a phone, beside it, or over the whole screen. */
internal enum class LyricsSize(val sung: TextUnit, val untimed: TextUnit, val gap: Dp) {
    SMALL(MusicType.Headline, MusicType.Title, 12.dp),
    SIDE(MusicType.Display, MusicType.Large, 22.dp),
    FULL(MusicType.Hero, MusicType.Headline, 28.dp)
}

/** How many lines after the one being sung are shown. */
private const val LINES_AHEAD = 2

/** How long a line takes to move up and come into focus. */
private const val LINE_CHANGE_MS = 350

/**
 * How far each line is from the one being sung ([current]): 0 is that line, -1 the one before it, 1 the next. Null for
 * instrumental stretches, which aren't lines to read; during one there is no 0.
 */
internal fun lyricSteps(lines: List<LyricLine>, current: Int): List<Int?> {
    val before = lines.take(current).count { !it.isGap }
    val resting = lines.getOrNull(current)?.isGap == true
    var read = 0
    return lines.mapIndexed { index, line ->
        if (line.isGap) null else (read++ - before).let { if (resting && index > current) it + 1 else it }
    }
}

/** The song's lyrics: following the song where they are timed, otherwise the whole text to scroll through. */
@Composable
internal fun LyricsPanel(
    state: MusicLyricsViewModel.State,
    positionMs: Long,
    size: LyricsSize,
    modifier: Modifier = Modifier
) {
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
            is MusicLyricsViewModel.State.Ready ->
                if (state.lyrics.hasTiming) SungLyrics(state.lyrics.lines, positionMs, size)
                else UntimedLyrics(state.lyrics.lines, size)
        }
    }
}

/** Lyrics without times: all of them, to scroll through. */
@Composable
private fun ColumnScope.UntimedLyrics(lines: List<LyricLine>, size: LyricsSize) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth().listTopFade(listState),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "lyrics-untimed") {
            Text(
                text = stringResource(R.string.music_p2_lyrics_aren_t_time_synced),
                color = MusicPalette.textMuted,
                fontSize = MusicType.Tiny
            )
        }
        itemsIndexed(lines, key = { index, _ -> index }) { _, line ->
            if (line.isGap) Spacer(Modifier.height(12.dp))
            else Text(
                text = line.text,
                color = MusicLook.OnImage.copy(alpha = 0.62f),
                fontFamily = MusicDisplay,
                fontSize = size.untimed,
                lineHeight = MusicType.HeadingLine
            )
        }
    }
}

/**
 * Lyrics that follow the song: the last line at the top, the line being sung large and sharp under it, then the next two,
 * each more out of focus. Nothing else is shown.
 */
@Composable
private fun ColumnScope.SungLyrics(lines: List<LyricLine>, positionMs: Long, size: LyricsSize) {
    val current = lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
    val steps = remember(lines, current) { lyricSteps(lines, current) }
    val top = steps.indexOf(-1).coerceAtLeast(0)
    val listState = remember(lines) { LazyListState(firstVisibleItemIndex = top) }
    LaunchedEffect(listState, top) { listState.animateScrollToItem(top) }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().height(maxHeight),
            // Room under the last line, so that it too can come up to its place.
            contentPadding = PaddingValues(top = 8.dp, bottom = maxHeight),
            verticalArrangement = Arrangement.spacedBy(size.gap),
            userScrollEnabled = false
        ) {
            itemsIndexed(lines, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
                val step = steps[index]
                if (step == null) {
                    Spacer(Modifier.height(size.gap))
                } else {
                    // A next line that would run off the bottom waits until there is room for all of it.
                    val fits by remember(listState, index) {
                        derivedStateOf {
                            val info = listState.layoutInfo
                            info.visibleItemsInfo.find { it.index == index }?.let { it.offset + it.size <= info.viewportEndOffset } ?: true
                        }
                    }
                    SungLine(
                        line = line,
                        step = step,
                        shown = step in -1..LINES_AHEAD && (step <= 0 || fits),
                        sung = if (step == 0) line.sungShare(positionMs, lines.getOrNull(index + 1)?.timeMs) else 0f,
                        fontSize = size.sung
                    )
                }
            }
        }
    }
}

/** How much of this line has been sung: by its words where they are timed, otherwise evenly until the next line. */
private fun LyricLine.sungShare(positionMs: Long, nextLineMs: Long?): Float {
    if (isWordSynced) return (revealedChars(positionMs) / text.length.coerceAtLeast(1)).coerceIn(0f, 1f)
    val end = sungUntilMs ?: nextLineMs ?: (timeMs + 4_000L)
    return ((positionMs - timeMs).toFloat() / (end - timeMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
}

/** One line, [step] lines from the one being sung. It keeps its layout as it comes into focus, so nothing re-wraps. */
@Composable
private fun SungLine(line: LyricLine, step: Int, shown: Boolean, sung: Float, fontSize: TextUnit) {
    // Performance Mode only fades the lines, at once.
    val light by PerformanceMode.active.collectAsState()
    val change = tween<Float>(if (light) 0 else LINE_CHANGE_MS)
    val alpha by animateFloatAsState(
        when { !shown -> 0f; step == 0 -> 0.6f; step == -1 -> 0.4f; step == 1 -> 0.5f; else -> 0.32f }, change, label = "lyric-alpha"
    )
    val scale by animateFloatAsState(if (step == 0) 1f else 0.82f, change, label = "lyric-scale")
    val blur by animateFloatAsState(
        when { light || step <= 0 -> 0f; step == 1 -> 3f; else -> 6f }, change, label = "lyric-blur"
    )
    // The player reports its position twice a second; in between, the colour travels instead of stepping.
    val sweep by animateFloatAsState(sung, tween(durationMillis = 200, easing = LinearEasing), label = "lyric-sweep")
    val sungColor = MusicPalette.accent
    var layout by remember(line.text, fontSize) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = line.text,
        // Drawn below, where its focus can change without laying the text out again.
        color = Color.Transparent,
        fontFamily = MusicDisplay,
        fontSize = fontSize,
        fontWeight = FontWeight.Bold,
        lineHeight = MusicType.HeadingLine,
        onTextLayout = { layout = it },
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
            .drawBehind {
                val text = layout ?: return@drawBehind
                if (alpha <= 0.01f) return@drawBehind
                val color = MusicLook.OnImage.copy(alpha = alpha)
                if (blur.dp.toPx() < 1f) drawText(text, color)
                // Only the text's shadow is seen: it is soft on every Android version, where a blur needs Android 12.
                else drawText(text, color.copy(alpha = 0.004f), shadow = Shadow(color, Offset.Zero, blur.dp.toPx()))
                if (step == 0) drawSung(text, sweep * line.text.length, sungColor)
            }
    )
}

/** The first [chars] characters again in [color], from left to right through each row of the line. */
private fun DrawScope.drawSung(text: TextLayoutResult, chars: Float, color: Color) {
    for (row in 0 until text.lineCount) {
        val start = text.getLineStart(row)
        val end = text.getLineEnd(row, visibleEnd = true)
        if (end <= start) continue
        val share = ((chars - start) / (end - start)).coerceIn(0f, 1f)
        if (share <= 0f) continue
        val left = text.getLineLeft(row)
        clipRect(left, text.getLineTop(row), left + (text.getLineRight(row) - left) * share, text.getLineBottom(row)) {
            drawText(text, color)
        }
    }
}
