package com.nuvio.tv.thor.ds

import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Short moments for the watch-party theater: the joystick rings flash a colour, the motors tap. */
internal object ThorFx {
    private val handler = Handler(Looper.getMainLooper())

    /** The rings show [color] for [ms], then go back to the picture (or the user's own colour). */
    fun flash(color: Int, ms: Long = 450L) {
        if (!Ambilight.enabled.value && !DualScreenSettings.isOn(DualScreenSettings.Feature.RingEffects)) return
        JoystickLights.holdUntil = SystemClock.uptimeMillis() + ms
        JoystickLights.showHalves(color, color, color, color, force = true)
        handler.postDelayed({
            if (SystemClock.uptimeMillis() >= JoystickLights.holdUntil && Ambilight.colors.value == null && !RingEffects.running) {
                JoystickLights.restore()
            }
        }, ms + 40)
    }

    /** A tap on the motors ([strong]: someone arrived); not while 4D Rumble is off. */
    fun tap(context: Context, strong: Boolean = false) {
        if (!DualScreenSettings.isOn(DualScreenSettings.Feature.Thunder)) return
        runCatching {
            val effect = VibrationEffect.createWaveform(
                if (strong) longArrayOf(0, 40, 60, 70) else longArrayOf(0, 35),
                if (strong) intArrayOf(0, 200, 0, 255) else intArrayOf(0, 150),
                -1,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator?.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(effect)
            }
        }
    }
}

/**
 * Cinema view: the bottom screen shows only the theater, nothing else on it (B or Exit leave). Opened from the remote's
 * header, the Theater tab and the home screen.
 */
internal object CinemaView {
    private val mutableOn = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** The theater fills the bottom screen (with its controls, or as cinema view). */
    val on: kotlinx.coroutines.flow.StateFlow<Boolean> = mutableOn
    private val mutableDocked = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** The theater with its reactions and buttons below (else cinema view: the room alone). */
    val docked: kotlinx.coroutines.flow.StateFlow<Boolean> = mutableDocked
    private val mutableGlow = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** Glow instead of the theater: the picture carrying on below the top screen, as a TV's ambilight on the wall. */
    val glow: kotlinx.coroutines.flow.StateFlow<Boolean> = mutableGlow
    /** Cinema view's buttons, brought back by a tap or A (uptime ms; 0 hidden). */
    val reveal = kotlinx.coroutines.flow.MutableStateFlow(0L)

    /** Cinema view: the room alone, the whole screen. */
    fun open() { mutableDocked.value = false; mutableOn.value = true }
    /** The watch party's theater, with its controls. */
    fun openTheater() { mutableDocked.value = true; mutableGlow.value = false; mutableOn.value = true }
    fun close() { mutableOn.value = false; com.nuvio.tv.thor.theater.TheaterUi.reset() }
    fun toggleGlow() { mutableGlow.value = !mutableGlow.value }
    fun showControls() { reveal.value = android.os.SystemClock.uptimeMillis() }
}

/** Cinema view's Glow: nothing on screen but the light of the film, spilling down from the top screen. */
@androidx.compose.runtime.Composable
internal fun CinemaGlow(onTap: () -> Unit) {
    val lit by rememberScreenLight()
    val raw by Ambilight.screenLight.collectAsState()
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier.fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black)
            .drawBehind {
                lit?.let { drawCast(it.edge(), it.leftColor(), it.rightColor(), 1f) }
                drawLightSwatches(raw)
            }
            .pointerInput(Unit) { detectTapGestures { onTap() } },
    )
}

/** The filtered screen light, for drawing: [ScreenLight.ZONES] zones and the two walls, linear. */
internal class ScreenLit(val zones: FloatArray, val left: FloatArray, val right: FloatArray) {
    val count: Int get() = zones.size / 3
    fun zone(i: Int, alpha: Float = 1f) = linearToColor(zones[i * 3], zones[i * 3 + 1], zones[i * 3 + 2], alpha)
    fun edge(): List<androidx.compose.ui.graphics.Color> = List(count) { zone(it) }
    /** Adjacent zones averaged in linear light: 8 for the remote. */
    fun edge8(): List<androidx.compose.ui.graphics.Color> = List(count / 2) { j ->
        val a = j * 6
        linearToColor((zones[a] + zones[a + 3]) / 2f, (zones[a + 1] + zones[a + 4]) / 2f, (zones[a + 2] + zones[a + 5]) / 2f)
    }
    fun leftColor() = linearToColor(left[0], left[1], left[2])
    fun rightColor() = linearToColor(right[0], right[1], right[2])

