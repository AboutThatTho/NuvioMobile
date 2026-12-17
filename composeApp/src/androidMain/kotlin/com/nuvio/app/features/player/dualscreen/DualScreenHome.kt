package com.nuvio.app.features.player.dualscreen

import androidx.compose.ui.draw.blur

import androidx.compose.ui.graphics.asImageBitmap

import androidx.compose.material.icons.rounded.Lock

import androidx.compose.foundation.gestures.detectTapGestures

import androidx.compose.ui.graphics.BlendMode

import androidx.compose.ui.draw.drawWithContent

import androidx.compose.ui.graphics.CompositingStrategy

import androidx.compose.ui.graphics.graphicsLayer

import android.content.Context
import android.os.BatteryManager
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import com.nuvio.app.features.watchprogress.toContinueWatchingItem
import kotlinx.coroutines.delay
import java.util.Date

internal val DualBackground = Color(0xFF050607)
internal val DualSurface = Color(0xFF15181B)
internal val DualSurfaceRaised = Color(0xFF22272C)
internal val DualMuted = Color(0xFF9AA1A8)
internal val DualFaint = Color(0xFF5E666E)

private const val IDLE_DIM_MS = 30_000L
private const val TOUCHPAD_SPEED = 1.8f

/**
 * Wraps a second-screen page with auto-dim: after [dimAfterMs] without a touch or a controller
 * button, [ambient] replaces the page on a dark screen; the next touch only wakes it.
 */
@Composable
internal fun DimmableScreen(
    host: DualScreenHost,
    dimAfterMs: Long?,
    ambient: @Composable BoxScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    var lastTouch by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    var dimmed by remember { mutableStateOf(false) }
    val lastButton by DualScreenGamepad.lastButtonPress.collectAsState()
    val padUi by DualScreenGamepad.ui.collectAsState()
    val ambiColors by Ambilight.colors.collectAsState()
    val nightLook by DualScreenSettings.nightLook.collectAsState()
    val touchLocked by DualScreenSettings.touchLocked.collectAsState()
    val ringSetup by RingSetup.step.collectAsState()
    val whiteBalance by WhiteBalance.calibratingFlow.collectAsState()
    val ambientStrip by Ambilight.ambientStrip.collectAsState()
    val ambientMode by DualScreenSettings.feature(DualScreenSettings.Feature.AmbientMode).collectAsState()
    val playing by DualScreenBridge.state.collectAsState()

    LaunchedEffect(lastButton) {
        if (lastButton > 0L) {
            dimmed = false
            lastTouch = SystemClock.uptimeMillis()
        }
    }
    LaunchedEffect(lastTouch, dimAfterMs, dimmed, padUi.menuOpen, padUi.blanked) {
        if (!dimmed && dimAfterMs != null && dimAfterMs > 0L && !padUi.menuOpen) {
            delay(dimAfterMs)
            dimmed = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DualBackground)
            .ambilightGlow(ambiColors)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        lastTouch = SystemClock.uptimeMillis()
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (nightLook) {
                        // Night preset: warm and dim, easy on the eyes in the dark.
                        Modifier
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawRect(Color(0xFFFFA25C), blendMode = BlendMode.Multiply)
                                drawRect(Color.Black.copy(alpha = 0.35f))
                            }
                    } else {
                        Modifier
                    },
                ),
        ) {
            content()
        }
        if (touchLocked) TouchLockOverlay()
        ringSetup?.let { RingSetupOverlay(it) }
        if (whiteBalance) WhiteBalanceOverlay()
        ThorDiagnosticsOverlay()
        AiUpscaleNotice(accent = MaterialTheme.colorScheme.primary)
        AiDubIntro(accent = MaterialTheme.colorScheme.primary)
        if (dimmed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .wakeOnTouch {
                        dimmed = false
                        lastTouch = SystemClock.uptimeMillis()
                    },
            ) {
                // Ambient mode: the picture carries on, blurred, below the top screen.
                val strip = ambientStrip
                if (ambientMode && strip != null && playing != null) AmbientPicture(strip)
                ambient()
            }
        }
        if (padUi.blanked) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .wakeOnTouch {
                        DualScreenGamepad.setBlanked(false)
                        lastTouch = SystemClock.uptimeMillis()
                    },
            ) {
                Text(
                    text = "Tap or press Select to wake",
                    color = Color.White.copy(alpha = 0.14f),
                    fontSize = 12.sp,
                )
            }
        }
    }
}

