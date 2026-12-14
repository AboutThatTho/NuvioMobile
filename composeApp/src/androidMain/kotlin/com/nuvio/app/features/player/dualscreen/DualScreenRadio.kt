package com.nuvio.app.features.player.dualscreen

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.radio.Radio
import com.nuvio.app.features.radio.RadioLook
import com.nuvio.app.features.radio.RadioNowPlaying
import com.nuvio.app.features.radio.RadioVisualizer
import com.nuvio.app.features.radio.StationLogo
import com.nuvio.app.features.radio.VisualPicker
import com.nuvio.app.features.radio.rememberRadioClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Whether the bottom screen shows the dashboard instead of the radio while it plays. */
internal object RadioBottom {
    val dashboard = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/** On the dashboard while the radio plays: what's on, and a way back to it. */
@Composable
internal fun RadioReturnStrip(accent: Color) {
    val now by Radio.now.collectAsState()
    val current = now ?: return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.14f))
            .clickable { RadioBottom.dashboard.value = false }
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        StationLogo(current.station, Modifier.size(34.dp), corner = 17.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(current.station.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(current.song ?: "Radio · tap to return", color = RadioBottomMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SmallRound(if (current.playing || current.buffering) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", 38.dp) { Radio.togglePause() }
    }
}

private val RadioBottomBackground = Color(0xFF05070A)
private val RadioBottomMuted = Color(0xFF8E979F)

/**
 * The bottom screen while the radio plays: the animation fills the screen around the station's
 * logo, with the controls under it. Its top edge glows with the same light as the rings.
 */
@Composable
internal fun DualScreenRadio(now: RadioNowPlaying, host: DualScreenHost, onHide: () -> Unit, onDashboard: () -> Unit) {
    val spectrum by Radio.spectrum.collectAsState()
    val visual by Radio.visual.collectAsState()
    val linked by Radio.lightsLinked.collectAsState()
    val ambilight by Ambilight.enabled.collectAsState()
    val favourites by Radio.favourites.collectAsState()
    val accent = MaterialTheme.colorScheme.primary
    val palette = RadioLook.palette(now)
    val clock = rememberRadioClock()
    val haptic = LocalHapticFeedback.current
    val tap: (() -> Unit) -> Unit = { action ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        action()
    }

    DimmableScreen(
        host = host,
        dimAfterMs = if (now.playing) 30_000L else 60_000L,
        // Dimmed: just the animation, as a light show.
        ambient = {
            RadioVisualizer(visual, spectrum, palette, now.playing, Modifier.fillMaxSize(), hole = 0.18f, clock = clock)
        },
    ) {
        Box(modifier = Modifier.fillMaxSize().background(RadioBottomBackground)) {
            // The glow along the top edge, next to the main screen: the same light as the rings.
            if (ambilight && linked) EdgeGlow(now, palette, clock)
            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("RADIO", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (now.playing) "● LIVE" else if (now.buffering) "Tuning in…" else "Paused",
                        color = if (now.playing) Color(0xFFFF6B60) else RadioBottomMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    SmallRound(Icons.Rounded.Dashboard, "Dashboard", 36.dp) { tap(onDashboard) }
                    Spacer(Modifier.width(6.dp))
                    SmallRound(Icons.Rounded.VisibilityOff, "Hide this screen", 36.dp) { tap(onHide) }
                }
                BoxWithConstraints(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().weight(1f)) {
                    val logo = minOf(maxWidth, maxHeight) * 0.36f
                    RadioVisualizer(visual, spectrum, palette, now.playing, Modifier.fillMaxSize(), hole = 0.2f, clock = clock)
                    StationLogo(now.station, Modifier.size(logo), corner = logo / 2)
                    if (now.buffering) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(logo * 0.3f))
                }
                NowLines(now, accent)
                Spacer(Modifier.height(10.dp))
                val favourite = favourites.any { it.id == now.station.id }
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SmallRound(if (favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite", 52.dp, if (favourite) accent else Color.White) {
                        tap { Radio.toggleFavourite(now.station) }
                    }
                    SmallRound(Icons.Rounded.SkipPrevious, "Previous station", 58.dp) { tap { Radio.previous() } }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(78.dp).clip(CircleShape).background(Color.White).clickable { tap { Radio.togglePause() } },
                    ) {
                        Icon(
                            if (now.playing || now.buffering) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (now.playing) "Pause" else "Play",
                            tint = Color.Black,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                    SmallRound(Icons.Rounded.SkipNext, "Next station", 58.dp) { tap { Radio.next() } }
                    SmallRound(Icons.Rounded.Close, "Stop the radio", 52.dp) { tap { Radio.stop() } }
                }
                Spacer(Modifier.height(10.dp))
                VisualPicker(visual, accent, Modifier.fillMaxWidth())
                if (linked && !ambilight) {
                    Text(
                        "Turn on Ambilight to light up the rings with the music",
                        color = RadioBottomMuted,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { tap { Ambilight.setEnabled(true) } }
                            .padding(4.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NowLines(now: RadioNowPlaying, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(now.station.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            now.error ?: now.song ?: now.station.subtitle.ifBlank { "Live" },
            color = when {
                now.error != null -> Color(0xFFFF8A80)
                now.song != null -> accent
                else -> RadioBottomMuted
            },
            fontSize = 14.sp,
            maxLines = 1,
            modifier = Modifier.basicMarquee(),
        )
    }
}

@Composable
private fun EdgeGlow(now: RadioNowPlaying, palette: List<Int>, clock: () -> Long) {
    val spectrum by Radio.spectrum.collectAsState()
    val visual by Radio.visual.collectAsState()
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val frame = RadioLook.lights(visual, spectrum, palette, clock(), now.playing)
        val segment = size.width / frame.glow.size
        frame.glow.forEachIndexed { i, color ->
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color(color).copy(alpha = 0.75f * frame.intensity), Color.Transparent),
                    startY = 0f,
                    endY = size.height,
                ),
                topLeft = androidx.compose.ui.geometry.Offset(i * segment, 0f),
                size = androidx.compose.ui.geometry.Size(segment + 1f, size.height),
            )
        }
    }
}

@Composable
private fun SmallRound(icon: ImageVector, description: String, size: Dp, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.09f)).clickable(onClick = onClick),
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(size * 0.48f))
    }
}

