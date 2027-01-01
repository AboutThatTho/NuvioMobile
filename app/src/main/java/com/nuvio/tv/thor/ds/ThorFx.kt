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
    val colors by Ambilight.colors.collectAsState()
    val strip by Ambilight.ambientStrip.collectAsState()
    androidx.compose.runtime.DisposableEffect(Unit) {
        Ambilight.theaterOpen = true
        onDispose { Ambilight.theaterOpen = false }
    }
    // The 16 colours read straight from the strip are eased here, in linear light: up in 120 ms, down in 320.
    val target = androidx.compose.runtime.rememberUpdatedState(edgeColors(colors, strip))
    val smoothed = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(target.value) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        var last = 0L
        var current = smoothed.value.map { linearRgb(it) }
        while (true) androidx.compose.runtime.withFrameMillis { t ->
            val dt = if (last == 0L) 16f else (t - last).toFloat().coerceIn(1f, 100f)
            last = t
            val goal = target.value.map { linearRgb(it) }
            current = if (current.size != goal.size) goal else List(goal.size) { i ->
                val rising = goal[i].sum() > current[i].sum()
                val k = 1f - kotlin.math.exp(-dt / if (rising) 120f else 320f)
                FloatArray(3) { c -> current[i][c] + (goal[i][c] - current[i][c]) * k }
            }
            smoothed.value = current.map { srgbColor(it) }
        }
    }
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier.fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black)
            .drawBehind { drawCast(smoothed.value, colors, 1f) }
            .pointerInput(Unit) { detectTapGestures { onTap() } },
    )
}

/** The picture's bottom edge in [count] colours, left to right (from Ambilight's strip: its first row is that edge). */
internal fun edgeColors(colors: AmbiColors?, strip: android.graphics.Bitmap?, count: Int = 16): List<androidx.compose.ui.graphics.Color> {
    if (strip != null && strip.width >= count && strip.height >= 2) {
        val rows = minOf(3, strip.height)
        return List(count) { i ->
            val x0 = i * strip.width / count
            val x1 = ((i + 1) * strip.width / count).coerceAtLeast(x0 + 1)
            var r = 0f; var g = 0f; var b = 0f; var n = 0
            for (y in 0 until rows) for (x in x0 until x1) {
                val p = strip.getPixel(x, y)
                r += (p shr 16 and 0xFF); g += (p shr 8 and 0xFF); b += (p and 0xFF); n++
            }
            androidx.compose.ui.graphics.Color(r / n / 255f, g / n / 255f, b / n / 255f)
        }
    }
    return colors?.edge?.map { androidx.compose.ui.graphics.Color(it) }.orEmpty()
}

/**
 * Light cast down from the top screen: each stretch of the picture's bottom edge shines down from the hinge in its own
 * colour, brightest at the top and fading by two thirds of the way down, the sides of the picture washing the edges.
 * Not a copy of the picture: light from it.
 */
internal fun androidx.compose.ui.Modifier.castLight(colors: AmbiColors?, strip: android.graphics.Bitmap?): androidx.compose.ui.Modifier =
    drawBehind { drawCast(edgeColors(colors, strip), colors, 1f) }

/** The cast light itself (see [castLight]), at [strength] (over other things, a little less). */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCast(
    edge: List<androidx.compose.ui.graphics.Color>, colors: AmbiColors?, strength: Float,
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
        colors?.let { c ->
            listOf(0f to c.left, w to c.right).forEach { (x, value) ->
                val color = androidx.compose.ui.graphics.Color(value)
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

private fun linearRgb(c: androidx.compose.ui.graphics.Color) =
    floatArrayOf(Math.pow(c.red.toDouble(), 2.2).toFloat(), Math.pow(c.green.toDouble(), 2.2).toFloat(), Math.pow(c.blue.toDouble(), 2.2).toFloat())

private fun srgbColor(v: FloatArray) = androidx.compose.ui.graphics.Color(
    Math.pow(v[0].coerceIn(0f, 1f).toDouble(), 1 / 2.2).toFloat(),
    Math.pow(v[1].coerceIn(0f, 1f).toDouble(), 1 / 2.2).toFloat(),
    Math.pow(v[2].coerceIn(0f, 1f).toDouble(), 1 / 2.2).toFloat(),
)