/** The bottom screen when nothing is playing: StandBy-style glance, shortcuts and a touchpad. */
@Composable
internal fun DualScreenHome(
    host: DualScreenHost,
    onHide: () -> Unit,
    onBrowse: (() -> Unit)? = null,
) {
    var touchpad by remember { mutableStateOf(false) }
    // My Channels page: "" is the list, otherwise a channel's id.
    var channelsPage by remember { mutableStateOf<String?>(null) }
    val accent = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val tap: (() -> Unit) -> Unit = { action ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        action()
    }
    val now by rememberClock()
    val battery by rememberBattery()

    DimmableScreen(
        host = host,
        dimAfterMs = if (touchpad) null else IDLE_DIM_MS,
        ambient = { StandByClock(now = now, battery = battery) },
    ) {
        val page = channelsPage
        if (touchpad) {
            TouchpadPage(host = host, accent = accent, onClose = { tap { touchpad = false } })
        } else if (page != null) {
            MyChannelsPage(
                channelId = page.ifEmpty { null },
                accent = accent,
                tap = tap,
                onOpenChannel = { channelsPage = it ?: "" },
                onBack = { channelsPage = null },
            )
        } else {
            HomePage(
                onMyChannels = { channelsPage = "" },
                onOpenChannel = { channelsPage = it },
                now = now,
                battery = battery,
                accent = accent,
                tap = tap,
                host = host,
                onTouchpad = { tap { touchpad = true; host.cursor.wake() } },
                onHide = { tap(onHide) },
                onBrowse = onBrowse?.let { browse -> { tap(browse) } },
            )
        }
        com.nuvio.app.features.player.dualscreen.avatar.NuvitarStudioHost()
    }
}

