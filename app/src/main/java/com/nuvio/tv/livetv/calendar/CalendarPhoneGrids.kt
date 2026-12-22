package com.nuvio.tv.livetv.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.spokenName
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/*
 * Week and Month on an upright phone: the days are a strip (or a small month) to tap, and what's on is the agenda's
 * full-width rows under it. The TV's seven columns left two letters of each title.
 */

/** A week: its seven days, then every day of it that has something. A day tapped shows that day alone; again, all. */
@Composable
internal fun CalendarPhoneWeek(
    entries: List<CalendarEntry>, use24h: Boolean, now: Long,
    status: (CalendarEntry) -> CalendarLiveStatus, onOpen: (CalendarEntry) -> Unit, onOptions: (CalendarEntry) -> Unit,
) {
    val today = LocalDate.now()
    val firstDow = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    val thisWeek = today.with(TemporalAdjusters.previousOrSame(firstDow))
    var start by rememberSaveable { mutableStateOf(thisWeek) }
    var picked by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    val byDay = rememberCalendarWeekDays(entries, start)
    fun show(week: LocalDate) { start = week; picked = null }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        val format = remember { DateTimeFormatter.ofPattern("MMM d") }
        Turner(
            title = start.format(format) + " – " + start.plusDays(6).format(format), away = start != thisWeek,
            onBack = { show(start.minusWeeks(1)) }, onNext = { show(start.plusWeeks(1)) }, onToday = { show(thisWeek) }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (d in 0L until 7L) start.plusDays(d).let { day ->
                Day(day, byDay[day].orEmpty().isNotEmpty(), day == today, day == picked, faded = false, name = true, Modifier.weight(1f)) {
                    picked = if (picked == day) null else day
                }
            }
        }
        val days = (0L until 7L).map { start.plusDays(it) }.filter { picked?.equals(it) ?: byDay[it].orEmpty().isNotEmpty() }
        DayLists(days, byDay, today, use24h, now, status, onOpen, onOptions)
    }
}

/** A month: its days with a dot where something is on, and the tapped day's list under them. */
@Composable
internal fun CalendarPhoneMonth(
    entries: List<CalendarEntry>, use24h: Boolean, now: Long,
    status: (CalendarEntry) -> CalendarLiveStatus, onOpen: (CalendarEntry) -> Unit, onOptions: (CalendarEntry) -> Unit,
) {
    val today = LocalDate.now()
    val firstDow = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    var month by rememberSaveable { mutableStateOf(YearMonth.now()) }
    var picked by rememberSaveable { mutableStateOf(today) }
    val byDay = remember(entries) { entries.distinctBy { it.key }.groupBy { it.day } }
    fun show(m: YearMonth) { month = m; picked = if (m == YearMonth.from(today)) today else m.atDay(1) }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Turner(
            title = month.format(remember { DateTimeFormatter.ofPattern("MMMM yyyy") }), away = month != YearMonth.from(today),
            onBack = { show(month.minusMonths(1)) }, onNext = { show(month.plusMonths(1)) }, onToday = { show(YearMonth.from(today)) }
        )
        val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(firstDow))
        val weeks = (0L until 6L).map { first.plusWeeks(it) }.filter { !it.isAfter(month.atEndOfMonth()) }
        Row(Modifier.fillMaxWidth()) {
            for (d in 0L until 7L) DayName(first.plusDays(d), Modifier.weight(1f))
        }
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (d in 0L until 7L) week.plusDays(d).let { day ->
                    Day(day, byDay[day].orEmpty().isNotEmpty(), day == today, day == picked, faded = YearMonth.from(day) != month, name = false, Modifier.weight(1f)) {
                        month = YearMonth.from(day)
                        picked = day
                    }
                }
            }
        }
        DayLists(listOf(picked), byDay, today, use24h, now, status, onOpen, onOptions)
    }
}

/** "‹  December 2026  ›" with Today when you're somewhere else. */
@Composable
private fun Turner(title: String, away: Boolean, onBack: () -> Unit, onNext: () -> Unit, onToday: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        LiveText(title, size = CalendarType.Large, weight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 4.dp))
        if (away) Pill(stringResource(R.string.iptv_calendar_ui_today), false, onClick = onToday)
        Pill("‹", false, Modifier.spokenName(stringResource(R.string.music_p2_previous)), onClick = onBack)
        Pill("›", false, Modifier.spokenName(stringResource(R.string.music_p2_next)), onClick = onNext)
    }
}

@Composable
private fun DayName(day: LocalDate, modifier: Modifier = Modifier) = LiveText(
    day.format(remember { DateTimeFormatter.ofPattern("EEE") }), size = CalendarType.Tiny, weight = FontWeight.SemiBold,
    color = NuvioTheme.colors.TextSecondary, align = TextAlign.Center, modifier = modifier
)

@Composable
private fun Day(day: LocalDate, busy: Boolean, today: Boolean, picked: Boolean, faded: Boolean, name: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val theme = NuvioTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.height(if (name) 62.dp else 44.dp).clip(shape)
            .background(if (picked) theme.FocusBackground else Color.Transparent)
            .border(1.5.dp, if (picked) theme.Secondary else Color.Transparent, shape)
            .clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (name) DayName(day)
        LiveText(
            day.dayOfMonth.toString(), size = CalendarType.Title, weight = if (busy || today) FontWeight.Bold else FontWeight.Medium,
            color = when { today -> theme.Secondary; faded -> theme.TextSecondary.copy(alpha = 0.5f); busy -> theme.TextPrimary; else -> theme.TextSecondary }
        )
        Spacer(Modifier.height(2.dp))
        Box(Modifier.size(5.dp).clip(CircleShape).background(if (busy) theme.Secondary else Color.Transparent))
    }
}

/** [days], each with its heading and rows; a day with nothing on says so. */
@Composable
private fun DayLists(
    days: List<LocalDate>, byDay: Map<LocalDate, List<CalendarEntry>>, today: LocalDate, use24h: Boolean, now: Long,
    status: (CalendarEntry) -> CalendarLiveStatus, onOpen: (CalendarEntry) -> Unit, onOptions: (CalendarEntry) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEach { day ->
            val list = byDay[day].orEmpty()
            item(key = "day_$day") { AgendaDay(day, today) }
            if (list.isEmpty()) item(key = "none_$day") {
                LiveText(stringResource(R.string.iptv_calendar_ui_nothing_on_day), size = CalendarType.Body, color = NuvioTheme.colors.TextSecondary, modifier = Modifier.padding(start = 4.dp))
            }
            items(list, key = { it.key }) { e -> AgendaRow(e, use24h, now, status(e), onClick = { onOpen(e) }, onHold = { onOptions(e) }) }
        }
    }
}
