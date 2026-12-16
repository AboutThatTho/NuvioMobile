package com.nuvio.app.features.player.dualscreen

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.horizontalScroll

import androidx.compose.ui.input.pointer.PointerEventPass

import androidx.compose.ui.input.pointer.pointerInput

import android.os.SystemClock

import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import java.util.Date

private val RemoteBackground = Color(0xFF050607)
private val RemoteSurface = Color(0xFF15181B)
private val RemoteSurfaceRaised = Color(0xFF22272C)
private val RemoteMuted = Color(0xFF9AA1A8)
private val RemoteFaint = Color(0xFF5E666E)

/** The bottom-screen menu closes by itself after this long without a button press. */
private const val MENU_IDLE_CLOSE_MS = 10_000L
private const val PANEL_IDLE_COLLAPSE_MS = 20_000L

/**
 * The touch-and-controller remote shown on the second display while a video plays on the main one.
 */
@Composable
internal fun DualScreenRemote(
    state: DualScreenPlayerState,
    actions: DualScreenPlayerActions?,
    host: DualScreenHost,
    onHide: () -> Unit,
) {
    // Thor: in a Watch Together room the bottom screen is the room (Nuvitars or chat) unless you pick the remote.
    val partyNow = com.nuvio.app.features.party.PartyRepository.state.collectAsState().value.party
    val roomMode by PartyRoomUi.mode.collectAsState()
    if (partyNow != null && roomMode != PartyRoomUi.Mode.Remote) {
        PartyRoom(party = partyNow, state = state, actions = actions)
        return
    }
    val pad by DualScreenGamepad.ui.collectAsState()
    val dimSeconds by DualScreenSettings.dimDelaySeconds.collectAsState()
    val ambilightOn by Ambilight.enabled.collectAsState()
    val lightsReport by JoystickLights.report.collectAsState()
    val ambilightStatus by Ambilight.status.collectAsState()
    val thunderStatus by Thunder.status.collectAsState()
    @Suppress("UNUSED_VARIABLE") val thunderStrength by DualScreenSettings.thunderStrength.collectAsState()
    val featureSet by DualScreenSettings.features.collectAsState()
    val accent = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val tap: (() -> Unit) -> Unit = { action ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        action()
    }

    val isLive = state.liveChannelKey != null
    val tabs = tabsFor(state)
    // Live TV opens on its channel list; leaving Live TV goes back to the normal tabs.
    LaunchedEffect(isLive) {
        if (pad.tab !in tabs || isLive) DualScreenGamepad.selectTab(tabs.first())
        if (!isLive) DualScreenGamepad.selectLiveGroup(null)
    }
    // A game turns up on the channel (or the channel changes to one): show it; gone: leave its tab.
    val hasGame = RemoteTab.Game in tabs
    LaunchedEffect(hasGame, state.liveChannelKey) {
        if (hasGame) DualScreenGamepad.selectTab(RemoteTab.Game)
        else if (pad.tab == RemoteTab.Game) DualScreenGamepad.selectTab(tabs.first())
    }
    LaunchedEffect(state.liveChannelKey) {
        DualScreenLiveTv.onChannelChanged(state.liveChannelKey)
    }

    LaunchedEffect(pad) {
        if (pad.menuOpen) {
            delay(MENU_IDLE_CLOSE_MS)
            DualScreenGamepad.closeMenu()
        }
    }

    // Opening a tab gives it the screen: the big controls fold into a slim bar until you're done.
    var touchExpanded by remember { mutableStateOf(false) }
    var lastPanelTouch by remember { mutableStateOf(0L) }
    val expanded = touchExpanded || pad.menuOpen
    LaunchedEffect(touchExpanded, lastPanelTouch) {
        if (touchExpanded) {
            delay(PANEL_IDLE_COLLAPSE_MS)
            touchExpanded = false
        }
    }
    val collapse = {
        touchExpanded = false
        DualScreenGamepad.closeMenu()
    }

    DimmableScreen(
        host = host,
        dimAfterMs = when {
            state.isPlaying -> if (dimSeconds > 0) dimSeconds * 1_000L else null
            else -> 60_000L
        },
        ambient = { AmbientProgress(state = state, accent = accent) },
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RemoteBackground),
    ) {
        // With Ambilight on, the light from the video takes the artwork's place.
        state.artworkUrl?.takeIf { !ambilightOn }?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(170.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(171.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to RemoteBackground.copy(alpha = 0.6f),
                            1f to RemoteBackground,
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (expanded) {
                CompactBar(
                    state = state,
                    accent = accent,
                    onPlayPause = { tap { actions?.togglePlayback() } },
                    onShowControls = { tap(collapse) },
                )
            } else {
            HeaderRow(
                state = state,
                onBlank = { tap { DualScreenGamepad.setBlanked(true) } },
                onHide = { tap(onHide) },
            )
            Spacer(Modifier.height(6.dp))
            Timeline(state = state, accent = accent, onSeekTo = { actions?.seekTo(it) })
            TransportRow(state = state, accent = accent, actions = actions, tap = tap)
            CastStrip(accent = accent, tap = tap)
            AiUpscaleStrip(state = state, actions = actions, accent = accent, tap = tap)
            AiDubStrip(state = state, actions = actions, accent = accent, tap = tap)
            }

            if (!expanded && (state.skipLabel != null || state.nextEpisodeLabel != null)) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    state.skipLabel?.let { label ->
                        PillButton(
                            label = label,
                            icon = Icons.Rounded.FastForward,
                            badge = "X",
                            filled = true,
                            accent = accent,
                            modifier = Modifier.weight(1f),
                            onClick = { tap { actions?.skip() } },
                        )
                    }
                    state.nextEpisodeLabel?.let { label ->
                        PillButton(
                            label = label,
                            icon = Icons.Rounded.SkipNext,
                            badge = if (state.skipLabel == null) "X" else null,
                            filled = state.skipLabel == null,
                            accent = accent,
                            modifier = Modifier.weight(1f),
                            onClick = { tap { actions?.playNextEpisode() } },
                        )
                    }
                }
            }

            DubQuestionStrip(accent = accent, tap = tap)
            Spacer(Modifier.height(10.dp))
            TabSelector(
                tabs = tabs,
                selected = pad.tab,
                menuOpen = pad.menuOpen,
                accent = accent,
                onSelect = { tab ->
                    tap {
                        if (tab == pad.tab && expanded) {
                            collapse()
                        } else {
                            DualScreenGamepad.selectTab(tab)
                            touchExpanded = true
                        }
                    }
                },
            )
            Spacer(Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        // Any touch or scroll in the panel keeps it open.
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                lastPanelTouch = SystemClock.uptimeMillis()
                                if (!expanded) touchExpanded = true
                            }
                        }
                    },
            ) {
                val focusedIndex = if (pad.menuOpen) pad.index else -1
                when (pad.tab) {
                    RemoteTab.Channels, RemoteTab.Guide -> LiveChannelsPanel(
                        state = state,
                        groupId = pad.liveGroupId,
                        focusedIndex = focusedIndex,
                        accent = accent,
                        guide = pad.tab == RemoteTab.Guide,
                        onSwitch = { index, channel ->
                            tap {
                                DualScreenGamepad.touched(pad.tab, index)
                                actions?.switchLiveChannel(channel.key)
                            }
                        },
                    )
                    RemoteTab.Subtitles -> TrackList(
                        rows = listOf(DualScreenTrack(key = "off", label = "Off", selected = state.subtitlesOff)) +
                            state.subtitleTracks,
                        focusedIndex = focusedIndex,
                        accent = accent,
                        emptyText = null,
                        onSelect = { index, track ->
                            tap {
                                DualScreenGamepad.touched(RemoteTab.Subtitles, index)
                                actions?.selectSubtitle(if (index == 0) null else track.key)
                            }
                        },
                    )
                    RemoteTab.Audio -> Column(modifier = Modifier.fillMaxSize()) {
                        DubStatusLine(accent = accent)
                        Box(modifier = Modifier.weight(1f)) {
                            TrackList(
                                rows = state.audioTracks,
                                focusedIndex = focusedIndex,
                                accent = accent,
                                emptyText = "Audio tracks appear once the video has loaded.",
                                onSelect = { index, track ->
                                    tap {
                                        DualScreenGamepad.touched(RemoteTab.Audio, index)
                                        actions?.selectAudio(track.key)
                                    }
                                },
                            )
                        }
                    }
                    RemoteTab.Info -> InfoPanel(state = state)
                    RemoteTab.Game -> state.liveChannelKey?.let { key -> SportsGamePanel(channelKey = key, accent = accent) }
                    RemoteTab.Lineup -> LineupPanel(
                        focusedIndex = focusedIndex,
                        accent = accent,
                        onSelect = { index, row ->
                            tap {
                                DualScreenGamepad.touched(RemoteTab.Lineup, index)
                                row.run?.invoke()
                            }
                        },
                    )
                    RemoteTab.More -> MoreGrid(
                        footer = listOfNotNull(
                            if (ambilightOn) "Ambilight: $ambilightStatus" else null,
                            if (ambilightOn || DualScreenSettings.Feature.RingEffects in featureSet) "Joystick lights: $lightsReport" else null,
                            if (DualScreenSettings.Feature.Thunder in featureSet) "4D Rumble: $thunderStatus" else null,
                        ).joinToString("\n").ifEmpty { null },
                        host = host,
                        entries = moreEntries(state),
                        focusedIndex = focusedIndex,
                        accent = accent,
                        onSelect = { index, entry ->
                            tap {
                                DualScreenGamepad.touched(RemoteTab.More, index)
                                actions?.let(entry.run)
                            }
                        },
                    )
                }
            }
            ControlsHint(menuOpen = pad.menuOpen, live = isLive)
        }

        // The TV list, over everything while it's open.
        CastPicker(accent = accent, tap = tap)
        if (partyNow != null) BoxScopeRoomPill(accent = accent, modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
    }
    }
}

