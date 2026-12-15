package com.nuvio.tv.youtube

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import kotlinx.coroutines.delay
import coil3.compose.AsyncImage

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

/** Small edge chevrons, so a row with more cards off-screen says so without a stringResource(R.string.onetube_see_all) button. */
@Composable
internal fun BoxScope.RowScrollCues(state: LazyListState) {
    if (com.nuvio.tv.mobile.rememberIsMobileView()) return // Swipe instead of arrows on a phone
    if (state.canScrollBackward) RowScrollCue(Alignment.CenterStart, Icons.AutoMirrored.Filled.KeyboardArrowLeft)
    if (state.canScrollForward) RowScrollCue(Alignment.CenterEnd, Icons.AutoMirrored.Filled.KeyboardArrowRight)
}

@Composable
internal fun BoxScope.RowScrollCue(alignment: Alignment, icon: ImageVector) {
    Box(
        Modifier
            .align(alignment)
            .padding(horizontal = 4.dp)
            .size(32.dp)
            .clip(CircleShape)
            .background(Color(0xB3000000)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.size(23.dp)
        )
    }
}

@Composable
internal fun ItemCard(item: YtItem, viewModel: YouTubeViewModel, modifier: Modifier, requestInitialFocus: Boolean = false, upFocusRequester: FocusRequester? = null, externalFocusRequester: FocusRequester? = null, onInitialFocus: () -> Unit = {}, onFocused: () -> Unit, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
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
            delay(550)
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
    // What this device has played, or what your account says, whichever is further along.
    val watched = remember(item.videoId) {
        maxOf(item.percentWatched, YouTubeProgress.localPercent(context, item.videoId))
    }
    // A video that is being looked up shows a spinner, so a slow start is visible and repeated presses
    // are not needed.
    val resolving by viewModel.resolving.collectAsState()
    Column(
        modifier
            .focusRequester(focusRequester)
            .focusProperties { if (upFocusRequester != null) up = upFocusRequester }
            .clip(RoundedCornerShape(14.dp))
            .border(3.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(14.dp))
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
            .clickable { opened = true; onClick() }
            .background(if (focused) Color(0xFF2E2E34) else CardBg)
    ) {
        // Shorts keep the regular 16:9 card shape: the vertical thumbnail is letterboxed
        // instead of making the whole row taller.
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            AsyncImage(
                model = item.thumbnail,
                contentDescription = null,
                contentScale = if (item.isShorts) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (focused && !opened && !sidebarExpanded && item.kind == YtKind.VIDEO && YouTubeSettings.videoPreviews(context)) {
                YouTubeThumbnailPreview(item, viewModel)
            }
            // With previews off, the focused card still needs a clear "press OK to play" cue.
            if (focused && !opened && item.kind == YtKind.VIDEO && !YouTubeSettings.videoPreviews(context)) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color(0xB3000000)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            if (watched in 5..94 && item.kind == YtKind.VIDEO && !item.isLive) {
                Text(
                    stringResource(R.string.onetube_resume),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(5.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
            if (watched > 0 && item.kind == YtKind.VIDEO && !item.isLive) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color(0x99000000))
                ) {
                    Box(Modifier.fillMaxWidth(if (watched >= 95) 1f else watched / 100f).height(4.dp).background(YtRed))
                }
            }
            val badge = when {
                item.isLive -> "LIVE"
                item.kind == YtKind.CHANNEL -> stringResource(R.string.onetube_channel_tag)
                item.kind == YtKind.PLAYLIST -> stringResource(R.string.onetube_playlist_tag)
                else -> item.badge
            }
            if (!badge.isNullOrBlank()) {
                Text(
                    badge,
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .background(if (item.isLive) YtRed else Color(0xCC000000), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            if (item.videoId != null && resolving == item.videoId) {
                YouTubeLoadingGlow(Modifier.fillMaxSize())
            }
        }
        Column(Modifier.padding(horizontal = 11.dp, vertical = 10.dp)) {
            // Keep the two-line title area reserved, but scroll a long title on one line while
            // the card has focus, like the TV YouTube app.
            Box(Modifier.height(40.dp)) {
                Text(
                    item.title,
                    color = Color.White,
                    fontSize = 14.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Medium,
                    minLines = if (focused) 1 else 2,
                    maxLines = if (focused) 1 else 2,
                    softWrap = !focused,
                    overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis,
                    modifier = if (focused) Modifier.basicMarquee(velocity = 60.dp) else Modifier
                )
            }
            // Two info lines: the channel, then views and post time. Some feeds put the whole
            // "channel . @handle . channel . views" string in one field and add invisible bidi
            // marks around the parts, so clean and split both fields together.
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
            val channelText = channel
            // History/Subscriptions and Music sometimes leave the post time or count out of the
            // second line; the engine's production date text still has them.
            val fallback = item.postTime
                ?.let(::youtubeInfoSegments)
                .orEmpty()
                .filter { !it.startsWith("@") && (looksLikeYouTubeTime(it) || looksLikeYouTubeCount(it)) }
                .filter { channelKey == null || youtubeInfoKey(it) != channelKey }
            val detailText = (details + fallback)
                .distinctBy { youtubeInfoKey(it) }
                .joinToString("  ·  ")
            if (!channelText.isNullOrBlank()) {
                Text(channelText, color = Color(0xFF9A9AA5), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                // Keep the two-line info block even when the feed has no channel line.
                Spacer(Modifier.height(16.dp))
            }
            if (detailText.isNotBlank()) {
                Text(detailText, color = Color(0xFF7E7E8A), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
