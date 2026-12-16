package com.nuvio.app.features.player.dualscreen

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.core.lights.SmartLights
import com.nuvio.app.core.ui.NuvioToastController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

private val StageGold = Color(0xFFFFC83D)
private val StageMuted = Color(0xFFA7B0BC)
private val StageGlass = Color(0x33FFFFFF)

/** Pauses the TV after a while, or at the end of the episode. */
internal object CastSleep {
    enum class Mode(val label: String, val minutes: Int) {
        Off("Off", 0), M15("15 min", 15), M30("30 min", 30), M60("1 hour", 60), EndOfEpisode("End of episode", -1)
    }

    private val mutableMode = MutableStateFlow(Mode.Off)
    val mode: StateFlow<Mode> = mutableMode.asStateFlow()
    private var endsAt = 0L
    private var titleAtStart: String? = null
    private val main = Handler(Looper.getMainLooper())

    fun cycle() {
        val next = Mode.entries[(mutableMode.value.ordinal + 1) % Mode.entries.size]
        mutableMode.value = next
        endsAt = if (next.minutes > 0) SystemClock.elapsedRealtime() + next.minutes * 60_000L else 0L
        titleAtStart = DualScreenBridge.state.value?.let { it.title + "|" + it.episodeLabel }
        main.removeCallbacks(tick)
        if (next != Mode.Off) main.post(tick)
        NuvioToastController.show(if (next == Mode.Off) "Sleep timer off" else "Sleep timer: ${next.label}", 1_800L)
    }

    fun remaining(): String? {
        val mode = mutableMode.value
        return when {
            mode == Mode.Off -> null
            mode == Mode.EndOfEpisode -> "end of episode"
            else -> "${((endsAt - SystemClock.elapsedRealtime()) / 60_000L + 1).coerceAtLeast(1)} min"
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val mode = mutableMode.value
            if (mode == Mode.Off || !ThorCast.casting()) {
                mutableMode.value = Mode.Off
                return
            }
            val ui = ThorCast.ui.value
            val state = DualScreenBridge.state.value
            val episodeOver = mode == Mode.EndOfEpisode && (
                (ui.durationMs > 0 && ui.positionMs >= ui.durationMs - 20_000L) ||
                    (state != null && titleAtStart != null && state.title + "|" + state.episodeLabel != titleAtStart)
                )
            val timeUp = mode.minutes > 0 && SystemClock.elapsedRealtime() >= endsAt
            if (episodeOver || timeUp) {
                if (ThorCast.tvPlaying()) ThorCast.togglePlayback()
                mutableMode.value = Mode.Off
                NuvioToastController.show("Sleep timer paused the TV. Good night.", 4_000L)
                return
            }
            main.postDelayed(this, 1_000L)
        }
    }
}

private fun stageVisible(casting: Boolean, hasPlayer: Boolean, enabled: Boolean) = casting && hasPlayer && enabled

private fun clock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun wallClock(epochMs: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epochMs))

/** The TV's colours (from the Thor's hidden copy of the video), for the glow behind the stage. */
@Composable
private fun liveTint(): Color {
    val colors by Ambilight.colors.collectAsState()
    val raw = colors?.let { c ->
        val list = c.edge + c.left + c.right
        val r = list.sumOf { (it shr 16) and 0xFF } / list.size
        val g = list.sumOf { (it shr 8) and 0xFF } / list.size
        val b = list.sumOf { it and 0xFF } / list.size
        Color(r, g, b)
    } ?: StageGold.copy(alpha = 0.6f)
    val tint by animateColorAsState(raw, animationSpec = tween(600), label = "stageTint")
    return tint
}

// ====================================================================== top screen

/**
 * The top screen while casting: the video plays on the TV, so the Thor shows a stage instead,
 * with what's playing, the TV's own colours glowing behind it, big controls and X-Ray.
 * (A muted copy keeps playing underneath for X-Ray, Ambilight and the room lights.)
 */
/** The stage can be tucked away (to browse the app while the TV plays) and brought back. */
internal object CastStageUi {
    val minimized = MutableStateFlow(false)
}

