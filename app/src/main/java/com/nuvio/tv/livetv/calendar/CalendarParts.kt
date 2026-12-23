package com.nuvio.tv.livetv.calendar

import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.livetv.ui.LIVE_RED
import com.nuvio.tv.livetv.ui.LiveTag
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.formatClock
import com.nuvio.tv.livetv.ui.liveCellColors
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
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

/**
 * A filter (All, Shows, Movies…), the row under the tabs: Nuvio's second-row tab (NuvioSubTab in
 * ui/components/NuvioTabs.kt). [quiet] is kept for the callers that set it; the filters look the same either way.
 */
@Composable
internal fun Pill(text: String, selected: Boolean, modifier: Modifier = Modifier, @Suppress("UNUSED_PARAMETER") quiet: Boolean = false, onClick: () -> Unit) {
    com.nuvio.tv.ui.components.NuvioSubTab(text = text, selected = selected, onClick = onClick, modifier = modifier)
}

/** A tab (My Calendar, Upcoming, Recently Aired…): Nuvio's tab (ui/components/NuvioTabs.kt). */
@Composable
internal fun TabPill(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    com.nuvio.tv.ui.components.NuvioTab(text = text, selected = selected, onClick = onClick, modifier = modifier)
}

/** An on/off setting in the filter bar: an outline and a switch, so it doesn't read as one more filter. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SwitchPill(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = liveCellColors(focused, Color.Transparent)
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .clip(shape)
            .background(colors.background)
            .border(if (focused) 2.dp else 1.dp, if (focused) colors.border else NuvioTheme.colors.Border, shape)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(role = Role.Button, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(start = 7.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SwitchMark(on)
        Spacer(Modifier.width(7.dp))
        LiveText(text, size = CalendarType.Small, weight = FontWeight.Medium, color = colors.text)
    }
}

/** List · Week · Month in one bubble: Nuvio's tabs (ui/components/NuvioTabs.kt) side by side on the card colour. */
@Composable
internal fun Segmented(
    options: List<Pair<String, String>>,
    selected: String,
    /** Added to the button that's on (what Right from the end of the filters lands on). */
    selectedModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    onPick: (String) -> Unit
) {
    Row(
        // Drawn behind, not clipped: the highlighted tab grows past the bubble.
        modifier.background(NuvioTheme.colors.BackgroundCard, RoundedCornerShape(50)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (id, label) ->
            val on = id == selected
            com.nuvio.tv.ui.components.NuvioTab(
                text = label,
                selected = on,
                onClick = { onPick(id) },
                modifier = if (on) selectedModifier else Modifier,
                restColor = Color.Transparent
            )
        }
    }
}

@Composable
internal fun Divider() {
    Box(Modifier.padding(horizontal = 4.dp).size(width = 1.dp, height = 18.dp).background(NuvioTheme.colors.Border))
}

@OptIn(ExperimentalFoundationApi::class)
/** Refresh: a round Nuvio tab (ui/components/NuvioTabs.kt) with the icon. */
@Composable
internal fun IconPill(modifier: Modifier = Modifier, onClick: () -> Unit) {
    com.nuvio.tv.ui.components.NuvioTabSurface(
        selected = false,
        onClick = onClick,
        modifier = modifier.size(com.nuvio.tv.ui.components.NUVIO_TAB_ROUND),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
    ) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.tv.material3.Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.iptv_calendar_ui_refresh), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun TagChip(tag: CalendarTag) {
    val (bg, fg) = when (tag) {
        CalendarTag.NEW -> LIVE_RED to CalendarLook.OnImage
        // Nuvio's own badge colours (Continue Watching and Nuvio's Calendar).
        CalendarTag.SERIES_PREMIERE -> com.nuvio.tv.ui.components.CwPremiereBadgeColor to CalendarLook.OnImage
        CalendarTag.SEASON_PREMIERE -> com.nuvio.tv.ui.components.CwNewSeasonBadgeColor to CalendarLook.OnImage
        CalendarTag.SEASON_FINALE, CalendarTag.SERIES_FINALE -> CalendarLook.Finale to CalendarLook.OnImage
        CalendarTag.AT_HOME -> CalendarLook.Good to CalendarLook.OnImage
        CalendarTag.IN_THEATERS, CalendarTag.ON_DISC -> CalendarLook.Release to CalendarLook.ReleaseInk
        CalendarTag.ON_TV -> CalendarLook.OnTv to CalendarLook.OnImage
    }
    LiveTag(stringResource(tag.label).uppercase(), bg, fg)
}