/**
 * The joystick rings while the radio plays (Ambilight on, "Lights follow" on): they move with the
 * chosen animation, about 20 times a second. A video takes them back.
 */
internal object RadioRings {
    private const val FRAME_MS = 50L
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @Volatile
    var running = false
        private set
    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch { Radio.now.collect { refresh() } }
        scope.launch { Radio.lightsLinked.collect { refresh() } }
        scope.launch { Ambilight.enabled.collect { refresh() } }
        scope.launch { DualScreenBridge.state.collect { refresh() } }
    }

    private fun wanted(): Boolean =
        Radio.now.value != null && Radio.lightsLinked.value && Ambilight.enabled.value && DualScreenBridge.state.value == null

    private fun refresh() {
        val want = wanted()
        if (want && !running) {
            running = true
            JoystickLights.prepare()
            handler.post(frame)
        } else if (!want && running) {
            running = false
            handler.removeCallbacks(frame)
            if (!Ambilight.isSampling() && !RingEffects.running) JoystickLights.restore()
        }
    }

    private val frame = object : Runnable {
        override fun run() {
            if (!running) return
            val now = Radio.now.value
            if (now == null || !wanted()) {
                refresh()
                return
            }
            val light = RadioLook.lights(Radio.visual.value, Radio.spectrum.value, RadioLook.palette(now), SystemClock.uptimeMillis(), now.playing)
            JoystickLights.showHalves(
                LinearColor.forLed(light.left1),
                LinearColor.forLed(light.left2),
                LinearColor.forLed(light.right1),
                LinearColor.forLed(light.right2),
            )
            handler.postDelayed(this, FRAME_MS)
        }
    }
}
