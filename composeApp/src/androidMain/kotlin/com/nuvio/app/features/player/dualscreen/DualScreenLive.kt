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
    val playingIndex = channels.indexOfFirst { it.key == state.liveChannelKey }
    LaunchedEffect(section?.group?.id, guide) {
        if (playingIndex >= 0) rows.scrollToItem((playingIndex - 1).coerceAtLeast(0))
    }
    LaunchedEffect(focusedIndex) {
        if (focusedIndex in channels.indices) rows.animateScrollToItem((focusedIndex - 1).coerceAtLeast(0))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (sections.size > 1) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 6.dp),
                modifier = Modifier.fillMaxWidth(),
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

        if (guide) {
            val playing = channels.firstOrNull { it.key == state.liveChannelKey }
            if (playing != null) {
                val (current, _) = DualScreenLiveTv.nowAndNext(programsOf(playing.key), now)
                NowOnCard(channel = playing, program = current, now = now, accent = accent, context = context)
                Spacer(Modifier.height(6.dp))
            }
        }

        LazyColumn(
            state = rows,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(channels) { index, channel ->
                val (current, next) = DualScreenLiveTv.nowAndNext(programsOf(channel.key), now)
                ChannelRow(
                    channel = channel,
                    current = current,
                    next = next.takeIf { guide },
                    now = now,
                    playing = channel.key == state.liveChannelKey,
                    focused = index == focusedIndex,
                    accent = accent,
                    context = context,
                    onClick = { onSwitch(index, channel) },
                )
            }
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
