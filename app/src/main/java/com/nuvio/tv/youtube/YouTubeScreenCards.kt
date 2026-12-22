package com.nuvio.tv.youtube

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import coil3.compose.AsyncImage

/** How much the highlighted card grows. */
private const val FOCUSED_CARD_SCALE = 1.06f

/** Separators YouTube puts between the parts of a card's second line. */
private val YOUTUBE_INFO_SEPARATOR = Regex("\\s+[.·•|]\\s+|\\s*[•·|]\\s*|\\n")

/** Bidi and zero-width marks the engine wraps around these parts; they stop "@" checks matching. */
private val YOUTUBE_INVISIBLE = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\u061C\\uFEFF]")

private fun String.cleanYouTubeText(): String = replace(YOUTUBE_INVISIBLE, "").trim()

private fun youtubeInfoSegments(meta: String): List<String> =
    meta.split(YOUTUBE_INFO_SEPARATOR).map { it.cleanYouTubeText() }.filter { it.isNotBlank() }

/** Case and spacing don't matter when deciding whether two info parts are the same channel. */
private fun youtubeInfoKey(value: String): String =
    value.lowercase().filter { it.isLetterOrDigit() }

/** A views line rather than a channel name. */
private fun looksLikeYouTubeCount(value: String): Boolean =
    value.any { it.isDigit() } && (
        value.contains("view", ignoreCase = true) ||
            value.contains("watch", ignoreCase = true) ||
            Regex("\\b\\d+(\\.\\d+)?\\s*[KMB]\\b", RegexOption.IGNORE_CASE).containsMatchIn(value)
        )

/** Whether a segment is a posted-time phrase rather than a count or channel. */
private fun looksLikeYouTubeTime(value: String): Boolean =
    value.contains("ago", ignoreCase = true) ||
        value.contains("yesterday", ignoreCase = true) ||
        value.contains("today", ignoreCase = true) ||
        Regex("\\b(19|20)\\d{2}\\b").containsMatchIn(value)

