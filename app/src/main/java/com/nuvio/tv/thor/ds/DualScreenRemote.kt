package com.nuvio.tv.thor.ds

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.rounded.Fullscreen

import androidx.compose.material.icons.rounded.Close

import androidx.compose.material.icons.rounded.MoreVert

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.horizontalScroll

import androidx.compose.ui.input.pointer.PointerEventPass

import androidx.compose.ui.input.pointer.pointerInput

import android.os.SystemClock

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Theaters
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
    // Joining a watch party opens its theater (once per party: leaving the theater stays left).
    val partyRepo = remember { ThorData.deps()?.partyRepository() }
    val partyNow = partyRepo?.state?.collectAsState()?.value?.party
    LaunchedEffect(partyNow?.id) {
        val id = partyNow?.id ?: return@LaunchedEffect
        if (com.nuvio.tv.thor.theater.TheaterUi.openedFor != id) {
            com.nuvio.tv.thor.theater.TheaterUi.openedFor = id
            CinemaView.openTheater()
        }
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
    var touching by remember { mutableStateOf(false) }
    // Short screens: when even without the hint fewer than two 48 dp rows fit under the big controls, the slim bar
    // takes their place (play/pause and ±10 s stay in it). Worked out once per screen size, text size and tab.
    val screenKey = listOf(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp, DualScreenSettings.uiScale.collectAsState().value, state.skipLabel != null || state.nextEpisodeLabel != null, pad.tab)
    var forceCompact by remember(screenKey) { mutableStateOf(false) }
    var wantBig by remember(screenKey) { mutableStateOf(false) }
    var panelPx by remember { mutableStateOf(0) }
    var hintPx by remember { mutableStateOf(0) }
    val expanded = touchExpanded || pad.menuOpen || forceCompact
    val expandedState = androidx.compose.runtime.rememberUpdatedState(expanded)
    LaunchedEffect(touchExpanded, lastPanelTouch, touching) {
        // A finger on the panel (and the fling after it) holds it open; the wait starts when it lifts.
        if (touchExpanded && !touching) {
            delay(PANEL_IDLE_COLLAPSE_MS)
            touchExpanded = false
        }
    }
    val collapse = {
        touchExpanded = false
        if (forceCompact) { forceCompact = false; wantBig = true }
        DualScreenGamepad.closeMenu()
    }

    // The controls hint: shown for 3 s after the last controller press (and on opening), always in controller menus;
    // touch hides it. Changes wait for a finger, and the fling after it, to settle.
    val lastPress by DualScreenGamepad.lastButtonPress.collectAsState()
    var hintUntil by remember { mutableStateOf(SystemClock.uptimeMillis() + HINT_MS) }
    var hintOn by remember { mutableStateOf(true) }
    LaunchedEffect(lastPress) { if (lastPress > 0L) hintUntil = maxOf(hintUntil, lastPress + HINT_MS) }
    LaunchedEffect(hintUntil, lastPanelTouch) {
        val now = SystemClock.uptimeMillis()
        if (now < hintUntil) {
            while (touching || (lastPanelTouch > 0L && SystemClock.uptimeMillis() - lastPanelTouch < SETTLE_MS)) delay(100)
            hintOn = true
            delay((hintUntil - SystemClock.uptimeMillis()).coerceAtLeast(0L))
        }
        while (touching || (lastPanelTouch > 0L && SystemClock.uptimeMillis() - lastPanelTouch < SETTLE_MS)) delay(100)
        hintOn = false
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val twoRows = with(density) { (2 * 48 + 8).dp.roundToPx() }
    // Fewer than two rows fit with the hint showing: the hint goes first.
    var hintShown by remember { mutableStateOf(false) }
    val tight = panelPx > 0 && (if (hintShown) panelPx else panelPx - hintPx) < twoRows
    val pads = remember { Gamepads.present() }
    val showHint = pad.menuOpen || (pads && hintOn && !touchExpanded && !tight)
    androidx.compose.runtime.SideEffect { hintShown = showHint }
    LaunchedEffect(panelPx, showHint, expanded) {
        if (!expanded && !showHint && !wantBig && panelPx in 1 until twoRows) forceCompact = true
    }

    DimmableScreen(
        host = host,
        dimAfterMs = when {
            // The theater stays lit: it's the show.
            pad.tab == RemoteTab.Theater && partyNow != null -> null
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
                .padding(horizontal = px(36f), vertical = px(28f)),
        ) {
            if (expanded) {
                CompactBar(
                    state = state,
                    accent = accent,
                    onPlayPause = { tap { actions?.togglePlayback() } },
                    onSeek = { by -> tap { actions?.seekBy(by) } },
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
            }

            if ((!expanded || (forceCompact && !touchExpanded && !pad.menuOpen)) && (state.skipLabel != null || state.nextEpisodeLabel != null)) {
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
                            short = "Next episode",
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

            Spacer(Modifier.height(px(20f)))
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
            Spacer(Modifier.height(px(21f)))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { if (!touching) panelPx = it.height }
                    .pointerInput(Unit) {
                        // Any touch or scroll in the panel keeps it open. A tap doesn't open it (that moved the rows
                        // under the finger mid-tap); scrolling does, so a short panel opens up to what you're after.
                        awaitPointerEventScope {
                            var downY = Float.NaN
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                lastPanelTouch = SystemClock.uptimeMillis()
                                touching = event.changes.any { it.pressed }
                                val change = event.changes.firstOrNull() ?: continue
                                if (change.pressed && !change.previousPressed) downY = change.position.y
                                if (!change.pressed) downY = Float.NaN
                                if (!downY.isNaN() && kotlin.math.abs(change.position.y - downY) > viewConfiguration.touchSlop && !expandedState.value) {
                                    touchExpanded = true
                                    downY = Float.NaN
                                }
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
                    RemoteTab.Episodes -> EpisodesPanel(
                        state = state,
                        focusedIndex = focusedIndex,
                        accent = accent,
                        onOpenAll = { tap { actions?.openEpisodes() } },
                        onPick = { index, episode ->
                            tap {
                                DualScreenGamepad.touched(RemoteTab.Episodes, index)
                                actions?.playEpisode(episode.videoId)
                            }
                        },
                    )
                    RemoteTab.Game -> Unit
                    RemoteTab.Theater -> LaunchedEffect(Unit) { CinemaView.openTheater() }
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
            // Touching the open panel: its rows get the hint line's room.
            if (showHint) Box(Modifier.onSizeChanged { hintPx = it.height }) { ControlsHint(menuOpen = pad.menuOpen, live = isLive) }
        }

    }
    }
}

@Composable
private fun HeaderRow(
    state: DualScreenPlayerState,
    onBlank: () -> Unit,
    onHide: () -> Unit,
) {
    // The title gets the room; Cinema view sits beside it, the rest behind ⋮ (lock, screen off, hide, size).
    var tools by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    if (tools) {
        val scale by DualScreenSettings.uiScale.collectAsState()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            ToolChip(Icons.Rounded.Lock, "Lock touch") { tools = false; DualScreenSettings.setTouchLocked(true) }
            ToolChip(Icons.Default.Power, "Screen off") { tools = false; onBlank() }
            ToolChip(Icons.Rounded.VisibilityOff, "Hide") { tools = false; onHide() }
            ToolChip(Icons.Rounded.Fullscreen, "Size: " + listOf("Normal", "Large", "Extra large")[scale]) { DualScreenSettings.cycleUiScale() }
            SmallIconButton(icon = Icons.Rounded.Close, description = "Close", onClick = { tools = false })
        }
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.title,
                color = V2.PAPER,
                fontWeight = FontWeight.Bold,
                fontSize = pxSp(52f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            state.episodeLabel?.let {
                Text(
                    text = it.replace(" · ", " / "),
                    color = V2.MUTED,
                    fontSize = pxSp(34f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(px(18f)))
        V2Button("Cinema view", Modifier.width(px(320f))) { CinemaView.open() }
        Spacer(Modifier.width(px(18f)))
        Box(
            Modifier.width(px(136f)).height(px(132f)).clip(RoundedCornerShape(px(42f))).background(V2.SURFACE).clickable { tools = true },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.MoreHoriz, contentDescription = "More", tint = V2.PAPER, modifier = Modifier.size(px(64f))) }
    }
}

@Composable
private fun ToolChip(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(RemoteSurfaceRaised)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
private fun Timeline(
    state: DualScreenPlayerState,
    accent: Color,
    onSeekTo: (Long) -> Unit,
) {
    // The design's bar: 16 px, gold up to a white knob, white ticks at the chapters; a 130 px band to grab it by.
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(0L)
    val liveFraction = if (duration > 0L) (state.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val shownFraction = scrubFraction ?: liveFraction
    val shownPositionMs = if (duration > 0L) (shownFraction * duration).toLong() else state.positionMs
    val remainingMs = (duration - shownPositionMs).coerceAtLeast(0L)
    val seek by androidx.compose.runtime.rememberUpdatedState(onSeekTo)
    // The bar's touch band is 130 px (48 dp), the times tucked under its lower edge.
    Box(modifier = Modifier.fillMaxWidth().height(px(166f))) {
        androidx.compose.foundation.Canvas(
            Modifier.fillMaxWidth().height(px(130f)).padding(horizontal = px(4f))
                .pointerInput(duration) {
                    if (duration <= 0L) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { o -> scrubFraction = (o.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { scrubFraction?.let { seek((it * duration).toLong()) }; scrubFraction = null },
                        onDragCancel = { scrubFraction = null },
                    ) { change, _ -> scrubFraction = (change.position.x / size.width).coerceIn(0f, 1f) }
                }
                .pointerInput(duration) {
                    if (duration <= 0L) return@pointerInput
                    detectTapGestures { o -> seek(((o.x / size.width).coerceIn(0f, 1f) * duration).toLong()) }
                },
        ) {
            val u = size.width / 1000f
            val y = size.height / 2f
            val h = 16f * u
            val r = androidx.compose.ui.geometry.CornerRadius(8f * u)
            drawRoundRect(V2.RAISED, androidx.compose.ui.geometry.Offset(0f, y - h / 2), androidx.compose.ui.geometry.Size(size.width, h), r)
            drawRoundRect(V2.GOLD, androidx.compose.ui.geometry.Offset(0f, y - h / 2), androidx.compose.ui.geometry.Size(size.width * shownFraction, h), r)
            if (duration > 0L) state.markers.forEach { m ->
                val x = size.width * (m.startMs.toFloat() / duration).coerceIn(0f, 1f)
                drawRect(V2.PAPER, androidx.compose.ui.geometry.Offset(x - 2f * u, y - 12f * u), androidx.compose.ui.geometry.Size(4f * u, 24f * u))
            }
            drawCircle(V2.PAPER, 20f * u, androidx.compose.ui.geometry.Offset(size.width * shownFraction, y))
        }
        Row(modifier = Modifier.fillMaxWidth().align(Alignment.BottomStart), verticalAlignment = Alignment.CenterVertically) {
            Text(formatTime(shownPositionMs), color = V2.PAPER, fontSize = pxSp(35f), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                text = if (duration > 0L) "-" + formatTime(remainingMs) else "--:--",
                color = V2.MUTED,
                fontSize = pxSp(35f),
                fontWeight = FontWeight.Bold,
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
    // Five across (v2 page 12): previous (L2), back 10 (L1), play (A), forward 10 (R1), next (R2). A film has no episodes:
    // L2 and R2 go 30 seconds; live TV: L1 and R1 change channel.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().height(px(212f)),
    ) {
        val liveKey = state.liveChannelKey
        if (liveKey == null && state.hasEpisodes) {
            TransportButton(Icons.Rounded.SkipPrevious, "Previous episode", "L2") { tap { actions?.let { episodeStep(-1, state, it) } } }
        } else {
            TransportButton(Icons.Rounded.FastRewind, "Back 30 seconds", "L2") { tap { actions?.seekBy(-30_000L) } }
        }
        if (liveKey != null) {
            TransportButton(Icons.Rounded.KeyboardArrowDown, "Channel down", "L1") {
                tap { DualScreenLiveTv.neighbor(liveKey, -1)?.let { actions?.switchLiveChannel(it.key) } }
            }
        } else {
            TransportButton(Icons.Rounded.Replay10, "Back 10 seconds", "L1") { tap { actions?.seekBy(-10_000L) } }
        }
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(px(204f))) {
            if (state.isLoading && !state.isEnded) {
                CircularProgressIndicator(color = V2.PAPER.copy(alpha = 0.6f), strokeWidth = px(8f), modifier = Modifier.size(px(204f)))
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(px(204f))
                    .clip(CircleShape)
                    .background(V2.GOLD)
                    .clickable { tap { actions?.togglePlayback() } },
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                    tint = V2.INK,
                    modifier = Modifier.size(px(108f)),
                )
            }
            ButtonBadge("A", Modifier.align(Alignment.BottomEnd).padding(end = px(32f), bottom = px(30f)))
        }
        if (liveKey != null) {
            TransportButton(Icons.Rounded.KeyboardArrowUp, "Channel up", "R1") {
                tap { DualScreenLiveTv.neighbor(liveKey, 1)?.let { actions?.switchLiveChannel(it.key) } }
            }
        } else {
            TransportButton(Icons.Rounded.Forward10, "Forward 10 seconds", "R1") { tap { actions?.seekBy(10_000L) } }
        }
        if (liveKey == null && state.hasEpisodes) {
            TransportButton(Icons.Rounded.SkipNext, "Next episode", "R2") { tap { actions?.let { episodeStep(1, state, it) } } }
        } else {
            TransportButton(Icons.Rounded.FastForward, "Forward 30 seconds", "R2") { tap { actions?.seekBy(30_000L) } }
        }
    }
}

@Composable
private fun TransportButton(
    icon: ImageVector,
    description: String,
    badge: String,
    onClick: () -> Unit,
) {
    // 164 across, the Thor button that does the same on its corner.
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(px(176f))) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(px(164f))
                .clip(CircleShape)
                .background(V2.SURFACE)
                .clickable(onClick = onClick),
        ) {
            Icon(icon, contentDescription = description, tint = V2.PAPER, modifier = Modifier.size(px(84f)))
        }
        ButtonBadge(badge, Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun ButtonBadge(text: String, modifier: Modifier = Modifier) {
    if (!remember { Gamepads.present() }) return // a phone or Fold without a controller: no button names
    Text(
        text = text,
        color = V2.PAPER,
        fontSize = pxSp(30f),
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(RoundedCornerShape(px(16f)))
            .background(V2.RAISED)
            .padding(horizontal = px(16f), vertical = px(4f)),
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
    // Pills as wide as their names, 132 high; the chosen one gold.
    Row(
        horizontalArrangement = Arrangement.spacedBy(px(13f)),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    ) {
        tabs.forEach { tab ->
            val isSelected = tab == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(px(132f))
                    .clip(RoundedCornerShape(px(36f)))
                    .background(if (isSelected) V2.GOLD else V2.SURFACE)
                    .border(if (menuOpen && isSelected) px(5f) else 0.dp, if (menuOpen && isSelected) V2.PAPER.copy(alpha = 0.7f) else Color.Transparent, RoundedCornerShape(px(36f)))
                    .clickable { onSelect(tab) }
                    .padding(horizontal = px(30f)),
            ) {
                Text(
                    text = tab.label,
                    color = if (isSelected) V2.INK else V2.PAPER,
                    fontWeight = FontWeight.Bold,
                    fontSize = pxSp(35f),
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
        verticalArrangement = Arrangement.spacedBy(px(6f)),
        contentPadding = PaddingValues(bottom = px(8f)),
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
    // 130 high, 32 round; the one in use a step lighter, gold, with a check.
    val shape = RoundedCornerShape(px(32f))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(px(130f))
            .clip(shape)
            .background(if (selected) V2.RAISED else V2.SURFACE)
            .focusRing(focused, V2.GOLD, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = px(42f)),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = if (selected) V2.GOLD else V2.PAPER,
                fontSize = pxSp(37f),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!detail.isNullOrBlank()) {
                Text(text = detail, color = V2.MUTED, fontSize = pxSp(30f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        androidx.compose.animation.AnimatedVisibility(selected, enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(120)), exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120))) {
            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = V2.GOLD, modifier = Modifier.size(px(64f)))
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

private const val HINT_MS = 3_000L
private const val SETTLE_MS = 600L

@Composable
private fun ControlsHint(menuOpen: Boolean, live: Boolean) {
    val text = when {
        menuOpen -> "▲▼ Move / ◀▶ Tab / A Choose / B Close"
        live -> "L1 R1 Channel / X Last channel / Select Screen off"
        else -> "X Skip / Y Subtitles / Select Screen off"
    }
    Text(
        text = text,
        color = V2.MUTED,
        fontSize = pxSp(31f),
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = px(14f)),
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
    /** Shown instead when [label] would be cut off (the full label stays for accessibility). */
    short: String? = null,
    onClick: () -> Unit,
) {
    var useShort by remember(label) { mutableStateOf(false) }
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
            .semantics(mergeDescendants = true) { contentDescription = label }
            .padding(horizontal = 12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (useShort && short != null) short else label,
            color = content,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (short != null && !useShort && it.hasVisualOverflow) useShort = true },
            modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics { },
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
            .size(48.dp)
            .clip(CircleShape)
            .background(RemoteSurface.copy(alpha = 0.85f))
            .clickable(onClick = onClick),
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(24.dp))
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
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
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


/** The playback controls folded down while a tab is open: tap to bring them back. */
@Composable
private fun CompactBar(
    state: DualScreenPlayerState,
    accent: Color,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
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
        // Back and forward 10 s stay at hand with the panel open.
        if (state.liveChannelKey == null) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).clickable { onSeek(-10_000L) }) {
                Icon(Icons.Rounded.Replay10, contentDescription = "Back 10 seconds", tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).clickable { onSeek(10_000L) }) {
                Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = formatTime(state.positionMs),
            color = RemoteMuted,
            fontSize = 12.sp,
        )
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Show controls", tint = RemoteMuted, modifier = Modifier.size(22.dp))
    }
}


/** The "Up next" tab: skip, Up Next, and what's coming on the channel. */
@Composable
private fun LineupPanel(
    focusedIndex: Int,
    accent: Color,
    onSelect: (Int, LineupRow) -> Unit,
) {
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