@Composable
private fun HomePage(
    now: Long,
    battery: BatteryInfo,
    accent: Color,
    tap: (() -> Unit) -> Unit,
    host: DualScreenHost,
    onTouchpad: () -> Unit,
    onHide: () -> Unit,
    onBrowse: (() -> Unit)?,
    onMyChannels: () -> Unit,
    onOpenChannel: (String) -> Unit,
) {
    val context = LocalContext.current
    val progress by WatchProgressRepository.uiState.collectAsState()
    val continueItems = remember(progress) {
        runCatching {
            WatchProgressRepository.continueWatching()
                .filter { !it.isCompleted }
                .take(10)
                .map { it.toContinueWatchingItem() }
        }.getOrDefault(emptyList())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formatClock(context, now),
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Light,
                )
                Text(
                    text = formatDate(context, now) + "  ·  " + battery.label(),
                    color = DualMuted,
                    fontSize = 13.sp,
                )
            }
            RoundButton(Icons.Default.Power, "Turn this screen dark") { tap { DualScreenGamepad.setBlanked(true) } }
            Spacer(Modifier.width(6.dp))
            RoundButton(Icons.Rounded.VisibilityOff, "Hide this screen", onHide)
        }

        Spacer(Modifier.height(12.dp))
        RadioReturnStrip(accent = accent)
        val openTitle by DualScreenAppBridge.openTitle.collectAsState()
        if (openTitle != null) {
            Spacer(Modifier.height(12.dp))
            OpenTitleActions(accent = accent, tap = tap)
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            SectionButton("Back", Icons.AutoMirrored.Rounded.ArrowBack, Modifier.weight(1f)) { tap(host::goBack) }
            SectionButton("Home", Icons.Rounded.Home, Modifier.weight(1f)) {
                tap { DualScreenAppBridge.navigator?.openSection(DualScreenSection.Home) }
            }
            SectionButton("Search", Icons.Rounded.Search, Modifier.weight(1f)) {
                tap { DualScreenAppBridge.navigator?.openSection(DualScreenSection.Search) }
            }
            SectionButton("Library", Icons.Rounded.GridView, Modifier.weight(1f)) {
                tap { DualScreenAppBridge.navigator?.openSection(DualScreenSection.Library) }
            }
            SectionButton("Settings", Icons.Rounded.Settings, Modifier.weight(1f)) {
                tap { DualScreenAppBridge.navigator?.openSection(DualScreenSection.Settings) }
            }
        }
        Spacer(Modifier.height(6.dp))
        // The sections shared with Nuvio TV Thor.
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            SectionButton("Live TV", Icons.Rounded.LiveTv, Modifier.weight(1f)) {
                tap { DualScreenAppBridge.navigator?.openSection(DualScreenSection.LiveTv) }
            }
            SectionButton("Radio", Icons.Rounded.Radio, Modifier.weight(1f)) {
                tap { DualScreenAppBridge.navigator?.openSection(DualScreenSection.Radio) }
            }
            SectionButton("Daily Dose", Icons.Rounded.AutoAwesome, Modifier.weight(1f)) {
                tap { DualScreenAppBridge.navigator?.openSection(DualScreenSection.Dose) }
            }
            SectionButton("Anime", Icons.Rounded.Animation, Modifier.weight(1f)) {
                tap { DualScreenAppBridge.navigator?.openSection(DualScreenSection.Anime) }
            }
        }

        Spacer(Modifier.height(16.dp))
        FavoriteChannelsRow(accent = accent) { channel ->
            tap { DualScreenAppBridge.navigator?.playLiveChannel(channel.key) }
        }
        Spacer(Modifier.height(16.dp))
        MyChannelsRow(accent = accent, tap = tap, onManage = onMyChannels, onOpenChannel = onOpenChannel)
        Spacer(Modifier.height(16.dp))
        Text("Continue watching", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        if (continueItems.isEmpty()) {
            Text(
                text = "Things you start watching show up here.",
                color = DualMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 18.dp),
            )
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 8.dp),
                modifier = Modifier.fillMaxWidth().height(132.dp),
            ) {
                items(continueItems) { item ->
                    ContinueCard(item = item, accent = accent) {
                        tap { DualScreenAppBridge.navigator?.resume(item) }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        val autoTrailers by DualScreenAppBridge.autoTrailers.collectAsState()
        val ambilightOn by Ambilight.enabled.collectAsState()
        val features by DualScreenSettings.features.collectAsState()
        val activePreset by DualScreenSettings.preset.collectAsState()
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Presets", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { tap { DualScreenSettings.setTouchLocked(true) } }
                    .padding(6.dp),
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Lock touch", color = accent, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DualScreenSettings.Preset.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { preset ->
                        val selected = preset == activePreset
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) accent.copy(alpha = 0.22f) else DualSurface)
                                .border(1.dp, if (selected) accent else Color.Transparent, RoundedCornerShape(14.dp))
                                .clickable { tap { DualScreenSettings.applyPreset(preset) } }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(preset.label, color = if (selected) accent else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(preset.blurb, color = DualMuted, fontSize = 11.sp, maxLines = 2)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Thor features", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (onBrowse != null) {
                Text(
                    text = "Back to Browse",
                    color = accent,
                    fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onBrowse).padding(6.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        val toggles: List<Triple<String, Boolean, () -> Unit>> = listOf(
            Triple("Auto trailers", autoTrailers) { DualScreenSettings.setAutoTrailers(!autoTrailers) },
            Triple("Ambilight", ambilightOn) { Ambilight.toggle() },
        ) + listOf(
            DualScreenSettings.Feature.GlowEverywhere,
            DualScreenSettings.Feature.AmbientMode,
            DualScreenSettings.Feature.FourDLighting,
            DualScreenSettings.Feature.RingEffects,
            DualScreenSettings.Feature.Thunder,
            DualScreenSettings.Feature.BrowseMode,
        ).map { feature ->
            Triple(feature.label, feature in features) { DualScreenFeatures.toggle(feature) }
        } + listOf(
            run {
                val dub = com.nuvio.app.features.dub.DubEngine.enabled.collectAsState().value
                Triple("AI English dub", dub) { com.nuvio.app.features.dub.DubEngine.toggle() }
            },
            run {
                val pia = com.nuvio.app.core.vpn.PiaVpn.ui.collectAsState().value
                Triple(if (pia.active) "VPN · PIA on" else "VPN · PIA", pia.active) { com.nuvio.app.core.vpn.PiaVpn.openScreen() }
            },
            run {
                val upscale = com.nuvio.app.features.player.AiUpscale.mode.collectAsState().value
                Triple(
                    if (upscale == com.nuvio.app.features.player.AiUpscale.Mode.Off) "AI Upscale" else "AI Upscale · ${upscale.label}",
                    upscale != com.nuvio.app.features.player.AiUpscale.Mode.Off,
                ) { com.nuvio.app.features.player.AiUpscale.cycleMode() }
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Text(
                text = if (RingSetup.isSetUp()) "Ring halves set up · redo" else "Set up ring halves",
                color = accent,
                fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { tap { RingSetup.start() } }.padding(vertical = 6.dp),
            )
            Text(
                text = if (WhiteBalance.isSet()) "Ring white balance · redo" else "Match ring white",
                color = accent,
                fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { tap { WhiteBalance.start() } }.padding(vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            toggles.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { (label, on, action) ->
                        TogglePill(
                            label = label,
                            on = on,
                            accent = accent,
                            modifier = Modifier.weight(1f),
                        ) { tap(action) }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        TogglePill(
            label = "Room lights",
            on = com.nuvio.app.core.lights.SmartLights.state.collectAsState().value.live,
            accent = accent,
            modifier = Modifier.fillMaxWidth(),
            showState = false,
        ) { tap { com.nuvio.app.core.lights.SmartLights.openScreen() } }
        Spacer(Modifier.height(8.dp))
        TogglePill(
            label = "Nuvitar",
            on = false,
            accent = accent,
            modifier = Modifier.fillMaxWidth(),
            showState = false,
        ) { tap { com.nuvio.app.features.player.dualscreen.avatar.NuvitarStudio.open.value = true } }
        Spacer(Modifier.height(8.dp))
        TogglePill(
            label = "Diagnostics & account sync",
            on = false,
            accent = accent,
            modifier = Modifier.fillMaxWidth(),
            showState = false,
        ) { tap { ThorDiagnostics.show() } }
        Spacer(Modifier.height(8.dp))
        val updateAvailable by DualScreenAppBridge.updateAvailable.collectAsState()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (updateAvailable) accent else DualSurface)
                .clickable { tap { DualScreenAppBridge.navigator?.checkForUpdates() } },
        ) {
            val content = if (updateAvailable && accent.luminanceFast() > 0.6f) Color.Black else Color.White
            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (updateAvailable) "Update available · tap to install" else "Check for updates",
                color = content,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(DualSurface)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                .clickable(onClick = onTouchpad),
        ) {
            Icon(Icons.Rounded.Menu, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Touchpad", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            Text("control the top screen", color = DualMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ContinueCard(
    item: ContinueWatchingItem,
    accent: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(168.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(12.dp))
            .background(DualSurface)
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(86.dp)) {
            AsyncImage(
                model = item.episodeThumbnail ?: item.background ?: item.imageUrl ?: item.poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.White.copy(alpha = 0.2f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(item.progressFraction.coerceIn(0f, 1f))
                        .background(accent),
                )
            }
        }
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(item.title, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.subtitle, color = DualMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TouchpadPage(
    host: DualScreenHost,
    accent: Color,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Touchpad", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { host.goBack() }
            Spacer(Modifier.width(6.dp))
            RoundButton(Icons.Rounded.Close, "Close touchpad", onClose)
        }
        Spacer(Modifier.height(8.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(DualSurface)
                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                .pointerInput(host) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startTime = SystemClock.uptimeMillis()
                        var travelled = 0f
                        var scrolling = false
                        host.cursor.wake()
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                                var sumX = 0f
                                var sumY = 0f
                                pressed.forEach { change ->
                                    sumX += change.position.x - change.previousPosition.x
                                    sumY += change.position.y - change.previousPosition.y
                                }
                                if (!scrolling) {
                                    scrolling = true
                                    host.cursor.beginScroll()
                                }
                                host.cursor.scrollBy(sumX / pressed.size * TOUCHPAD_SPEED, sumY / pressed.size * TOUCHPAD_SPEED)
                            } else if (pressed.size == 1 && !scrolling) {
                                val change = pressed.first()
                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                travelled += kotlin.math.abs(dx) + kotlin.math.abs(dy)
                                host.cursor.moveBy(dx * TOUCHPAD_SPEED, dy * TOUCHPAD_SPEED)
                            }
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        if (scrolling) {
                            host.cursor.endScroll()
                        } else if (travelled < viewConfiguration.touchSlop && SystemClock.uptimeMillis() - startTime < 350L) {
                            host.cursor.click()
                        }
                        down.consume()
                    }
                },
        ) {
            Text(
                text = "Slide to move · Tap to select · Two fingers to scroll",
                color = DualFaint,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun SectionButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(DualSurface)
            .clickable(onClick = onClick),
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RoundButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(DualSurface)
            .clickable(onClick = onClick),
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

/** Dim StandBy-style clock for the idle screen. */
@Composable
private fun BoxScope.StandByClock(now: Long, battery: BatteryInfo) {
    val context = LocalContext.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.align(Alignment.Center),
    ) {
        Text(
            text = formatClock(context, now),
            color = Color.White.copy(alpha = 0.32f),
            fontSize = 64.sp,
            fontWeight = FontWeight.Light,
        )
        Text(
            text = formatDate(context, now) + "  ·  " + battery.label(),
            color = Color.White.copy(alpha = 0.22f),
            fontSize = 14.sp,
        )
    }
}

internal data class BatteryInfo(val percent: Int, val charging: Boolean) {
    fun label(): String = if (percent < 0) "" else "$percent%" + if (charging) " ⚡" else ""
}

@Composable
internal fun rememberClock() = produceState(initialValue = System.currentTimeMillis()) {
    while (true) {
        value = System.currentTimeMillis()
        delay(1_000L - (value % 1_000L))
    }
}

@Composable
internal fun rememberBattery(): androidx.compose.runtime.State<BatteryInfo> {
    val context = LocalContext.current
    return produceState(initialValue = readBattery(context)) {
        while (true) {
            value = readBattery(context)
            delay(30_000L)
        }
    }
}

private fun readBattery(context: Context): BatteryInfo {
    val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return BatteryInfo(-1, false)
    val percent = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    return BatteryInfo(percent = if (percent in 0..100) percent else -1, charging = manager.isCharging)
}

internal fun formatClock(context: Context, now: Long): String =
    android.text.format.DateFormat.getTimeFormat(context).format(Date(now))

private fun formatDate(context: Context, now: Long): String =
    android.text.format.DateFormat.format("EEE, MMM d", Date(now)).toString()

private fun Color.luminanceFast(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** Wakes on the first finger down anywhere, and keeps that touch from pressing what's underneath. */
private fun Modifier.wakeOnTouch(onWake: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        onWake()
        do {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

@Composable
private fun TogglePill(
    label: String,
    on: Boolean,
    accent: Color,
    modifier: Modifier,
    showState: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(if (on) accent.copy(alpha = 0.22f) else DualSurface)
            .border(1.dp, if (on) accent.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(21.dp))
            .clickable(onClick = onClick),
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        if (showState) {
            Spacer(Modifier.width(6.dp))
            Text(if (on) "On" else "Off", color = if (on) accent else DualMuted, fontSize = 13.sp)
        }
    }
}


/** Touch lock: the bottom screen ignores touches until you hold the pill; the buttons still work. */
@Composable
private fun TouchLockOverlay() {
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            }
            .padding(bottom = 14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black.copy(alpha = 0.75f))
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = { DualScreenSettings.setTouchLocked(false) })
                }
                .padding(horizontal = 16.dp, vertical = 9.dp),
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Touch locked · hold here to unlock", color = Color.White, fontSize = 13.sp)
        }
    }
}


/**
 * Ring light setup: each ring shows red on one half (LED 1) and blue on the other (LED 2); you
 * say where the red is, so Ambilight can light each half with the part of the picture nearest it.
 */
@Composable
private fun RingSetupOverlay(step: RingSetup.Step) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.9f))
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .padding(18.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text("Ring light setup", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Look at the ${if (step.right) "RIGHT" else "LEFT"} stick's light ring. Part of it is red and part is blue. Where is the red?",
                color = DualMuted,
                fontSize = 13.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            // Picked like a compass around the stick.
            Box(modifier = Modifier.size(210.dp)) {
                @Composable
                fun choice(side: RingSide, alignment: Alignment, label: String) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(alignment)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFB71C1C))
                            .clickable { RingSetup.answer(side) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(70.dp)
                        .clip(CircleShape)
                        .border(6.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                )
                choice(RingSide.Top, Alignment.TopCenter, "Top")
                choice(RingSide.Bottom, Alignment.BottomCenter, "Bottom")
                choice(RingSide.Left, Alignment.CenterStart, "Left")
                choice(RingSide.Right, Alignment.CenterEnd, "Right")
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "All red / can't tell",
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(DualSurfaceRaised).clickable { RingSetup.answer(RingSide.Whole) }.padding(horizontal = 12.dp, vertical = 9.dp),
                )
                Text(
                    "Cancel",
                    color = accent,
                    fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { RingSetup.cancel() }.padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }
            Text("Step ${if (step.right) 2 else 1} of 2", color = DualMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
        }
    }
}


/**
 * Ambient mode's picture: the strip along the picture's bottom edge, mirrored so it continues
 * downward, blown up and blurred, fading out toward the bottom of the screen.
 */
@Composable
private fun AmbientPicture(strip: android.graphics.Bitmap) {
    val image = remember(strip) { strip.asImageBitmap() }
    Box(modifier = Modifier.fillMaxSize()) {
        androidx.compose.foundation.Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
            modifier = Modifier
                .fillMaxSize()
                .blur(36.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Rectangle)
                .graphicsLayer { alpha = 0.9f },
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.55f to Color.Black.copy(alpha = 0.35f),
                        1f to Color.Black.copy(alpha = 0.85f),
                    ),
                ),
        )
    }
}

/** Ring white balance: the rings show white next to white on this screen; slide until they match. */
@Composable
private fun WhiteBalanceOverlay() {
    val accent = MaterialTheme.colorScheme.primary
    val warmth by WhiteBalance.warmth.collectAsState()
    val tint by WhiteBalance.tint.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        // The reference white, along the top (closest to the rings' line of sight).
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().weight(1f).background(Color.White),
        ) {
            Text("Make the ring lights match this white", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text("Cooler  ⟷  Warmer", color = Color.White, fontSize = 13.sp)
            androidx.compose.material3.Slider(
                value = warmth,
                onValueChange = { WhiteBalance.set(it, tint) },
                valueRange = -1f..1f,
            )
            Text("Greener  ⟷  Pinker", color = Color.White, fontSize = 13.sp)
            androidx.compose.material3.Slider(
                value = tint,
                onValueChange = { WhiteBalance.set(warmth, it) },
                valueRange = -1f..1f,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Done",
                    color = Color.Black,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(accent).clickable { WhiteBalance.done() }.padding(horizontal = 18.dp, vertical = 9.dp),
                )
                Text(
                    "Reset",
                    color = accent,
                    fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { WhiteBalance.reset() }.padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
    }
}
