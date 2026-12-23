package com.nuvio.tv.livetv.calendar

import com.nuvio.tv.livetv.sports.SportsLook
import com.nuvio.tv.livetv.sports.sportsFrame
import com.nuvio.tv.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.livetv.ui.LIVE_RED
import com.nuvio.tv.livetv.ui.LiveTag
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.spokenName
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import java.time.LocalDate
import android.content.Context
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Sports
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.livetv.ui.ModernLook

/** One day of the agenda: its date on the left, everything that day in one row. */
private data class DayRow(val day: LocalDate, val list: List<CalendarEntry>)

/**
 * The agenda (Nuvio's Calendar layout): a row per day, the date down the left side (today in
 * the theme's accent) and that day's episodes, movies and games across.
 */
@Composable
internal fun DayRows(
    entries: List<CalendarEntry>,
    newestFirst: Boolean,
    use24h: Boolean,
    now: Long,
    firstFocus: FocusRequester,
    reset: Int,
    /** The card to come back to (its row is put on screen, scrolled to it). */
    restore: String? = null,
    status: (CalendarEntry) -> CalendarLiveStatus,
    onFocus: (CalendarEntry) -> Unit,
    onOpen: (CalendarEntry) -> Unit,
    onOptions: (CalendarEntry) -> Unit
) {
    val today = LocalDate.now()
    val listState = rememberLazyListState()
    val rowStates = remember { HashMap<String, LazyListState>() }
    // Back: to the top, and the first card.
    LaunchedEffect(reset) {
        if (reset == 0) return@LaunchedEffect
        listState.scrollToItem(0)
        rowStates.values.forEach { runCatching { it.scrollToItem(0) } }
        delay(80)
        runCatching { firstFocus.requestFocus() }
    }
    val rows = remember(entries, newestFirst) {
        entries.distinctBy { it.key }.groupBy { it.day }.toList()
            .let { if (newestFirst) it.sortedByDescending { d -> d.first } else it.sortedBy { d -> d.first } }
            .map { (day, list) -> DayRow(day, list) }
    }
    // Coming back: the card's row on screen and scrolled across to it, so it can take the highlight.
    val restoreAt = remember {
        restore?.let { k ->
            rows.withIndex().firstNotNullOfOrNull { (ri, r) ->
                r.list.indexOfFirst { it.key == k }.takeIf { it >= 0 }?.let { ci -> Triple(ri, r.day.toString(), ci) }
            }
        }
    }
    LaunchedEffect(Unit) {
        val (ri, _, _) = restoreAt ?: return@LaunchedEffect
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == ri }) runCatching { listState.scrollToItem(ri) }
    }
    // Holding Up/Down: one row at a steady pace (the remote repeats far faster than the rows can
    // scroll and draw), and the big picture up top waits until the highlight rests.
    var held by remember { mutableStateOf(false) }
    var lastStep by remember { mutableStateOf(0L) }
    var resting by remember { mutableStateOf<CalendarEntry?>(null) }
    LaunchedEffect(resting, held) {
        val e = resting ?: return@LaunchedEffect
        if (!held) onFocus(e)
    }
    LazyColumn(
        state = listState, contentPadding = PaddingValues(bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.onPreviewKeyEvent { k ->
            val code = k.nativeKeyEvent.keyCode
            // A fresh press of any key means nothing is held (the release may have gone elsewhere).
            if (k.type == KeyEventType.KeyDown && k.nativeKeyEvent.repeatCount == 0) held = false
            if (code != android.view.KeyEvent.KEYCODE_DPAD_DOWN && code != android.view.KeyEvent.KEYCODE_DPAD_UP) return@onPreviewKeyEvent false
            when (k.type) {
                KeyEventType.KeyUp -> { held = false; false }
                KeyEventType.KeyDown -> {
                    val t = android.os.SystemClock.uptimeMillis()
                    if (k.nativeKeyEvent.repeatCount > 0) {
                        held = true
                        if (t - lastStep < HELD_ROW_MS) return@onPreviewKeyEvent true
                    }
                    lastStep = t
                    false
                }
                else -> false
            }
        }
    ) {
        itemsIndexed(rows, key = { _, r -> r.day.toString() }) { rowIndex, r ->
            val rowKey = r.day.toString()
            Row(verticalAlignment = Alignment.Top) {
                DateBadge(r.day, today, Modifier.padding(start = 44.dp, top = 22.dp).width(64.dp))
                LazyRow(
                    // Right at the end of a row stays there (no jumping to a card in the next row).
                    modifier = Modifier.weight(1f).keepFocusIn(right = true),
                    state = rowStates.getOrPut(rowKey) {
                        LazyListState(restoreAt?.takeIf { it.second == rowKey }?.let { (it.third - 1).coerceAtLeast(0) } ?: 0)
                    },
                    contentPadding = PaddingValues(start = 14.dp, end = 40.dp, top = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(r.list, key = { _, e -> e.key }) { i, e ->
                        WideCard(
                            e = e, use24h = use24h, now = now, st = status(e),
                            modifier = (if (rowIndex == 0 && i == 0) Modifier.focusRequester(firstFocus).homeMark() else Modifier).cardFocus(e.key),
                            onFocus = { resting = e }, onClick = { onOpen(e) }, onLongClick = { onOptions(e) }
                        )
                    }
                }
            }
        }
    }
}

/** The agenda's date down the left: weekday (or TODAY), the day, the month; today in the theme's accent. */
@Composable
private fun DateBadge(day: LocalDate, today: LocalDate, modifier: Modifier = Modifier) {
    val accent = NuvioTheme.focusRing.solidColor
    val isToday = day == today
    val locale = java.util.Locale.getDefault()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        LiveText(
            if (isToday) stringResource(R.string.calendar_today).uppercase(locale) else day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, locale).uppercase(locale),
            size = CalendarType.Small, weight = FontWeight.SemiBold,
            color = if (isToday) accent else NuvioTheme.colors.TextSecondary
        )
        LiveText(
            day.dayOfMonth.toString(), size = CalendarType.Big, weight = FontWeight.Bold,
            color = if (isToday) accent else NuvioTheme.colors.TextPrimary
        )
        LiveText(
            day.month.getDisplayName(java.time.format.TextStyle.SHORT, locale).uppercase(locale) +
                if (day.year != today.year) " " + day.year else "",
            size = CalendarType.Small, weight = FontWeight.Medium, color = NuvioTheme.colors.TextSecondary
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WideCard(
    e: CalendarEntry,
    use24h: Boolean,
    now: Long,
    st: CalendarLiveStatus,
    modifier: Modifier = Modifier,
    /** Home's wide card size, so Calendar, Sports and Home cards match. */
    width: Dp = com.nuvio.tv.livetv.ui.rememberHomeWideCardSize().width,
    /** One line under the card (the month's strip is short on room). */
    compactCaption: Boolean = false,
    /** Width divided by height of the picture (shows and movies). */
    aspect: Float = 16f / 9f,
    /** A game's card height when it differs from the picture's (the month's strip). */
    gameHeight: Dp? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = com.nuvio.tv.ui.components.pageCardShape(12.dp)
    val airMs = e.airMs
    val onNow = e.live || (airMs != null && now in airMs until airMs + (e.runtimeMin ?: 30) * 60_000L)
    val game = e.kind == CalendarKind.GAME && e.teams.size == 2
    val height = if (game && gameHeight != null) gameHeight else width / aspect
    // A game the Sports page has: drawn with My Sports' own card and frame (CalendarSportsLook.kt).
    val sportsGame = if (game) rememberCalendarSportsGame(e) else null
    Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier
                .then(
                    if (sportsGame != null) Modifier.size(width, height).sportsFrame(focused, accent = SportsLook.Gold, radius = com.nuvio.tv.ui.components.pageCorner(12.dp))
                    else Modifier
                        .graphicsLayer { val s = if (focused) FOCUS_SCALE else 1f; scaleX = s; scaleY = s }
                        .size(width, height)
                        .clip(shape)
                        .background(NuvioTheme.colors.BackgroundCard)
                        .focusRing(focused, shape)
                )
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
                .combinedClickable(role = Role.Button, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick, onLongClick = onLongClick)
        ) {
            if (sportsGame != null) {
                CalendarSportsCard(sportsGame, e.guide?.channelName ?: e.network, now, use24h, focused)
            } else if (game) {
                GameHubCard(e, use24h, onNow, st, Modifier.fillMaxSize())
            } else {
                val art = when {
                    e.kind == CalendarKind.GAME -> null
                    e.spoiler -> e.background ?: e.poster
                    else -> e.episodeImage ?: e.background ?: e.poster
                }
                if (art != null) {
                    coil3.compose.AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else if (e.kind == CalendarKind.GAME && e.poster != null) {
                    coil3.compose.AsyncImage(model = e.poster, contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.align(Alignment.Center).size(height * 0.5f))
                }
                // A dark edge at the bottom so the name reads on any picture.
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to CalendarLook.Shade.copy(alpha = 0.88f))))
            }
            if (!game) {
                Row(Modifier.align(Alignment.TopStart).padding(7.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    LiveTag(cardTime(e, use24h), CalendarLook.ImageTag, CalendarLook.OnImage)
                    LiveBadges(st, compact = true)
                }
                Box(Modifier.align(Alignment.TopEnd).padding(7.dp)) {
                    when {
                        onNow -> LiveTag(stringResource(R.string.iptv_gx_tag_live), LIVE_RED, CalendarLook.OnImage)
                        e.watched -> LiveTag("✓", CalendarLook.ImageTag, CalendarLook.OnImage, Modifier.spokenName(stringResource(R.string.episodes_cd_watched)))
                        e.tags.isNotEmpty() -> TagChip(e.tags.first())
                        else -> Unit
                    }
                }
            }
            if (!game) {
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 9.dp, vertical = 7.dp), verticalAlignment = Alignment.Bottom) {
                    LiveText(
                        if (e.kind == CalendarKind.GAME) e.score?.let { "${e.title}  ·  $it" } ?: e.title else e.title.uppercase(),
                        size = CalendarType.Body, weight = FontWeight.ExtraBold, color = CalendarLook.OnImage, shadow = true,
                        modifier = Modifier.weight(1f), marquee = focused
                    )
                    (e.guide?.channelName ?: e.network)?.let {
                        Spacer(Modifier.width(6.dp))
                        LiveTag(it.take(14), CalendarLook.OnImage.copy(alpha = 0.9f), CalendarLook.LightTagInk)
                    }
                }
            }
        }
        // A game's card already says who plays, the league, when and where: nothing under it.
        if (!game) LiveText(
            when (e.kind) {
                CalendarKind.GAME ->
                    // A race session or a tournament day ("Qualifying", "Day 2 of 4") says which, in place of the league.
                    if (compactCaption) listOfNotNull(e.teams.takeIf { it.size == 2 }?.joinToString(" " + stringResource(R.string.iptv_calendar_vs) + " ") { it.abbr ?: it.name }, e.note ?: e.league).joinToString(" · ")
                    else listOfNotNull(e.note ?: e.league, e.guide?.channelName ?: e.network).joinToString(" · ")
                CalendarKind.MOVIE -> e.note ?: stringResource(R.string.iptv_calendar_ui_movie)
                else -> listOfNotNull(e.episodeCode, seasonDrop(e), if (e.spoiler) null else e.episodeTitle).joinToString(" · ")
            },
            size = CalendarType.Small, weight = FontWeight.Medium,
            color = if (focused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
            modifier = Modifier.padding(horizontal = 2.dp), marquee = focused
        )
    }
}

/** "8 episodes" for a season (or part of one) that comes out at once. */
@Composable
internal fun seasonDrop(e: CalendarEntry): String? {
    val first = e.episode ?: return null
    val last = e.lastEpisode?.takeIf { it > first } ?: return null
    val count = last - first + 1
    return if (first == 1) stringResource(R.string.iptv_calendar_episodes_whole_season, count)
    else stringResource(R.string.iptv_calendar_episodes_count, count)
}

// -------------------------------------------------------------------- games