@Composable
internal fun ItemCard(
    item: YtItem,
    viewModel: YouTubeViewModel,
    modifier: Modifier,
    requestInitialFocus: Boolean = false,
    upFocusRequester: FocusRequester? = null,
    externalFocusRequester: FocusRequester? = null,
    onInitialFocus: () -> Unit = {},
    /** The card at the end of its line: Right goes nowhere instead of up to the header's profile picture. */
    stopRight: Boolean = false,
    /** Upright, for a row of Shorts. */
    tall: Boolean = false,
    onFocused: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember(item.videoId) { mutableStateOf(false) }
    var opened by remember(item.videoId) { mutableStateOf(false) }
    // OK is held down on this poster (and whether that already counted as a long press).
    var held by remember(item.videoId) { mutableStateOf(false) }
    var longFired by remember(item.videoId) { mutableStateOf(false) }
    val longAction by rememberUpdatedState(onLongClick)
    // Some remotes (the projector included) never send key repeats, so measure the hold
    // ourselves instead of waiting for a repeated key event.
    LaunchedEffect(held, longFired) {
        if (held && !longFired && longAction != null) {
            // Held past a quick press: the menu's lookups start now, so it opens with its rows filled in.
            delay(200)
            if (held && !longFired) viewModel.warmMenu(item)
            delay(350)
            if (held && !longFired) {
                longFired = true
                longAction?.invoke()
            }
        }
    }
    // The side menu covers the page, so a preview should not keep playing behind it.
    val sidebarExpanded = com.nuvio.tv.LocalSidebarExpanded.current
    val localFocusRequester = remember { FocusRequester() }
    val focusRequester = externalFocusRequester ?: localFocusRequester
    LaunchedEffect(requestInitialFocus) {
        if (requestInitialFocus) {
            kotlinx.coroutines.yield()
            runCatching { focusRequester.requestFocus() }
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    // Where this device last left the video; the account's figure only when this device hasn't played it.
    // Read again whenever a place is saved, so the bar moves after watching without reloading the page.
    val progressChanges by YouTubeProgress.changes.collectAsState()
    val watched = remember(item.videoId, item.percentWatched, progressChanges) {
        YouTubeProgress.localPercentOrNull(context, item.videoId) ?: item.percentWatched
    }
    // YouTube's look (owner, Dec 20): only the thumbnail is highlighted, with Nuvio's ring and a lift as on Home's
    // cards; the title and info stay on the page under it. Always padded, so nothing moves on focus.
    val thumbShape = RoundedCornerShape(NuvioTheme.radii.lg)
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (focused) FOCUSED_CARD_SCALE else 1f, androidx.compose.animation.core.tween(150), label = "cardScale" // theme-check: ok (animation label, not shown)
    )
    Column(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .focusRequester(focusRequester)
            .focusProperties {
                if (upFocusRequester != null) up = upFocusRequester
                if (stopRight) right = FocusRequester.Cancel
            }
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) {
                    opened = false
                    held = false
                    longFired = false
                }
                if (it.isFocused && requestInitialFocus) onInitialFocus()
                if (it.isFocused) onFocused()
            }
            // Holding OK opens the poster's options menu; a plain press still plays it.
            .onPreviewKeyEvent { e ->
                if (onLongClick == null) return@onPreviewKeyEvent false
                val isOk = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (!isOk) return@onPreviewKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        if (e.nativeKeyEvent.flags and android.view.KeyEvent.FLAG_LONG_PRESS != 0) {
                            held = true
                            longFired = true
                            onLongClick?.invoke()
                            return@onPreviewKeyEvent true
                        }
                        if (e.nativeKeyEvent.repeatCount == 0) {
                            held = true
                            longFired = false
                        }
                    }
                    KeyEventType.KeyUp -> {
                        // A plain press plays the video; a long press already did its own action.
                        if (held && !longFired) {
                            opened = true
                            onClick()
                        }
                        held = false
                        longFired = false
                    }
                }
                true
            }
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { opened = true; onClick() }
            .padding(CARD_PADDING)
    ) {
        // Shorts keep the regular 16:9 card shape: the vertical thumbnail is letterboxed
        // instead of making the whole row taller.
        // A channel is its round picture, as on YouTube, centred in the same space so its row lines up with the others.
        val isChannel = item.kind == YtKind.CHANNEL
        val shape = if (isChannel) CircleShape else thumbShape
        Box(Modifier.fillMaxWidth().aspectRatio(if (tall) 9f / 16f else 16f / 9f), contentAlignment = Alignment.Center) {
        Box(
            (if (isChannel) Modifier.fillMaxHeight().aspectRatio(1f) else Modifier.fillMaxSize())
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .border(if (focused) NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs) else androidx.compose.foundation.BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent), shape)
                .clip(shape).background(Color.Black)
        ) {
            AsyncImage(
                model = item.thumbnail,
                contentDescription = null,
                contentScale = if (item.isShorts && !tall) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Read once per focus, not on every recomposition of the highlighted card.
            val previews = remember(focused) { focused && YouTubeSettings.videoPreviews(context) }
            if (focused && !opened && !sidebarExpanded && item.kind == YtKind.VIDEO && previews) {
                YouTubeThumbnailPreview(item, viewModel)
            }
            // Started and not finished: how far you got, the same bar as Home's Continue Watching tiles (theme
            // colour, 3 dp, rounded, inset from the edges) instead of YouTube's red strip on the bottom edge.
            if (watched in 1..94 && item.kind == YtKind.VIDEO && !item.isLive) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 10.dp, vertical = NuvioTheme.spacing.xs)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(1.5.dp))
                        .height(3.dp)
                        .background(Color.Black.copy(alpha = 0.3f))
                ) {
                    Box(
                        Modifier.fillMaxWidth(watched / 100f).clip(RoundedCornerShape(1.5.dp)).height(3.dp)
                            .background(NuvioTheme.colors.Secondary)
                    )
                }
            }
            val badge = when {
                item.isLive -> "LIVE"
                isChannel -> null
                item.kind == YtKind.PLAYLIST -> stringResource(R.string.onetube_playlist_tag)
                else -> item.badge
            }
            if (!badge.isNullOrBlank()) {
                Text(
                    badge,
                    color = Color.White,
                    style = androidx.tv.material3.MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .background(if (item.isLive) YtRed else Color(0xCC000000), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        }
        val textAlign = if (isChannel) androidx.compose.ui.text.style.TextAlign.Center else null
        Column(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 10.dp, bottom = 2.dp)) {
            // Two lines in all, so a card is hardly taller than its picture: the title, then the channel, views and
            // time. A long line scrolls while its card is highlighted.
            CardLine(
                item.title,
                androidx.tv.material3.MaterialTheme.typography.titleSmall,
                NuvioTheme.colors.TextPrimary,
                focused,
                textAlign
            )
            val (channelText, detailText) = remember(item) { cardInfoLines(item) }
            val infoStyle = androidx.tv.material3.MaterialTheme.typography.labelMedium
            val infoColor = NuvioTheme.extendedColors.textSecondary
            if (focused || isChannel || channelText.isNullOrBlank() || detailText.isBlank()) {
                CardLine(listOfNotNull(channelText, detailText).filter { it.isNotBlank() }.joinToString(INFO_DOT), infoStyle, infoColor, focused, textAlign)
            } else Row(Modifier.fillMaxWidth()) {
                // A long channel name gives way first, so the views and time are always readable.
                Text(channelText, style = infoStyle, color = infoColor, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text(INFO_DOT + detailText, style = infoStyle, color = infoColor, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Between the parts of a card's info line. */
private const val INFO_DOT = " · "

/** One line of a card's text, always one line tall. Too long for the card, it scrolls while [scrolling]. */
@Composable
private fun CardLine(text: String, style: androidx.compose.ui.text.TextStyle, color: Color, scrolling: Boolean, align: androidx.compose.ui.text.style.TextAlign?) {
    Text(
        text,
        style = style,
        color = color,
        textAlign = align,
        maxLines = 1,
        softWrap = false,
        overflow = if (scrolling) TextOverflow.Clip else TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().then(if (scrolling) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier)
    )
}

/** "3 days ago" as "3d ago", so the whole info line fits. Only YouTube's English wording is shortened. */
internal fun shortPostTime(text: String): String = POST_TIME.replace(text) { m ->
    val unit = when (m.groupValues[2].lowercase()) {
        "second" -> "s"
        "minute" -> "m"
        "hour" -> "h"
        "day" -> "d"
        "week" -> "w"
        "month" -> "mo"
        else -> "y"
    }
    m.groupValues[1] + unit + " ago"
}

private val POST_TIME = Regex("(\\d+)\\s+(second|minute|hour|day|week|month|year)s?\\s+ago", RegexOption.IGNORE_CASE)

/**
 * What a card's info line says: the channel, then views and post time. Some feeds put the whole
 * "channel . @handle . channel . views" string in one field and add invisible bidi marks around
 * the parts, so both fields are cleaned and split together.
 */
private fun cardInfoLines(item: YtItem): Pair<String?, String> {
    val infoSegments = buildList {
        item.author?.let { addAll(youtubeInfoSegments(it)) }
        item.meta?.let { addAll(youtubeInfoSegments(it)) }
    }
    val channel = infoSegments.firstOrNull { !it.startsWith("@") && !looksLikeYouTubeCount(it) }
    val channelKey = channel?.let(::youtubeInfoKey)
    val details = infoSegments
        .filter { !it.startsWith("@") }
        .filter { channelKey == null || youtubeInfoKey(it) != channelKey }
        .distinctBy { youtubeInfoKey(it) }
    // History/Subscriptions and Music sometimes leave the post time or count out of the
    // second line; the engine's production date text still has them.
    val fallback = item.postTime
        ?.let(::youtubeInfoSegments)
        .orEmpty()
        .filter { !it.startsWith("@") && (looksLikeYouTubeTime(it) || looksLikeYouTubeCount(it)) }
        .filter { channelKey == null || youtubeInfoKey(it) != channelKey }
    val detailText = (details + fallback)
        .distinctBy { youtubeInfoKey(it) }
        .joinToString(INFO_DOT, transform = ::shortPostTime)
    return channel to detailText
}