/** Nothing to show, or it couldn't load: one line of what's going on and, when there is one, the thing to do. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EmptyNote(text: String, headline: String? = null, action: String? = null, actionFocus: FocusRequester? = null, onAction: () -> Unit = {}) {
    val theme = NuvioTheme.colors
    Box(Modifier.fillMaxSize().padding(top = 24.dp, start = com.nuvio.tv.mobile.mobileDp(64.dp, 12.dp), end = com.nuvio.tv.mobile.mobileDp(40.dp, 12.dp)), contentAlignment = Alignment.TopStart) {
        Column(
            Modifier.skinCard(RoundedCornerShape(12.dp), theme.BackgroundElevated).padding(horizontal = 20.dp, vertical = 16.dp).width(620.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (headline != null) LiveText(headline, size = CalendarType.Title, weight = FontWeight.SemiBold)
            LiveText(text, size = CalendarType.Title, color = theme.TextSecondary, maxLines = 4)
            if (action != null) {
                Spacer(Modifier.height(6.dp))
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(50)
                Box(
                    Modifier
                        .then(if (actionFocus != null) Modifier.focusRequester(actionFocus) else Modifier)
                        .clip(shape)
                        .background(theme.Secondary)
                        .focusRing(focused, shape)
                        .onFocusChanged { focused = it.isFocused }
                        .combinedClickable(role = Role.Button, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onAction)
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) { LiveText(action, size = CalendarType.Body, weight = FontWeight.SemiBold, color = theme.OnSecondary) }
            }
        }
    }
}

internal fun whenOf(e: CalendarEntry): Long =
    calendarWhenOf(e, ZoneId.systemDefault())

@Composable
internal fun cardTime(e: CalendarEntry, use24h: Boolean): String {
    val airMs = e.airMs
    return when {
        e.kind == CalendarKind.MOVIE && CalendarTag.ON_TV in e.tags && airMs != null -> formatClock(airMs, use24h)
        e.kind == CalendarKind.MOVIE -> if (CalendarTag.IN_THEATERS in e.tags) stringResource(R.string.iptv_calendar_ui_in_theaters) else if (CalendarTag.ON_DISC in e.tags) stringResource(R.string.iptv_calendar_ui_on_disc) else stringResource(R.string.iptv_calendar_ui_at_home)
        airMs != null && !e.streaming -> formatClock(airMs, use24h)
        e.streaming -> stringResource(R.string.iptv_calendar_ui_streaming)
        else -> stringResource(R.string.iptv_calendar_ui_all_day)
    }
}

/** "In 3 h", "Tomorrow", "In 5 days", "2 days ago". */
@Composable
internal fun soonText(e: CalendarEntry, now: Long, today: LocalDate, c: android.content.Context): String {
    val at = whenOf(e)
    val days = ChronoUnit.DAYS.between(today, e.day)
    return when {
        at <= now && days == 0L -> c.getString(R.string.iptv_calendar_day_today)
        at <= now -> if (days == -1L) c.getString(R.string.iptv_calendar_day_yesterday) else c.getString(R.string.iptv_calendar_days_ago, -days)
        days == 0L && e.airMs != null -> ((at - now) / 3_600_000L).let { h -> if (h < 1) c.getString(R.string.iptv_calendar_in_minutes, ((at - now) / 60_000L).coerceAtLeast(1)) else c.getString(R.string.iptv_calendar_in_hours, h) }
        days == 0L -> c.getString(R.string.iptv_calendar_day_today)
        days == 1L -> c.getString(R.string.iptv_calendar_day_tomorrow)
        else -> c.getString(R.string.iptv_calendar_in_days, days)
    }
}

internal fun dayWord(c: android.content.Context, day: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(today, day)) {
    0L -> c.getString(R.string.iptv_calendar_day_today)
    1L -> c.getString(R.string.iptv_calendar_day_tomorrow)
    -1L -> c.getString(R.string.iptv_calendar_day_yesterday)
    in 2L..6L -> day.format(DateTimeFormatter.ofPattern("EEEE"))
    else -> day.format(DateTimeFormatter.ofPattern("EEE MMM d"))
}

/** Whether it has a show or movie page to open (shows TVmaze alone knows, like many news shows, don't). */
internal fun hasPage(e: CalendarEntry): Boolean = !e.contentId.startsWith("tvmaze:")