@Composable
internal fun CastStageHost() {
    val cast by ThorCast.ui.collectAsState()
    val playerState by DualScreenBridge.state.collectAsState()
    val features by DualScreenSettings.features.collectAsState()
    val minimized by CastStageUi.minimized.collectAsState()
    val pictureSync = DualScreenSettings.Feature.CastMirror in features
    // What's on the TV: the Thor's player, or what it last showed if the player was closed.
    val state = playerState ?: ThorCast.nowPlaying()
    val visible = stageVisible(cast.casting, state != null, DualScreenSettings.Feature.CastStage in features)
    var peeking by remember { mutableStateOf(false) }

    // Leaving the player while casting: the TV carries on and the stage tucks away for browsing.
    LaunchedEffect(playerState == null, cast.casting) {
        if (cast.casting) CastStageUi.minimized.value = playerState == null
    }
    LaunchedEffect(cast.casting) { if (!cast.casting) CastStageUi.minimized.value = false }

    // Who's on screen needs the picture, which only Picture Sync's hidden copy provides.
    DisposableEffect(visible && pictureSync && !minimized) {
        val on = visible && pictureSync && !minimized
        if (on) OnScreenCast.setWatching(true)
        onDispose { if (on) OnScreenCast.setWatching(false) }
    }
    // Back on the stage: keep the TV playing and go back to browsing the app.
    androidx.activity.compose.BackHandler(enabled = visible && !minimized) {
        CastStageUi.minimized.value = true
        if (playerState != null) DualScreenBridge.actions?.exitPlayer()
    }

    // Battery saver: after the chosen time without a touch or button, the top screen goes dark.
    val dimSeconds by DualScreenSettings.dimDelaySeconds.collectAsState()
    val lastButton by DualScreenGamepad.lastButtonPress.collectAsState()
    var lastTouch by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    var asleep by remember { mutableStateOf(false) }
    LaunchedEffect(lastButton) { if (lastButton > 0) { asleep = false; lastTouch = SystemClock.uptimeMillis() } }
    LaunchedEffect(lastTouch, dimSeconds, visible, minimized, asleep) {
        if (visible && !minimized && !asleep && dimSeconds > 0) {
            delay(dimSeconds * 1_000L)
            asleep = true
        }
    }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(asleep && visible && !minimized) {
        val dark = asleep && visible && !minimized
        val window = (view.context as? android.app.Activity)?.window
        val before = window?.attributes?.screenBrightness ?: -1f
        if (dark && window != null) {
            window.attributes = window.attributes.apply { screenBrightness = 0.02f }
        }
        onDispose {
            if (dark && window != null) window.attributes = window.attributes.apply { screenBrightness = before }
        }
    }

    if (visible && minimized) {
        state?.let { MiniStage(cast, it) }
        return
    }
    AnimatedVisibility(visible = visible && !peeking, enter = fadeIn(tween(400)), exit = fadeOut(tween(250))) {
        val current = state ?: return@AnimatedVisibility
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        lastTouch = SystemClock.uptimeMillis()
                    }
                }
            },
        ) {
            CastStage(cast, current, pictureSync, onPeek = { peeking = it })
            if (asleep) {
                StageSleep(cast, current, onWake = { asleep = false; lastTouch = SystemClock.uptimeMillis() })
            }
        }
    }
    if (visible && peeking) {
        Box(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp), contentAlignment = Alignment.TopCenter) {
            Text("Showing the Thor's copy · let go to return", color = Color.White, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 6.dp))
        }
    }
}

/** Battery saver on the top screen: black (the OLED uses almost no power), a dim clock and what's on. */
@Composable
private fun StageSleep(cast: CastUi, state: DualScreenPlayerState, onWake: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(15_000L) } }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            // The first touch only wakes the screen.
            .pointerInput(Unit) { detectTapGestures(onPress = { onWake() }) }
            .pointerInput(Unit) { detectDragGestures { change, _ -> change.consume(); onWake() } },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(wallClock(now), color = Color.White.copy(alpha = 0.32f), fontSize = 64.sp, fontWeight = FontWeight.Light)
            Text(
                listOfNotNull(state.title, state.episodeLabel).joinToString(" · ") + if (!cast.playing) " · paused" else "",
                color = Color.White.copy(alpha = 0.22f),
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val fraction = if (cast.durationMs > 0) (cast.positionMs.toFloat() / cast.durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
            Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(Color.White.copy(alpha = 0.18f)))
        }
    }
}

