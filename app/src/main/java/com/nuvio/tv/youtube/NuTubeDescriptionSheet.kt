package com.nuvio.tv.youtube

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.spokenCursor
import com.nuvio.tv.livetv.ui.spokenTap
import com.nuvio.tv.mobile.keyHintsShown
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.clearOfFades
import com.nuvio.tv.ui.components.listEdgeFade
import com.nuvio.tv.ui.components.skinNavContent
import com.nuvio.tv.ui.components.skinNavFill
import com.nuvio.tv.ui.screens.player.OverVideoShadow
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import kotlinx.coroutines.launch

/**
 * A video's description, rising from the bottom over the video, which darkens toward the foot of the screen. Up and Down
 * read on through it and stop on lines with a time, where OK jumps there. Back closes it.
 */
@Composable
internal fun NuTubeDescriptionSheet(state: YtPlayerState, onClose: () -> Unit, onSeekTo: (Long) -> Unit) {
    BackHandler(onBack = onClose)
    com.nuvio.tv.mobile.MobileFillsPage()
    val info = state.info
    val parts = remember(info?.description) { descriptionParts(info?.description.orEmpty()) }
    val list = rememberLazyListState()
    // The line with a time that has the highlight. The rest of the text has none: it is only read.
    var lit by remember(parts) { mutableStateOf<Int?>(null) }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val fade = with(LocalDensity.current) { TEXT_FADE.roundToPx() }
    var pressed by remember { mutableStateOf(false) }

    fun move(down: Boolean, held: Boolean) {
        val inView = list.clearOfFades(fade)
        val times = inView.filter { parts.getOrNull(it)?.timeMs != null }
        val at = lit
        val next = if (down) times.firstOrNull { at == null || it > at } else times.lastOrNull { at == null || it < at }
        if (next != null) { lit = next; return }
        if (if (down) !list.canScrollForward else !list.canScrollBackward) return
        val step = list.layoutInfo.viewportSize.height * READ_STEP * if (down) 1 else -1
        scope.launch {
            if (held) list.scrollBy(step / 4) else list.animateScrollBy(step, tween(NuvioMotion.tokens.durations.medium))
            if (lit != null && lit !in list.clearOfFades(fade)) lit = null
        }
    }
    fun open(index: Int?) {
        val time = index?.let { parts.getOrNull(it)?.timeMs } ?: return
        onSeekTo(time)
        onClose()
    }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .focusRequester(focus)
            .spokenCursor(lit?.let { parts.getOrNull(it)?.text } ?: listOfNotNull(info?.title, info?.description).joinToString(", "))
            .focusable() // theme-check: ok: only reads the arrows; a phone scrolls the text and taps its times
            .onPreviewKeyEvent { e ->
                val down = e.type == KeyEventType.KeyDown
                when (e.key) {
                    // Closed on the press; the release is kept too, or it would count as a second Back.
                    Key.Back, Key.Escape -> if (down && e.nativeKeyEvent.repeatCount == 0) onClose()
                    Key.DirectionDown, Key.DirectionUp -> if (down) move(e.key == Key.DirectionDown, e.nativeKeyEvent.repeatCount > 0)
                    Key.DirectionLeft, Key.DirectionRight -> Unit
                    // On the release of a press made here: the one that opened the sheet doesn't count.
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter ->
                        if (down) pressed = true else if (pressed) { pressed = false; open(lit) }
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
    ) {
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        val room = maxHeight * SHEET_SHARE
        val risen = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            visibleState = risen,
            enter = fadeIn(tween(NuvioMotion.tokens.durations.medium)) + slideInVertically(tween(NuvioMotion.tokens.durations.medium)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    // Dark where the text is, gone well above it, so the video goes on into it without an edge.
                    .drawWithCache {
                        val top = -FADE_LEAD.toPx()
                        val shade = NuTubeColors.Shade
                        val brush = Brush.verticalGradient(
                            0f to Color.Transparent, 0.08f to shade.copy(alpha = 0.1f), 0.2f to shade.copy(alpha = 0.45f),
                            0.32f to shade.copy(alpha = 0.72f), 0.5f to shade.copy(alpha = 0.84f), 1f to shade.copy(alpha = 0.94f),
                            startY = top, endY = size.height
                        )
                        onDrawBehind { drawRect(brush, topLeft = Offset(0f, top), size = size.copy(height = size.height - top)) }
                    }
                    .heightIn(max = room)
                    .padding(horizontal = NuvioTheme.spacing.xxl)
                    .padding(bottom = NuvioTheme.spacing.lg)
            ) {
                when {
                    info != null -> {
                        Heading(info)
                        Lines(parts, list, lit.takeIf { keyHintsShown }) { open(it) }
                    }
                    state.loading -> Box(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.xxl), Alignment.Center) { LoadingIndicator() }
                    else -> Text(
                        stringResource(R.string.nutube_details_failed), color = NuTubeColors.OnImage,
                        style = MaterialTheme.typography.bodyLarge.copy(shadow = OverVideoShadow), modifier = Modifier.padding(vertical = NuvioTheme.spacing.xl)
                    )
                }
            }
        }
    }
}