@Composable
private fun HeaderRow(
    state: DualScreenPlayerState,
    onBlank: () -> Unit,
    onHide: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.title,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            state.episodeLabel?.let {
                Text(
                    text = it,
                    color = RemoteMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AiUpscaleBadge(accent = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        AiDubBadge(accent = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        SmallIconButton(icon = Icons.Rounded.Lock, description = "Lock touch", onClick = { DualScreenSettings.setTouchLocked(true) })
        Spacer(Modifier.width(6.dp))
        SmallIconButton(icon = Icons.Default.Power, description = "Turn this screen dark", onClick = onBlank)
        Spacer(Modifier.width(6.dp))
        SmallIconButton(icon = Icons.Rounded.VisibilityOff, description = "Hide remote", onClick = onHide)
    }
}

@Composable
private fun Timeline(
    state: DualScreenPlayerState,
    accent: Color,
    onSeekTo: (Long) -> Unit,
) {
    val context = LocalContext.current
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(0L)
    val liveFraction = if (duration > 0L) (state.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val shownFraction = scrubFraction ?: liveFraction
    val shownPositionMs = if (duration > 0L) (shownFraction * duration).toLong() else state.positionMs
    val remainingMs = (duration - shownPositionMs).coerceAtLeast(0L)
    val endsAt = if (duration > 0L && !state.isEnded) {
        val wallMs = (remainingMs / state.playbackSpeed.coerceAtLeast(0.1f)).toLong()
        "Ends " + android.text.format.DateFormat.getTimeFormat(context).format(Date(System.currentTimeMillis() + wallMs))
    } else {
        ""
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = shownFraction,
            onValueChange = { scrubFraction = it },
            onValueChangeFinished = {
                scrubFraction?.let { fraction ->
                    if (duration > 0L) onSeekTo((fraction * duration).toLong())
                }
                scrubFraction = null
            },
            enabled = duration > 0L,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                disabledThumbColor = Color.White.copy(alpha = 0.3f),
                disabledInactiveTrackColor = Color.White.copy(alpha = 0.12f),
            ),
            modifier = Modifier.fillMaxWidth().height(32.dp),
        )
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(formatTime(shownPositionMs), color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(endsAt, color = RemoteMuted, fontSize = 12.sp)
            Text(
                text = if (duration > 0L) "-" + formatTime(remainingMs) else "--:--",
                color = RemoteMuted,
                fontSize = 12.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TransportRow(
    state: DualScreenPlayerState,
    accent: Color,
    actions: DualScreenPlayerActions?,
    tap: (() -> Unit) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    ) {
        val liveKey = state.liveChannelKey
        if (liveKey != null) {
            TransportButton(Icons.Rounded.KeyboardArrowDown, "Channel down", 48.dp, "L1") {
                tap { DualScreenLiveTv.neighbor(liveKey, -1)?.let { actions?.switchLiveChannel(it.key) } }
            }
        } else {
            TransportButton(Icons.Rounded.FastRewind, "Back 30 seconds", 48.dp, "L1") { tap { actions?.seekBy(-30_000L) } }
        }
        TransportButton(Icons.Rounded.Replay10, "Back 10 seconds", 54.dp, "◀") { tap { actions?.seekBy(-10_000L) } }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(80.dp)) {
                if (state.isLoading && !state.isEnded) {
                    CircularProgressIndicator(
                        color = accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(80.dp),
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(70.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .clickable { tap { actions?.togglePlayback() } },
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        tint = readableOn(accent),
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            ButtonBadge("A")
        }
        TransportButton(Icons.Rounded.Forward10, "Forward 10 seconds", 54.dp, "▶") { tap { actions?.seekBy(10_000L) } }
        if (liveKey != null) {
            TransportButton(Icons.Rounded.KeyboardArrowUp, "Channel up", 48.dp, "R1") {
                tap { DualScreenLiveTv.neighbor(liveKey, 1)?.let { actions?.switchLiveChannel(it.key) } }
            }
        } else {
            TransportButton(Icons.Rounded.FastForward, "Forward 30 seconds", 48.dp, "R1") { tap { actions?.seekBy(30_000L) } }
        }
    }
}

@Composable
private fun TransportButton(
    icon: ImageVector,
    description: String,
    size: Dp,
    badge: String,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.height(80.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(RemoteSurface)
                    .clickable(onClick = onClick),
            ) {
                Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(size * 0.52f))
            }
        }
        ButtonBadge(badge)
    }
}

@Composable
private fun ButtonBadge(text: String) {
    Text(
        text = text,
        color = RemoteFaint,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .border(1.dp, RemoteFaint.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp),
    )
}

@Composable
private fun TabSelector(
    tabs: List<RemoteTab>,
    selected: RemoteTab,
    menuOpen: Boolean,
    accent: Color,
    onSelect: (RemoteTab) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(RemoteSurface)
            .border(1.dp, if (menuOpen) accent.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(12.dp))
            .padding(4.dp),
    ) {
        tabs.forEach { tab ->
            val isSelected = tab == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) RemoteSurfaceRaised else Color.Transparent)
                    .clickable { onSelect(tab) },
            ) {
                Text(
                    text = tab.label,
                    color = if (isSelected) accent else RemoteMuted,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = if (tabs.size > 4) 12.sp else 14.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TrackList(
    rows: List<DualScreenTrack>,
    focusedIndex: Int,
    accent: Color,
    emptyText: String?,
    onSelect: (Int, DualScreenTrack) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(focusedIndex, rows.size) {
        if (focusedIndex in rows.indices) listState.animateScrollToItem(focusedIndex)
    }
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(bottom = 8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(rows) { index, track ->
            TrackRow(
                label = track.label,
                detail = track.detail,
                selected = track.selected,
                focused = index == focusedIndex,
                accent = accent,
                onClick = { onSelect(index, track) },
            )
        }
        if (rows.isEmpty() && emptyText != null) {
            item {
                Text(
                    text = emptyText,
                    color = RemoteMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun TrackRow(
    label: String,
    detail: String?,
    selected: Boolean,
    focused: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.16f) else RemoteSurface)
            .focusRing(focused, accent, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = if (selected) accent else Color.White,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    color = RemoteMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = accent, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun MoreGrid(
    footer: String?,
    host: DualScreenHost,
    entries: List<MoreEntry>,
    focusedIndex: Int,
    accent: Color,
    onSelect: (Int, MoreEntry) -> Unit,
) {
    val rows = entries.withIndex().toList().chunked(2)
    val listState = rememberLazyListState()
    LaunchedEffect(focusedIndex, entries.size) {
        if (focusedIndex in entries.indices) listState.animateScrollToItem(focusedIndex / 2 + 1)
    }
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            QuickSliders(host = host, accent = accent)
        }
        itemsIndexed(rows) { _, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { indexed ->
                    val index = indexed.index
                    val entry = indexed.value
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(66.dp)
                            .clip(shape)
                            .background(RemoteSurface)
                            .focusRing(index == focusedIndex, accent, shape)
                            .clickable { onSelect(index, entry) },
                    ) {
                        Icon(entry.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.height(3.dp))
                        Text(entry.label, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        entry.detail?.let { detail ->
                            Text(detail, color = RemoteMuted, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (footer != null) {
            item {
                Text(
                    text = footer,
                    color = RemoteMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                )
            }
        }
        item {
            Text(
                text = "Episodes, Sources and Chapters open on the top screen.",
                color = RemoteMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ControlsHint(menuOpen: Boolean, live: Boolean) {
    val text = when {
        menuOpen -> "▲▼ Move   ◀▶ Tab   A Choose   B Close"
        live -> "L1/R1 Channel   X Last channel   ▲▼ Menu   Select Screen off"
        else -> "▲▼ Menu   X Skip   Y Subtitles   Select Screen off"
    }
    Text(
        text = text,
        color = RemoteFaint,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    )
}

@Composable
private fun PillButton(
    label: String,
    icon: ImageVector,
    badge: String?,
    filled: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val background = if (filled) accent else RemoteSurface
    val content = if (filled) readableOn(accent) else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(23.dp))
            .background(background)
            .border(1.dp, if (filled) Color.Transparent else Color.White.copy(alpha = 0.12f), RoundedCornerShape(23.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            color = content,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (badge != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = badge,
                color = content.copy(alpha = 0.7f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .border(1.dp, content.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun SmallIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(RemoteSurface.copy(alpha = 0.85f))
            .clickable(onClick = onClick),
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

private fun Modifier.focusRing(focused: Boolean, accent: Color, shape: Shape): Modifier =
    if (focused) {
        this
            .border(2.dp, accent, shape)
            .background(Color.White.copy(alpha = 0.06f))
    } else {
        this
    }

private fun readableOn(background: Color): Color {
    val luminance = 0.2126f * background.red + 0.7152f * background.green + 0.0722f * background.blue
    return if (luminance > 0.6f) Color.Black else Color.White
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

/** Brightness (top screen) and volume, like the Flex mode panel. Touch only. */
@Composable
private fun QuickSliders(host: DualScreenHost, accent: Color) {
    var brightness by remember { mutableStateOf(host.topBrightness()) }
    var volume by remember { mutableStateOf(host.volumeFraction()) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(RemoteSurface)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        SliderRow(icon = Icons.Rounded.LightMode, label = "Brightness", value = brightness, accent = accent) {
            brightness = it
            host.setTopBrightness(it)
        }
        SliderRow(icon = Icons.AutoMirrored.Rounded.VolumeUp, label = "Volume", value = volume, accent = accent) {
            volume = it
            host.setVolumeFraction(it)
        }
    }
}

@Composable
private fun SliderRow(
    icon: ImageVector,
    label: String,
    value: Float,
    accent: Color,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onChange,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
            ),
            modifier = Modifier.weight(1f).height(36.dp),
        )
    }
}

/** What's on screen and who's in it, like an X-Ray panel under the video. */
@Composable
private fun InfoPanel(state: DualScreenPlayerState) {
    // Who's on screen looks only while this tab is open.
    val onScreenOn by DualScreenSettings.feature(DualScreenSettings.Feature.OnScreenCast).collectAsState()
    androidx.compose.runtime.DisposableEffect(onScreenOn) {
        OnScreenCast.setWatching(onScreenOn)
        onDispose { OnScreenCast.setWatching(false) }
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (onScreenOn && state.cast.isNotEmpty() && state.liveChannelKey == null) {
            item { OnScreenRow() }
        }
        if (state.facts.isNotEmpty()) {
            item {
                Text(
                    text = state.facts.joinToString("  ·  "),
                    color = RemoteMuted,
                    fontSize = 12.sp,
                )
            }
        }
        state.overview?.let { overview ->
            item {
                Text(text = overview, color = Color.White, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        state.upNext?.let { next ->
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(RemoteSurface)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Text("Up next", color = RemoteMuted, fontSize = 11.sp)
                    Text(next, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (state.cast.isNotEmpty()) {
            item {
                Text("Cast", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            itemsIndexed(state.cast) { _, person ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(RemoteSurfaceRaised),
                    ) {
                        person.photoUrl?.let { photo ->
                            AsyncImage(
                                model = photo,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(person.name, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        person.role?.takeIf { it.isNotBlank() }?.let { role ->
                            Text(role, color = RemoteMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (state.overview == null && state.cast.isEmpty() && state.facts.isEmpty()) {
            item {
                Text("Details appear once the title info has loaded.", color = RemoteMuted, fontSize = 13.sp)
            }
        }
    }
}

/** Dim view while the video plays: a thin progress line and the time, easy on an OLED. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.AmbientProgress(state: DualScreenPlayerState, accent: Color) {
    val context = LocalContext.current
    val now by rememberClock()
    val duration = state.durationMs.coerceAtLeast(0L)
    val fraction = if (duration > 0L) (state.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .align(Alignment.Center)
            .fillMaxWidth()
            .padding(horizontal = 36.dp),
    ) {
        Text(
            text = formatClock(context, now),
            color = Color.White.copy(alpha = 0.28f),
            fontSize = 40.sp,
            fontWeight = FontWeight.Light,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = state.title + (state.episodeLabel?.let { "  ·  $it" } ?: ""),
            color = Color.White.copy(alpha = 0.22f),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.1f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction)
                    .background(accent.copy(alpha = 0.45f)),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = formatTime(state.positionMs) + (if (duration > 0L) " / " + formatTime(duration) else ""),
            color = Color.White.copy(alpha = 0.2f),
            fontSize = 11.sp,
        )
    }
}


/** While casting (or when there's news about casting): which TV, and a way to stop. */
@Composable
private fun CastStrip(accent: Color, tap: (() -> Unit) -> Unit) {
    val cast by ThorCast.ui.collectAsState()
    val device = cast.deviceName
    val message = cast.message
    if (device == null && message == null && !cast.connecting) return
    // Linked to Nuvio TV Thor and playing here: swipe up on this strip to send it to the TV.
    val canThrow = device != null && !cast.casting && !cast.connecting && ThorCast.isLink()
    Spacer(Modifier.height(8.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .handoffSwipe(up = true, enabled = canThrow) { ThorCast.loadCurrent() }
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (cast.casting) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(Icons.Rounded.Cast, contentDescription = null, tint = if (cast.casting) accent else Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = when {
                    cast.connecting -> "Connecting to TV…"
                    cast.casting -> "Playing on $device"
                    canThrow -> "Swipe up to watch on $device"
                    device != null -> "Connected to $device"
                    else -> "Casting"
                },
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            message?.let {
                Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        when {
            device != null && !cast.casting && !cast.connecting -> Text(
                "Cast",
                color = accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { tap { ThorCast.loadCurrent() } }.padding(6.dp),
            )
            device != null -> Text(
                "Stop",
                color = accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { tap { ThorCast.stopCasting() } }.padding(6.dp),
            )
            message != null -> Text(
                "OK",
                color = accent,
                fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { tap { ThorCast.clearMessage() } }.padding(6.dp),
            )
        }
    }
}


/** The playback controls folded down while a tab is open: tap to bring them back. */
@Composable
private fun CompactBar(
    state: DualScreenPlayerState,
    accent: Color,
    onPlayPause: () -> Unit,
    onShowControls: () -> Unit,
) {
    val fraction = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(RemoteSurface)
            .clickable(onClick = onShowControls)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White)
                .clickable(onClick = onPlayPause),
        ) {
            Icon(
                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                tint = Color.Black,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = listOfNotNull(state.title, state.episodeLabel).joinToString(" · "),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.18f)),
            ) {
                Box(modifier = Modifier.fillMaxWidth(fraction).height(3.dp).background(accent))
            }
        }
        Spacer(Modifier.width(8.dp))
        AiUpscaleBadge(accent = accent)
        Spacer(Modifier.width(10.dp))
        Text(
            text = formatTime(state.positionMs),
            color = RemoteMuted,
            fontSize = 12.sp,
        )
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Show controls", tint = RemoteMuted, modifier = Modifier.size(22.dp))
    }
}


/** Choose a TV: Chromecasts, Google TVs and Android TVs found on the Wi-Fi. */
@Composable
private fun CastPicker(accent: Color, tap: (() -> Unit) -> Unit) {
    val cast by ThorCast.ui.collectAsState()
    if (!cast.picking) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .clickable { tap { ThorCast.closePicker() } }
            .padding(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(RemoteSurface)
                .clickable(enabled = false) {}
                // Many TVs, or a small screen: the list scrolls.
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Cast, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("Cast to TV", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    "Cancel",
                    color = accent,
                    fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { tap { ThorCast.closePicker() } }.padding(6.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            if (cast.devices.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 14.dp)) {
                    androidx.compose.material3.CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Looking for TVs on your Wi-Fi… Make sure the TV is on and on the same network.",
                        color = RemoteMuted,
                        fontSize = 13.sp,
                    )
                }
            }
            cast.devices.forEachIndexed { index, tv ->
                val focused = index == cast.pickIndex
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (focused) accent.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f))
                        .border(1.dp, if (focused) accent else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable { tap { ThorCast.connect(tv) } }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    Icon(Icons.Rounded.Tv, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tv.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        tv.model?.let { Text(it, color = RemoteMuted, fontSize = 12.sp, maxLines = 1) }
                    }
                    if (focused) Text("A", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (cast.devices.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("▲▼ choose · A cast · B cancel", color = RemoteMuted, fontSize = 11.sp)
            }
        }
    }
}


/** Prefer English dub: what it found on this source. */
@Composable
private fun DubStatusLine(accent: Color) {
    val mode by com.nuvio.app.features.thor.DubPreference.mode.collectAsState()
    val status by com.nuvio.app.features.thor.DubPreference.status.collectAsState()
    if (mode == com.nuvio.app.features.thor.DubMode.Off) return
    val current = status ?: return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Icon(
            Icons.Rounded.Translate,
            contentDescription = null,
            tint = when (current.english) {
                true -> accent
                false -> Color(0xFFFFB74D)
                null -> RemoteMuted
            },
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(current.message, color = Color.White, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** "Ask me": this source has no English audio. Keep watching, or try another source? */
@Composable
private fun DubQuestionStrip(accent: Color, tap: (() -> Unit) -> Unit) {
    val question by com.nuvio.app.features.thor.DubPreference.question.collectAsState()
    val q = question ?: return
    Spacer(Modifier.height(8.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFFFB74D).copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(q.message, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Try another source",
                color = Color.Black,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent)
                    .clickable { tap { com.nuvio.app.features.thor.DubPreference.answer(tryAnother = true) } }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
            Text(
                "Keep watching",
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.1f))
                    .clickable { tap { com.nuvio.app.features.thor.DubPreference.answer(tryAnother = false) } }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}

/** The "Up next" tab: skip, Up Next, and what's coming on the channel. */
@Composable
private fun LineupPanel(
    focusedIndex: Int,
    accent: Color,
    onSelect: (Int, LineupRow) -> Unit,
) {
    // Read so the list follows changes.
    @Suppress("UNUSED_VARIABLE") val air by com.nuvio.app.features.thor.MyChannels.onAir.collectAsState()
    @Suppress("UNUSED_VARIABLE") val data by com.nuvio.app.features.thor.MyChannels.data.collectAsState()
    val rows = lineupRows()
    if (rows.isEmpty()) {
        Text("Nothing queued.", color = RemoteMuted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
        return
    }
    androidx.compose.foundation.lazy.LazyColumn(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(rows.size) { index ->
            val row = rows[index]
            val focused = index == focusedIndex
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (focused) RemoteSurfaceRaised else RemoteSurface)
                    .border(1.dp, if (focused) accent else Color.Transparent, RoundedCornerShape(12.dp))
                    .then(if (row.run != null) Modifier.clickable { onSelect(index, row) } else Modifier)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                row.image?.let { url ->
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(width = 64.dp, height = 38.dp).clip(RoundedCornerShape(6.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(row.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    row.detail?.let { Text(it, color = RemoteMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                row.action?.let {
                    Spacer(Modifier.width(8.dp))
                    Text(it, color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}


/** Who's on screen (beta): the cast members recognised in the current shot. */
@Composable
private fun OnScreenRow() {
    val people by OnScreenCast.people.collectAsState()
    val status by OnScreenCast.status.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(RemoteSurface)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("On screen now", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("BETA", color = RemoteMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        if (people.isEmpty()) {
            Text(status.ifBlank { "Looking for faces…" }, color = RemoteMuted, fontSize = 12.sp)
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                people.forEach { person ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = person.photo,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(RemoteSurfaceRaised),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(person.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            person.role?.takeIf { it.isNotBlank() }?.let {
                                Text("as $it", color = RemoteMuted, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
