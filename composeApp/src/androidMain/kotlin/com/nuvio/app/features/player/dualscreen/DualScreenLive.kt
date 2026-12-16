package com.nuvio.app.features.player.dualscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.livetv.data.LiveTvRepository
import com.nuvio.app.features.livetv.model.EpgProgram
import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.model.LiveTvClock
import com.nuvio.app.features.livetv.ui.LiveGroupSection
import com.nuvio.app.features.livetv.ui.LiveTvViewState
import kotlinx.coroutines.delay
import java.util.Date

private const val GUIDE_BEHIND_MS = 4 * 60 * 60_000L
private const val GUIDE_AHEAD_MS = 4 * 60 * 60_000L
private const val MAX_GUIDE_CHANNELS = 400

/** Live TV lookups for the second screen: groups, channel order and the last channel watched. */
internal object DualScreenLiveTv {
    private var currentKey: String? = null
    private var previousKey: String? = null

    fun sections(): List<LiveGroupSection> =
        LiveTvViewState.list.value.sections.filter { it.channels.isNotEmpty() && !it.group.locked }

    fun sectionFor(sections: List<LiveGroupSection>, groupId: String?, playingKey: String?): LiveGroupSection? =
        sections.firstOrNull { it.group.id == groupId }
            ?: sections.firstOrNull { section -> playingKey != null && section.channels.any { it.key == playingKey } }
            ?: sections.firstOrNull()

    fun channelsFor(groupId: String?, playingKey: String?): List<LiveChannel> =
        sectionFor(sections(), groupId, playingKey)?.channels ?: LiveTvViewState.list.value.visible

    /** The channel [step] places away in the playing channel's group, wrapping round. */
    fun neighbor(playingKey: String, step: Int): LiveChannel? {
        val channels = sectionFor(sections(), null, playingKey)?.channels ?: LiveTvViewState.list.value.visible
        if (channels.isEmpty()) return null
        val position = channels.indexOfFirst { it.key == playingKey }
        if (position < 0) return channels.first()
        return channels[(position + step).mod(channels.size)]
    }

    fun onChannelChanged(key: String?) {
        if (key == null || key == currentKey) return
        previousKey = currentKey
        currentKey = key
    }

    fun previousChannelKey(playingKey: String): String? = previousKey?.takeIf { it != playingKey }

    fun nowAndNext(programs: List<EpgProgram>?, now: Long): Pair<EpgProgram?, EpgProgram?> {
        if (programs.isNullOrEmpty()) return null to null
        val sorted = programs.sortedBy { it.startMs }
        val current = sorted.firstOrNull { it.startMs <= now && it.stopMs > now }
        val next = sorted.firstOrNull { it.startMs >= (current?.stopMs ?: now) }
        return current to next
    }
}

@Composable
private fun rememberLiveNow(): State<Long> = produceState(LiveTvClock.nowMs()) {
    while (true) {
        value = LiveTvClock.nowMs()
        delay(30_000L)
    }
}

/**
 * The channel list (or a now/next guide) for the playing channel's group, with the groups as
 * chips along the top. Tapping a channel switches to it in place.
 */