/** The video's title, and its channel and numbers on one line. */
@Composable
private fun Heading(info: YtVideoInfo) {
    Text(
        info.title, color = NuTubeColors.OnImage, maxLines = 2, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.headlineSmall.copy(shadow = OverVideoShadow, fontWeight = FontWeight.SemiBold),
        modifier = Modifier.widthIn(max = TEXT_WIDTH).spokenHeading()
    )
    val facts = listOfNotNull(info.author, info.viewCount, info.publishedDate).filter { it.isNotBlank() }
    if (facts.isNotEmpty()) Text(
        facts.joinToString("  •  "), color = NuTubeColors.OnImage.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyMedium.copy(shadow = OverVideoShadow),
        modifier = Modifier.widthIn(max = TEXT_WIDTH).padding(top = NuvioTheme.spacing.xs)
    )
}

@Composable
private fun Lines(parts: List<DescriptionPart>, list: LazyListState, lit: Int?, onOpen: (Int) -> Unit) {
    if (parts.isEmpty()) {
        Text(
            stringResource(R.string.iptv_guide_no_description), color = NuTubeColors.OnImage.copy(alpha = 0.75f),
            style = MaterialTheme.typography.bodyLarge.copy(shadow = OverVideoShadow), modifier = Modifier.padding(vertical = NuvioTheme.spacing.md)
        )
        return
    }
    val style = MaterialTheme.typography.bodyLarge.copy(shadow = OverVideoShadow)
    LazyColumn(
        // The highlight of a line with a time is wider than its text, which stays in line with the rest.
        Modifier.offset(x = -LINE_ROOM).widthIn(max = TEXT_WIDTH + LINE_ROOM * 2).listEdgeFade(list),
        state = list,
        contentPadding = PaddingValues(top = NuvioTheme.spacing.md, bottom = NuvioTheme.spacing.lg)
    ) {
        itemsIndexed(parts) { index, part ->
            val time = part.timeMs
            // Lines with a time stand close, as the list they are; a paragraph has room above it.
            val above = if (index == 0 || time != null && parts[index - 1].timeMs != null) 0.dp else NuvioTheme.spacing.md
            if (time == null) {
                Text(part.text, color = NuTubeColors.OnImage, style = style, modifier = Modifier.padding(top = above).padding(horizontal = LINE_ROOM))
            } else {
                val on = index == lit
                val ink = skinNavContent(on, if (on) NuTubeColors.Shade else NuTubeColors.OnImage)
                Text(
                    timeLine(part.text), color = ink, style = if (on) style.copy(shadow = null) else style,
                    modifier = Modifier.padding(top = above)
                        .mobileTap(onClick = { onOpen(index) }).spokenTap(Role.Button) { onOpen(index) }
                        .clip(RoundedCornerShape(NuvioTheme.radii.md))
                        .background(if (on) skinNavFill(true, NuTubeColors.OnImage) else Color.Transparent)
                        .padding(horizontal = LINE_ROOM, vertical = NuvioTheme.spacing.xs)
                )
            }
        }
    }
}

/** A line with its time in bold, so it reads as something to press. */
private fun timeLine(text: String) = buildAnnotatedString {
    val time = timeIn(text)
    if (time == null) { append(text); return@buildAnnotatedString }
    append(text.substring(0, time.first))
    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(time)) }
    append(text.substring(time.last + 1))
}

/** The most of the screen's height the sheet takes; the video stays in view above it. */
private const val SHEET_SHARE = 0.62f
/** How much of the text in view one press moves on. */
private const val READ_STEP = 0.6f
/** How far the dark reaches up over the video above the title. */
private val FADE_LEAD = 120.dp
/** Lines longer than this are hard to follow across a TV. */
private val TEXT_WIDTH = 760.dp
private val LINE_ROOM = 12.dp
/** The text fades at its edges this far; the highlight rests clear of it. */
private val TEXT_FADE = 48.dp