/** The stage tucked away while browsing: what's on the TV, play / pause, and back to the remote. */
@Composable
private fun MiniStage(cast: CastUi, state: DualScreenPlayerState) {
    Box(Modifier.fillMaxSize().systemBarsPadding().padding(14.dp), contentAlignment = Alignment.BottomEnd) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xF0101318))
                .border(1.dp, StageGold.copy(alpha = 0.7f), RoundedCornerShape(50))
                .clickable { CastStageUi.minimized.value = false }
                .padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        ) {
            AsyncImage(
                model = state.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(36.dp).clip(CircleShape).background(StageGlass),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.width(180.dp)) {
                Text(if (cast.reconnecting) "Reconnecting…" else "On ${cast.deviceName ?: "TV"}", color = StageGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(state.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                if (cast.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = "Play or pause",
                tint = Color.Black,
                modifier = Modifier.size(36.dp).clip(CircleShape).background(StageGold).clickable { ThorCast.togglePlayback() }.padding(6.dp),
            )
        }
    }
}

@Composable
private fun CastStage(cast: CastUi, state: DualScreenPlayerState, pictureSync: Boolean, onPeek: (Boolean) -> Unit) {
    val actions = ThorCast.actionsFor(DualScreenBridge.actions)
    val tint = liveTint()
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(0.55f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "pulseValue")
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1_000L) } }
    val haptic = LocalHapticFeedback.current
    val tap: (() -> Unit) -> Unit = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); it() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF07080B))
            // Swallow touches so nothing underneath reacts.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        AsyncImage(
            model = state.artworkUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.42f }.blur(36.dp),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(listOf(tint.copy(alpha = 0.55f * pulse), Color.Transparent), center = Offset(1400f, 900f), radius = 1400f),
            ),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.85f)))))

        Column(modifier = Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 28.dp, vertical = 18.dp)) {
            // Top bar: where it's playing, the time, when it ends.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(StageGlass).padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Icon(Icons.Rounded.Cast, contentDescription = null, tint = tint.brighten(), modifier = Modifier.size(18.dp).graphicsLayer { alpha = pulse })
                    Spacer(Modifier.width(8.dp))
                    Text(
                        (if (cast.reconnecting) "Reconnecting to ${cast.deviceName ?: "TV"}… (it keeps playing)" else "Playing on ${cast.deviceName ?: "TV"}") + when {
                            cast.reconnecting -> ""
                            cast.buffering -> " · buffering"
                            !cast.playing -> " · paused"
                            else -> ""
                        },
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.weight(1f))
                CastSleep.remaining()?.let {
                    Text("Sleep · $it", color = StageMuted, fontSize = 13.sp)
                    Spacer(Modifier.width(16.dp))
                }
                val remaining = ((cast.durationMs - cast.positionMs) / cast.rate.coerceAtLeast(0.25f)).toLong()
                if (cast.durationMs > 0) {
                    Text("Ends ${wallClock(now + remaining)}", color = StageMuted, fontSize = 14.sp)
                    Spacer(Modifier.width(16.dp))
                }
                Text(wallClock(now), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(16.dp))
                // Hold to see the Thor's copy of the picture (only with Picture Sync, which plays one).
                if (pictureSync) Icon(
                    Icons.Rounded.Visibility,
                    contentDescription = "Hold to peek",
                    tint = StageMuted,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(StageGlass)
                        .pointerInput(Unit) {
                            detectTapGestures(onPress = {
                                onPeek(true)
                                tryAwaitRelease()
                                onPeek(false)
                            })
                        }
                        .padding(8.dp),
                )
            }

            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                // What's playing.
                Column(modifier = Modifier.weight(0.56f).fillMaxHeight()) {
                    Text("NOW PLAYING ON TV", color = tint.brighten(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(state.title, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black, lineHeight = 38.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    state.episodeLabel?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (state.facts.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(state.facts.take(4).joinToString("  ·  "), color = StageMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    state.overview?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.skipLabel?.let { label ->
                            StageChip(label, Icons.Rounded.SkipNext, tint, filled = true) { tap { actions?.skip() } }
                        }
                        state.nextEpisodeLabel?.let { label ->
                            StageChip("Next: $label", Icons.Rounded.SkipNext, tint) { tap { actions?.playNextEpisode() } }
                        }
                    }
                }
                Spacer(Modifier.width(24.dp))
                // X-Ray.
                XRayPanel(state, tint, pictureSync, Modifier.weight(0.44f).fillMaxHeight())
            }

            Spacer(Modifier.height(14.dp))
            Scrubber(cast, tint, onSeek = { ms -> tap { ThorCast.seekTo(ms) } })
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                StageRound(Icons.Rounded.Replay10, 56.dp) { tap { ThorCast.seekBy(-10_000L) } }
                Spacer(Modifier.width(22.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(tint.brighten(), tint.brighten().copy(alpha = 0.75f))))
                        .clickable { tap { ThorCast.togglePlayback() } },
                ) {
                    Icon(if (cast.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play or pause", tint = Color.Black, modifier = Modifier.size(42.dp))
                }
                Spacer(Modifier.width(22.dp))
                StageRound(Icons.Rounded.Forward30, 56.dp) { tap { ThorCast.seekBy(30_000L) } }
                if (state.nextEpisodeLabel != null) {
                    Spacer(Modifier.width(22.dp))
                    StageRound(Icons.Rounded.SkipNext, 56.dp) { tap { actions?.playNextEpisode() } }
                }
                Spacer(Modifier.width(36.dp))
                StageRound(if (cast.muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, 44.dp) { tap { ThorCast.toggleMute() } }
                if (cast.volume >= 0f) {
                    Spacer(Modifier.width(8.dp))
                    Text("${(cast.volume * 100).roundToInt()}%", color = StageMuted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun Color.brighten(): Color {
    val max = maxOf(red, green, blue).coerceAtLeast(0.01f)
    val lift = (0.85f / max).coerceAtMost(3f)
    return Color((red * lift).coerceAtMost(1f), (green * lift).coerceAtMost(1f), (blue * lift).coerceAtMost(1f))
}

@Composable
private fun XRayPanel(state: DualScreenPlayerState, tint: Color, pictureSync: Boolean, modifier: Modifier) {
    val livePeople by OnScreenCast.people.collectAsState()
    val liveStatus by OnScreenCast.status.collectAsState()
    val features by DualScreenSettings.features.collectAsState()
    val on = DualScreenSettings.Feature.OnScreenCast in features
    // The TV doesn't send its picture back, so live recognition needs Picture Sync's copy. Without
    // it, never show (stale) matches: just the cast, and say why.
    val people = if (pictureSync) livePeople else emptyList()
    val status = if (pictureSync) liveStatus else "Who's on screen needs Picture Sync while casting (the TV doesn't send its picture back). Showing the full cast."
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color.Black.copy(alpha = 0.35f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("X-RAY", color = tint.brighten(), fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            Spacer(Modifier.width(8.dp))
            Text(if (people.isNotEmpty()) "On screen now" else "Cast", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                if (on) "On" else "Off",
                color = if (on) Color.Black else Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) tint.brighten() else StageGlass)
                    .clickable { DualScreenSettings.setFeature(DualScreenSettings.Feature.OnScreenCast, !on) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (people.isNotEmpty()) {
                people.forEach { person -> PersonRow(person.photo, person.name, person.role, big = true, glow = tint.brighten()) }
            } else {
                if ((on || !pictureSync) && status.isNotBlank()) {
                    Text(status, color = StageMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                }
                state.cast.take(8).forEach { person -> PersonRow(person.photoUrl, person.name, person.role, big = false, glow = null) }
                if (state.cast.isEmpty()) Text("No cast details for this title.", color = StageMuted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun PersonRow(photo: String?, name: String, role: String?, big: Boolean, glow: Color?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        AsyncImage(
            model = photo,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(if (big) 58.dp else 40.dp)
                .clip(CircleShape)
                .background(StageGlass)
                .then(if (glow != null) Modifier.border(2.dp, glow, CircleShape) else Modifier),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(name, color = Color.White, fontSize = if (big) 17.sp else 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            role?.takeIf { it.isNotBlank() }?.let {
                Text("as $it", color = StageMuted, fontSize = if (big) 13.sp else 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Scrubber(cast: CastUi, tint: Color, onSeek: (Long) -> Unit) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val duration = cast.durationMs.coerceAtLeast(1L)
    val fraction = dragFraction ?: (cast.positionMs.toFloat() / duration).coerceIn(0f, 1f)
    Column {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(duration) {
                    detectTapGestures { offset -> onSeek((offset.x / size.width * duration).toLong()) }
                }
                .pointerInput(duration) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragFraction = (it.x / size.width).coerceIn(0f, 1f) },
                        onHorizontalDrag = { change, _ -> dragFraction = (change.position.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            dragFraction?.let { onSeek((it * duration).toLong()) }
                            dragFraction = null
                        },
                        onDragCancel = { dragFraction = null },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val width = maxWidth
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f)))
            Box(Modifier.width(width * fraction).height(6.dp).clip(RoundedCornerShape(50)).background(tint.brighten()))
            Box(
                Modifier
                    .padding(start = (width * fraction - 9.dp).coerceAtLeast(0.dp))
                    .size(if (dragFraction != null) 22.dp else 18.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
        Row(Modifier.fillMaxWidth()) {
            Text(clock((fraction * duration).toLong()), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            if (cast.durationMs > 0) Text("-" + clock(cast.durationMs - (fraction * duration).toLong()), color = StageMuted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun StageRound(icon: ImageVector, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(CircleShape).background(StageGlass).clickable(onClick = onClick),
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
private fun StageChip(label: String, icon: ImageVector, tint: Color, filled: Boolean = false, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) tint.brighten() else StageGlass)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) Color.Black else Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (filled) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ====================================================================== bottom screen

/**
 * The bottom screen while casting: a touchpad for the TV (tap to play / pause, double-tap a side
 * to jump 10 s, swipe across to scrub, up and down for the TV's volume), with haptic ticks, and
 * the TV's tracks, speed, sleep timer, room lights and stop under it.
 */
@Composable
internal fun CastRemotePad(state: DualScreenPlayerState) {
    val cast by ThorCast.ui.collectAsState()
    val sleep by CastSleep.mode.collectAsState()
    val lights by SmartLights.state.collectAsState()
    val features by DualScreenSettings.features.collectAsState()
    val pictureSync = DualScreenSettings.Feature.CastMirror in features
    var confirmStop by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val tint = liveTint()
    val actions = ThorCast.actionsFor(DualScreenBridge.actions)
    var showTracks by remember { mutableStateOf(false) }
    // What the pad is showing as feedback, and when it was last changed.
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(feedbackAt) {
        if (feedbackAt > 0) {
            delay(900L)
            if (SystemClock.elapsedRealtime() - feedbackAt >= 850L) feedback = null
        }
    }
    fun show(text: String) {
        feedback = text
        feedbackAt = SystemClock.elapsedRealtime()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0C0E13), Color(0xFF050608))))
            .padding(14.dp),
    ) {
        // What's on, and where.
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = state.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 64.dp, height = 40.dp).clip(RoundedCornerShape(8.dp)).background(StageGlass),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(state.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(state.episodeLabel, "on ${cast.deviceName ?: "TV"}").joinToString(" · "),
                    color = StageMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                "${clock(cast.positionMs)} / ${clock(cast.durationMs)}",
                color = StageMuted,
                fontSize = 12.sp,
            )
        }
        if (cast.reconnecting) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Reconnecting to ${cast.deviceName ?: "the TV"}… It keeps playing; controls come back in a moment.",
                color = Color.Black,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(StageGold).padding(10.dp),
            )
        }
        Spacer(Modifier.height(10.dp))

        // The touchpad.
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.radialGradient(listOf(tint.copy(alpha = 0.22f), Color.White.copy(alpha = 0.03f)), radius = 900f))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(26.dp))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            val wasPlaying = ThorCast.tvPlaying()
                            ThorCast.togglePlayback()
                            show(if (wasPlaying) "Paused" else "Playing")
                        },
                        onDoubleTap = { offset ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (offset.x < size.width / 2) {
                                ThorCast.seekBy(-10_000L); show("−10 s")
                            } else {
                                ThorCast.seekBy(10_000L); show("+10 s")
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    var axis = 0 // 0 undecided, 1 scrub, 2 volume
                    var startMs = 0L
                    var targetMs = 0L
                    var startVolume = 0.5f
                    var volume = 0.5f
                    var lastTick = 0L
                    var lastVolumeSend = 0L
                    var totalX = 0f
                    var totalY = 0f
                    detectDragGestures(
                        onDragStart = {
                            axis = 0
                            totalX = 0f
                            totalY = 0f
                            startMs = ThorCast.currentTvPositionMs()
                            targetMs = startMs
                            startVolume = ThorCast.ui.value.volume.takeIf { it >= 0f } ?: 0.5f
                            volume = startVolume
                            lastTick = startMs / 10_000L
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            totalX += amount.x
                            totalY += amount.y
                            if (axis == 0 && (abs(totalX) > 24f || abs(totalY) > 24f)) axis = if (abs(totalX) >= abs(totalY)) 1 else 2
                            when (axis) {
                                1 -> {
                                    // The pad's width is 3 minutes; a fast flick goes further.
                                    val speed = (abs(amount.x) / 12f).coerceIn(1f, 6f)
                                    val msPerPx = 180_000f / size.width * speed
                                    targetMs = (targetMs + (amount.x * msPerPx).toLong()).coerceIn(0L, ThorCast.ui.value.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
                                    val tick = targetMs / 10_000L
                                    if (tick != lastTick) {
                                        lastTick = tick
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    val delta = targetMs - startMs
                                    show("${clock(targetMs)}\n${if (delta >= 0) "+" else "−"}${clock(abs(delta))}")
                                }
                                2 -> {
                                    volume = (volume - amount.y / size.height).coerceIn(0f, 1f)
                                    val step = (volume * 20).roundToInt()
                                    if (step != (startVolume * 20).roundToInt()) {
                                        startVolume = volume
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    val now = SystemClock.elapsedRealtime()
                                    if (now - lastVolumeSend > 90L) {
                                        lastVolumeSend = now
                                        ThorCast.setVolume(volume)
                                    }
                                    show("Volume ${(volume * 100).roundToInt()}%")
                                }
                            }
                        },
                        onDragEnd = {
                            when (axis) {
                                1 -> ThorCast.seekTo(targetMs)
                                2 -> ThorCast.setVolume(volume)
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                    )
                },
        ) {
            // Faint guides.
            Canvas(Modifier.fillMaxSize()) {
                val dot = Color.White.copy(alpha = 0.06f)
                val step = 36.dp.toPx()
                var y = step
                while (y < size.height) {
                    var x = step
                    while (x < size.width) {
                        drawCircle(dot, radius = 1.6f, center = Offset(x, y))
                        x += step
                    }
                    y += step
                }
            }
            val current = feedback
            if (current != null) {
                Text(current, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, lineHeight = 38.sp)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(if (cast.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(54.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Tap to ${if (cast.playing) "pause" else "play"} · double-tap a side for 10 s", color = StageMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                    Text("Swipe ←→ to scrub · ↑↓ for TV volume", color = StageMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }
            // A thin progress line along the pad's bottom edge.
            val fraction = if (cast.durationMs > 0) (cast.positionMs.toFloat() / cast.durationMs).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
                Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(tint.brighten()))
            }
        }

        Spacer(Modifier.height(10.dp))
        if (showTracks) {
            TrackPicker(cast, state, actions, onClose = { showTracks = false })
            Spacer(Modifier.height(8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            PadChip("Audio & subs", Icons.Rounded.ClosedCaption, showTracks) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); showTracks = !showTracks }
            PadChip("${trimRate(cast.rate)}×", Icons.Rounded.Speed, cast.rate != 1f) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val rates = listOf(0.75f, 1f, 1.25f, 1.5f)
                ThorCast.setRate(rates[(rates.indexOf(cast.rate).coerceAtLeast(0) + 1) % rates.size])
            }
            PadChip(if (sleep == CastSleep.Mode.Off) "Sleep" else sleep.label, Icons.Rounded.Bedtime, sleep != CastSleep.Mode.Off) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                CastSleep.cycle()
            }
            PadChip(if (lights.live) "Lights LIVE" else "Room lights", Icons.Rounded.Lightbulb, lights.enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (lights.lights.isEmpty()) SmartLights.openScreen() else SmartLights.setEnabled(!lights.enabled)
            }
            PadChip(if (pictureSync) "Picture Sync on" else "Picture Sync", Icons.Rounded.Visibility, pictureSync) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                DualScreenFeatures.toggle(DualScreenSettings.Feature.CastMirror)
                NuvioToastController.show(
                    if (!pictureSync) "Picture Sync on: the Thor plays a hidden copy for Who's on screen, picture lights and 4D Rumble (uses data and battery)"
                    else "Picture Sync off: nothing plays on the Thor",
                    3_500L,
                )
            }
            PadChip("Stop", Icons.Rounded.Stop, confirmStop) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                confirmStop = !confirmStop
            }
        }
        if (confirmStop) {
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .padding(12.dp),
            ) {
                Text("Stop playing on ${cast.deviceName ?: "the TV"}?", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    PadChip("Continue on Thor", Icons.Rounded.PlayArrow, true) { confirmStop = false; ThorCast.stopCasting(continueOnThor = true) }
                    PadChip("Just stop", Icons.Rounded.Stop, false) { confirmStop = false; ThorCast.stopCasting(continueOnThor = false) }
                    PadChip("Cancel", null, false) { confirmStop = false }
                }
            }
        }
    }
}

private fun trimRate(rate: Float): String = if (rate % 1f == 0f) rate.toInt().toString() else rate.toString()

@Composable
private fun TrackPicker(cast: CastUi, state: DualScreenPlayerState, actions: DualScreenPlayerActions?, onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(12.dp),
    ) {
        val audio = cast.tracks.filter { it.type == "AUDIO" }
        val text = cast.tracks.filter { it.type == "TEXT" }
        if (audio.isEmpty() && text.isEmpty()) {
            Text(
                "This stream doesn't offer switchable tracks on the TV. To change language, pick another source on the Thor.",
                color = StageMuted,
                fontSize = 12.sp,
            )
            if (state.hasSources) {
                Spacer(Modifier.height(8.dp))
                PadChip("Other sources", Icons.Rounded.Cast, false) { actions?.openSources(); onClose() }
            }
            return@Column
        }
        if (audio.isNotEmpty()) {
            Text("Audio", color = StageMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                audio.forEach { track -> PadChip(track.name, null, track.id in cast.activeTrackIds) { ThorCast.selectTrack("AUDIO", track.id) } }
            }
        }
        if (text.isNotEmpty()) {
            Text("Subtitles", color = StageMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                PadChip("Off", null, text.none { it.id in cast.activeTrackIds }) { ThorCast.selectTrack("TEXT", null) }
                text.forEach { track -> PadChip(track.name, null, track.id in cast.activeTrackIds) { ThorCast.selectTrack("TEXT", track.id) } }
            }
        }
    }
}

@Composable
private fun PadChip(label: String, icon: ImageVector?, on: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (on) StageGold else Color.White.copy(alpha = 0.09f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (on) Color.Black else Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = if (on) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Battery saver on the bottom screen: dark, with a dim reminder of what's on. Touch to wake. */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.CastPadAsleep(state: DualScreenPlayerState) {
    val cast by ThorCast.ui.collectAsState()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.align(Alignment.Center)) {
        Icon(if (cast.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White.copy(alpha = 0.18f), modifier = Modifier.size(56.dp))
        Text(state.title, color = Color.White.copy(alpha = 0.2f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Touch or press a button to wake · A plays / pauses", color = Color.White.copy(alpha = 0.14f), fontSize = 11.sp)
    }
}