@Composable
internal fun LiveChannelsPanel(
    state: DualScreenPlayerState,
    groupId: String?,
    focusedIndex: Int,
    accent: Color,
    guide: Boolean,
    onSwitch: (Int, LiveChannel) -> Unit,
) {
    val context = LocalContext.current
    val listState by LiveTvViewState.list.collectAsState()
    val livePrograms by LiveTvRepository.programs.collectAsState()
    val now by rememberLiveNow()
    val sections = remember(listState) { listState.sections.filter { it.channels.isNotEmpty() && !it.group.locked } }
    val section = DualScreenLiveTv.sectionFor(sections, groupId, state.liveChannelKey)
    val channels = section?.channels ?: listState.visible

    var fetched by remember { mutableStateOf<Map<String, List<EpgProgram>>>(emptyMap()) }
    val window = now / (30 * 60_000L)
    LaunchedEffect(section?.group?.id, channels.size, window) {
        val keys = channels.take(MAX_GUIDE_CHANNELS).map { it.key }
        val out = HashMap<String, List<EpgProgram>>()
        keys.chunked(100).forEach { part ->
            runCatching { LiveTvRepository.programsIn(part, now - GUIDE_BEHIND_MS, now + GUIDE_AHEAD_MS) }
                .getOrNull()?.let { out += it }
            fetched = HashMap(out)
        }
    }
    fun programsOf(key: String): List<EpgProgram>? = fetched[key]?.takeIf { it.isNotEmpty() } ?: livePrograms[key]

    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Pair<LiveChannel, EpgProgram>?>(null) }
    // Search looks through every channel (name, number, or what's on now), not just this group.
    val shown = remember(channels, listState, query, fetched, livePrograms, now / 60_000L) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) channels
        else listState.visible.filter { c ->
            c.name.lowercase().contains(q) || c.number.toString() == q ||
                DualScreenLiveTv.nowAndNext(programsOf(c.key), now).first?.title?.lowercase()?.contains(q) == true
        }.take(MAX_GUIDE_CHANNELS)
    }
    if (query.isNotBlank()) {
        LaunchedEffect(shown.map { it.key }.take(100)) {
            val missing = shown.map { it.key }.filter { fetched[it] == null }.take(100)
            if (missing.isNotEmpty()) runCatching { LiveTvRepository.programsIn(missing, now - GUIDE_BEHIND_MS, now + GUIDE_AHEAD_MS) }
                .getOrNull()?.let { fetched = fetched + it }
        }
    }

    if (channels.isEmpty()) {
        Text(
            text = "No channels yet. Add a playlist under Live TV in Settings.",
            color = DualMuted,
            fontSize = 13.sp,
            modifier = Modifier.padding(12.dp),
        )
        return
    }

    val rows = rememberLazyListState()
    val playingIndex = shown.indexOfFirst { it.key == state.liveChannelKey }
    LaunchedEffect(section?.group?.id, guide, query.isBlank()) {
        if (playingIndex >= 0 && query.isBlank()) rows.scrollToItem((playingIndex - 1).coerceAtLeast(0)) else rows.scrollToItem(0)
    }
    LaunchedEffect(focusedIndex) {
        if (focusedIndex in shown.indices) rows.animateScrollToItem((focusedIndex - 1).coerceAtLeast(0))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            if (searching) {
                LiveSearchField(query = query, accent = accent, onQuery = { query = it }, onClose = { query = ""; searching = false }, modifier = Modifier.weight(1f))
            } else {
                Text(
                    text = "Search",
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(DualSurfaceRaised)
                        .clickable { searching = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Spacer(Modifier.width(6.dp))
                if (sections.size > 1) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items(sections) { group ->
                            val selected = group.group.id == section?.group?.id
                            Text(
                                text = group.group.title,
                                color = if (selected) accent else DualMuted,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) DualSurfaceRaised else DualSurface)
                                    .clickable { DualScreenGamepad.selectLiveGroup(group.group.id) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        if (shown.isEmpty()) {
            Text("Nothing matches \"$query\".", color = DualMuted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
            return@Column
        }

        if (guide) {
            val focus = picked ?: shown.firstOrNull { it.key == state.liveChannelKey }?.let { c ->
                DualScreenLiveTv.nowAndNext(programsOf(c.key), now).first?.let { c to it }
            }
            if (focus != null) {
                ProgramCard(
                    channel = focus.first,
                    program = focus.second,
                    now = now,
                    accent = accent,
                    context = context,
                    playing = focus.first.key == state.liveChannelKey,
                    onWatch = { onSwitch(channels.indexOf(focus.first), focus.first); picked = null },
                )
                Spacer(Modifier.height(6.dp))
            }
            GuideGrid(
                channels = shown,
                programsOf = ::programsOf,
                now = now,
                rows = rows,
                playingKey = state.liveChannelKey,
                focusedIndex = focusedIndex,
                pickedStart = picked?.let { it.first.key to it.second.startMs },
                accent = accent,
                onChannel = { c -> onSwitch(channels.indexOf(c), c) },
                onProgram = { c, p ->
                    if (p.startMs <= now && p.stopMs > now && picked?.second == p) onSwitch(channels.indexOf(c), c)
                    else picked = c to p
                },
            )
            return@Column
        }

        LazyColumn(
            state = rows,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(shown) { index, channel ->
                val (current, next) = DualScreenLiveTv.nowAndNext(programsOf(channel.key), now)
                ChannelRow(
                    channel = channel,
                    current = current,
                    next = next,
                    now = now,
                    playing = channel.key == state.liveChannelKey,
                    focused = index == focusedIndex,
                    accent = accent,
                    context = context,
                    onClick = { onSwitch(channels.indexOf(channel), channel) },
                )
            }
        }
    }
}

private const val DP_PER_MIN = 3.2f
private const val ROW_HEIGHT = 50

/** A search box for channels; typing on the Thor's own keyboard. */
@Composable
private fun LiveSearchField(query: String, accent: Color, onQuery: (String) -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(DualSurfaceRaised)
            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("Channel or show", color = DualMuted, fontSize = 13.sp)
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                cursorBrush = SolidColor(accent),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        Text("Close", color = accent, fontSize = 12.sp, modifier = Modifier.clickable { onClose() }.padding(start = 8.dp))
    }
}

/**
 * The guide as a real grid: channels down the side, time across (half-hour marks and a "now" line), every
 * programme a block you can tap. One tap shows it above; tapping what's on now again switches to it.
 */
@Composable
private fun GuideGrid(
    channels: List<LiveChannel>,
    programsOf: (String) -> List<EpgProgram>?,
    now: Long,
    rows: androidx.compose.foundation.lazy.LazyListState,
    playingKey: String?,
    focusedIndex: Int,
    pickedStart: Pair<String, Long>?,
    accent: Color,
    onChannel: (LiveChannel) -> Unit,
    onProgram: (LiveChannel, EpgProgram) -> Unit,
) {
    val context = LocalContext.current
    val start = remember(now / (30 * 60_000L)) { (now / (30 * 60_000L)) * 30 * 60_000L - 30 * 60_000L }
    val end = start + GUIDE_AHEAD_MS + 30 * 60_000L
    val totalWidth = ((end - start) / 60_000f * DP_PER_MIN).dp
    val scroll = rememberScrollState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(start) {
        // Open on "now", with a little of what just started showing.
        scroll.scrollTo(with(density) { ((now - start - 10 * 60_000L).coerceAtLeast(0) / 60_000f * DP_PER_MIN).dp.roundToPx() })
    }
    val labelWidth = 58.dp
    val nowX = ((now - start) / 60_000f * DP_PER_MIN).dp
    Column(Modifier.fillMaxSize()) {
        // Time ruler.
        Row(Modifier.fillMaxWidth().height(20.dp)) {
            Spacer(Modifier.width(labelWidth + 4.dp))
            Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(scroll)) {
                Box(Modifier.width(totalWidth).fillMaxHeight()) {
                    var t = start
                    while (t < end) {
                        Text(
                            formatClock(context, t),
                            color = DualMuted,
                            fontSize = 10.sp,
                            modifier = Modifier.offset(x = ((t - start) / 60_000f * DP_PER_MIN).dp + 3.dp),
                        )
                        t += 30 * 60_000L
                    }
                    Box(Modifier.offset(x = nowX).width(2.dp).fillMaxHeight().background(accent))
                }
            }
        }
        LazyColumn(state = rows, verticalArrangement = Arrangement.spacedBy(3.dp), contentPadding = PaddingValues(bottom = 8.dp), modifier = Modifier.fillMaxSize()) {
            itemsIndexed(channels) { index, c ->
                val playing = c.key == playingKey
                Row(Modifier.fillMaxWidth().height(ROW_HEIGHT.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(labelWidth)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (playing) accent.copy(alpha = 0.22f) else DualSurfaceRaised)
                            .then(if (index == focusedIndex) Modifier.border(2.dp, accent, RoundedCornerShape(8.dp)) else Modifier)
                            .clickable { onChannel(c) },
                    ) {
                        if (!c.logo.isNullOrBlank()) {
                            AsyncImage(model = c.logo, contentDescription = c.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(5.dp))
                        } else {
                            Text(c.name.take(6), color = Color.White, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(3.dp))
                        }
                        Text("${c.number}", color = DualMuted, fontSize = 8.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(scroll)) {
                        Box(Modifier.width(totalWidth).fillMaxHeight()) {
                            val list = programsOf(c.key).orEmpty().filter { it.stopMs > start && it.startMs < end }.sortedBy { it.startMs }
                            if (list.isEmpty()) {
                                Box(
                                    contentAlignment = Alignment.CenterStart,
                                    modifier = Modifier.offset(x = 0.dp).width(totalWidth).fillMaxHeight()
                                        .clip(RoundedCornerShape(8.dp)).background(DualSurface).clickable { onChannel(c) }.padding(horizontal = 8.dp),
                                ) { Text(c.name + " · no guide", color = DualMuted, fontSize = 12.sp, maxLines = 1) }
                            }
                            list.forEach { p ->
                                val from = maxOf(p.startMs, start)
                                val to = minOf(p.stopMs, end)
                                val x = ((from - start) / 60_000f * DP_PER_MIN).dp
                                val w = ((to - from) / 60_000f * DP_PER_MIN).dp - 2.dp
                                val airing = p.startMs <= now && p.stopMs > now
                                val isPicked = pickedStart?.first == c.key && pickedStart.second == p.startMs
                                Column(
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .offset(x = x)
                                        .width(w.coerceAtLeast(2.dp))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            when {
                                                airing && playing -> accent.copy(alpha = 0.35f)
                                                airing -> DualSurfaceRaised
                                                else -> DualSurface
                                            },
                                        )
                                        .then(if (isPicked) Modifier.border(2.dp, accent, RoundedCornerShape(8.dp)) else Modifier)
                                        .clickable { onProgram(c, p) }
                                        .padding(horizontal = 6.dp),
                                ) {
                                    Text(p.title, color = if (airing) Color.White else Color.White.copy(alpha = 0.78f), fontSize = 12.sp, fontWeight = if (airing) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(formatClock(context, p.startMs), color = DualMuted, fontSize = 10.sp, maxLines = 1)
                                }
                            }
                            Box(Modifier.offset(x = nowX).width(2.dp).fillMaxHeight().background(accent.copy(alpha = 0.8f)))
                        }
                    }
                }
            }
        }
    }
}

/** The programme you picked in the guide (or what's on now): title, time, progress, description, Watch. */
@Composable
private fun ProgramCard(
    channel: LiveChannel,
    program: EpgProgram,
    now: Long,
    accent: Color,
    context: android.content.Context,
    playing: Boolean,
    onWatch: () -> Unit,
) {
    val airing = program.startMs <= now && program.stopMs > now
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DualSurface)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                (if (airing) "Now" else if (program.startMs > now) "Later" else "Earlier") + " on ${channel.name}",
                color = DualMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(program.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(timeRange(context, program) + listOfNotNull(program.episode, program.category).joinToString("") { "  ·  $it" }, color = DualMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (airing) {
                Spacer(Modifier.height(4.dp))
                ProgramProgress(program = program, now = now, accent = accent)
            }
            program.description?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!playing && airing) {
            Spacer(Modifier.width(10.dp))
            Text(
                "Watch",
                color = Color.Black,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(accent).clickable { onWatch() }.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun NowOnCard(
    channel: LiveChannel,
    program: EpgProgram?,
    now: Long,
    accent: Color,
    context: android.content.Context,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DualSurface)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text("Now on ${channel.name}", color = DualMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = program?.title ?: "No guide info for this channel",
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (program != null) {
            Text(
                text = timeRange(context, program),
                color = DualMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(4.dp))
            ProgramProgress(program = program, now = now, accent = accent)
            program.description?.takeIf { it.isNotBlank() }?.let { description ->
                Spacer(Modifier.height(4.dp))
                Text(description, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ChannelRow(
    channel: LiveChannel,
    current: EpgProgram?,
    next: EpgProgram?,
    now: Long,
    playing: Boolean,
    focused: Boolean,
    accent: Color,
    context: android.content.Context,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (playing) accent.copy(alpha = 0.16f) else DualSurface)
            .then(if (focused) Modifier.border(2.dp, accent, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = 52.dp, height = 36.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(DualSurfaceRaised),
        ) {
            if (!channel.logo.isNullOrBlank()) {
                AsyncImage(
                    model = channel.logo,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(3.dp),
                )
            } else {
                Text(channel.number.toString(), color = DualMuted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${channel.number}  ${channel.name}",
                color = if (playing) accent else Color.White,
                fontSize = 14.sp,
                fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (current != null) {
                Text(current.title, color = DualMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                ProgramProgress(program = current, now = now, accent = accent)
            }
            if (next != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Next " + formatClock(context, next.startMs) + "  " + next.title,
                    color = DualFaint,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ProgramProgress(program: EpgProgram, now: Long, accent: Color) {
    val length = (program.stopMs - program.startMs).coerceAtLeast(1L)
    val fraction = ((now - program.startMs).toFloat() / length).coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.12f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(accent),
        )
    }
}

private fun timeRange(context: android.content.Context, program: EpgProgram): String {
    val format = android.text.format.DateFormat.getTimeFormat(context)
    return format.format(Date(program.startMs)) + " – " + format.format(Date(program.stopMs))
}

/** Favorite channels with what's on now, for the idle home screen. */
@Composable
internal fun FavoriteChannelsRow(
    accent: Color,
    onPlay: (LiveChannel) -> Unit,
) {
    val listState by LiveTvViewState.list.collectAsState()
    val livePrograms by LiveTvRepository.programs.collectAsState()
    val now by rememberLiveNow()
    val favorites = listState.favorites.take(20)
    if (favorites.isEmpty()) return
    Text("Favorite channels", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(favorites) { channel ->
            val (current, _) = DualScreenLiveTv.nowAndNext(livePrograms[channel.key], now)
            Column(
                modifier = Modifier
                    .width(128.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DualSurface)
                    .clickable { onPlay(channel) }
                    .padding(8.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(DualSurfaceRaised),
                ) {
                    if (!channel.logo.isNullOrBlank()) {
                        AsyncImage(
                            model = channel.logo,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(6.dp),
                        )
                    } else {
                        Text(channel.number.toString(), color = DualMuted, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(channel.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = current?.title ?: " ",
                    color = DualMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (current != null) {
                    Spacer(Modifier.height(4.dp))
                    ProgramProgress(program = current, now = now, accent = accent)
                }
            }
        }
    }
}
