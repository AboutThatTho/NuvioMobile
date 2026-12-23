package com.nuvio.tv.livetv.calendar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.LIVE_RED
import com.nuvio.tv.livetv.ui.LiveTag
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.spokenName
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The agenda on an upright phone: a heading per day and a full-width row per episode, movie or game. The TV's rows
 * across, with the date down the side, left room for one card and a half.
 */
@Composable
internal fun CalendarPhoneAgenda(
    entries: List<CalendarEntry>,
    newestFirst: Boolean,
    use24h: Boolean,
    now: Long,
    status: (CalendarEntry) -> CalendarLiveStatus,
    onOpen: (CalendarEntry) -> Unit,
    onOptions: (CalendarEntry) -> Unit,
) {
    val today = LocalDate.now()
    val days = remember(entries, newestFirst) {
        entries.distinctBy { it.key }.groupBy { it.day }.toList().let { d -> if (newestFirst) d.sortedByDescending { it.first } else d.sortedBy { it.first } }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        days.forEach { (day, list) ->
            item(key = "day_$day") {
                AgendaDay(day, today)
            }
            items(list, key = { it.key }) { e -> AgendaRow(e, use24h, now, status(e), onClick = { onOpen(e) }, onHold = { onOptions(e) }) }
        }
    }
}

/** "Today  Dec 22, 2026": the heading over a day's rows. */
@Composable
internal fun AgendaDay(day: LocalDate, today: LocalDate) {
    val dayName = remember { DateTimeFormatter.ofPattern("EEEE") }
    val date = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    Row(Modifier.padding(start = 4.dp, top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        LiveText(
            if (day == today) stringResource(R.string.iptv_calendar_today) else day.format(dayName).replaceFirstChar { it.titlecase() },
            size = CalendarType.Title, weight = FontWeight.Bold,
            color = if (day == today) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextPrimary
        )
        Spacer(Modifier.width(8.dp))
        LiveText(day.format(date), size = CalendarType.Body, color = NuvioTheme.colors.TextSecondary)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AgendaRow(e: CalendarEntry, use24h: Boolean, now: Long, st: CalendarLiveStatus, onClick: () -> Unit, onHold: () -> Unit) {
    val airMs = e.airMs
    val onNow = e.live || (airMs != null && now in airMs until airMs + (e.runtimeMin ?: 30) * 60_000L)
    val game = e.kind == CalendarKind.GAME && e.teams.size == 2
    val vs = stringResource(R.string.iptv_calendar_vs)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 84.dp).clip(RoundedCornerShape(14.dp)).background(NuvioTheme.colors.BackgroundCard)
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onHold).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(width = 120.dp, height = 68.dp).clip(RoundedCornerShape(10.dp)).background(NuvioTheme.colors.BackgroundElevated), contentAlignment = Alignment.Center) {
            if (game) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                e.teams.forEach { coil3.compose.AsyncImage(model = it.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(42.dp)) }
            } else (if (e.spoiler) e.background ?: e.poster else e.episodeImage ?: e.background ?: e.poster)?.let {
                coil3.compose.AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            LiveText(
                if (game) e.teams.joinToString(" $vs ") { it.name } else e.title,
                size = CalendarType.Title, weight = FontWeight.SemiBold, maxLines = 2
            )
            val second = when (e.kind) {
                CalendarKind.GAME -> e.score ?: e.note ?: e.league.orEmpty()
                CalendarKind.MOVIE -> e.note ?: stringResource(R.string.iptv_calendar_ui_movie)
                else -> listOfNotNull(e.episodeCode, seasonDrop(e), if (e.spoiler) null else e.episodeTitle).joinToString(" · ")
            }
            if (second.isNotBlank()) LiveText(second, size = CalendarType.Small, color = NuvioTheme.colors.TextSecondary)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (onNow) LiveTag(stringResource(R.string.iptv_gx_tag_live), LIVE_RED, CalendarLook.OnImage)
                LiveText(
                    listOfNotNull(cardTime(e, use24h).takeIf { it.isNotBlank() }, e.guide?.channelName ?: e.network).joinToString(" · "),
                    size = CalendarType.Small, weight = FontWeight.Medium, color = NuvioTheme.colors.TextPrimary, modifier = Modifier.weight(1f, fill = false)
                )
                if (e.watched) LiveTag("✓", CalendarLook.ImageTag, CalendarLook.OnImage, Modifier.spokenName(stringResource(R.string.episodes_cd_watched)))
                LiveBadges(st, compact = true)
            }
        }
    }
}