    companion object {
        /** For tests and previews: sRGB colours as a settled light. */
        fun of(edge: List<Int>, left: Int, right: Int): ScreenLit {
            fun lin(c: Int, out: FloatArray, at: Int) {
                out[at] = LinearColor.toLinear[(c shr 16) and 0xFF]; out[at + 1] = LinearColor.toLinear[(c shr 8) and 0xFF]; out[at + 2] = LinearColor.toLinear[c and 0xFF]
            }
            val z = FloatArray(edge.size * 3).also { edge.forEachIndexed { i, c -> lin(c, it, i * 3) } }
            return ScreenLit(z, FloatArray(3).also { lin(left, it, 0) }, FloatArray(3).also { lin(right, it, 0) })
        }
    }
}

/**
 * The one screen-light filter (ScreenLightFilter) run on Ambilight's samples at the frame rate; null while nothing is
 * being read. Every view that lights the bottom screen reads this, so Glow, the theater and the remote agree.
 */
@androidx.compose.runtime.Composable
internal fun rememberScreenLight(): androidx.compose.runtime.State<ScreenLit?> {
    val sample by Ambilight.screenLight.collectAsState()
    val latest = androidx.compose.runtime.rememberUpdatedState(sample)
    val out = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<ScreenLit?>(null) }
    // Runs only while something is being read: no sample, no frame loop (and nothing lit).
    val reading = sample != null
    androidx.compose.runtime.LaunchedEffect(reading) {
        if (!reading) { out.value = null; return@LaunchedEffect }
        val filter = ScreenLightFilter()
        var last = 0L
        while (true) androidx.compose.runtime.withFrameMillis { t ->
            val dt = if (last == 0L) 16f else (t - last).toFloat().coerceIn(1f, 100f)
            last = t
            val s = latest.value ?: return@withFrameMillis
            filter.step(s, SystemClock.uptimeMillis(), dt)
            out.value = ScreenLit(filter.zones.copyOf(), filter.left.copyOf(), filter.right.copyOf())
        }
    }
    return out
}

/** Light test strip (under More): the raw zones as opaque swatches along the top, before any blending. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLightSwatches(s: ScreenSample?) {
    if (!ScreenLightDebug.on || s == null) return
    val w = size.width / s.count
    val h = 24f * size.width / 1080f
    for (i in 0 until s.count) {
        val r = s.zones[i * 3]
        val c = if (r.isNaN()) androidx.compose.ui.graphics.Color(0xFF444444) else linearToColor(r, s.zones[i * 3 + 1], s.zones[i * 3 + 2])
        drawRect(c, androidx.compose.ui.geometry.Offset(i * w, 0f), androidx.compose.ui.geometry.Size(w, h))
    }
}

/**
 * Light cast down from the top screen: each stretch of the picture's bottom edge shines down from the hinge in its own
 * colour, brightest at the top and fading by two thirds of the way down, the sides of the picture washing the edges.
 * Not a copy of the picture: light from it. At [strength] (over other things, a little less).
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCast(
    edge: List<androidx.compose.ui.graphics.Color>,
    left: androidx.compose.ui.graphics.Color?, right: androidx.compose.ui.graphics.Color?, strength: Float,
) {
        if (edge.isEmpty()) return
        val w = size.width; val h = size.height
        val n = edge.size
        // Tall, narrow beams (each about two stretches wide) so neighbours blend but the left stays the left.
        val rx = 2.1f * w / n
        val ry = h * 0.9f
        edge.forEachIndexed { i, c ->
            val cx = (i + 0.5f) * w / n
            withTransform({ translate(cx, -h * 0.06f); scale(1f, ry / rx, androidx.compose.ui.geometry.Offset.Zero) }) {
                drawCircle(
                    androidx.compose.ui.graphics.Brush.radialGradient(
                        0f to c.copy(alpha = 0.8f), 0.4f to c.copy(alpha = 0.38f), 0.75f to c.copy(alpha = 0.1f), 1f to androidx.compose.ui.graphics.Color.Transparent,
                        center = androidx.compose.ui.geometry.Offset.Zero, radius = rx,
                    ),
                    radius = rx, center = androidx.compose.ui.geometry.Offset.Zero, alpha = 0.6f * strength,
                    blendMode = androidx.compose.ui.graphics.BlendMode.Screen,
                )
            }
        }
        listOf(0f to left, w to right).forEach { (x, value) ->
            value?.let { color ->
                val center = androidx.compose.ui.geometry.Offset(x, h * 0.1f)
                drawCircle(
                    androidx.compose.ui.graphics.Brush.radialGradient(listOf(color.copy(alpha = 0.35f * strength), androidx.compose.ui.graphics.Color.Transparent), center, w * 0.5f),
                    radius = w * 0.5f, center = center, blendMode = androidx.compose.ui.graphics.BlendMode.Screen,
                )
            }
        }
        // The hinge line itself glows a little: where the light comes from.
        if (n >= 2) drawRect(
            androidx.compose.ui.graphics.Brush.horizontalGradient(edge.map { it.copy(alpha = 0.85f * strength) }),
            size = androidx.compose.ui.geometry.Size(w, 5f * w / 1080f), // 5 px of the design
        )
    }
