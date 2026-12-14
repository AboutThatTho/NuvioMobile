package com.nuvio.app.features.radio

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** The four ring halves (left LED 1, 2, right LED 1, 2) and the bottom glow, for one moment. */
data class RadioLightFrame(
    val left1: Int,
    val left2: Int,
    val right1: Int,
    val right2: Int,
    /** Colours across the bottom screen's glow, left to right. */
    val glow: List<Int>,
    /** How strongly the glow shows, 0..1. */
    val intensity: Float,
)

/**
 * The colours and the light for each animation. The screens and the joystick rings both use
 * this, so the Ambilight moves exactly with what's on screen.
 */
object RadioLook {
    /** The station's colours, or ones made from its name when the logo gave none. */
    fun palette(now: RadioNowPlaying?): List<Int> {
        val fromLogo = now?.palette.orEmpty()
        if (fromLogo.size >= 3) return fromLogo.take(3)
        val seed = (now?.station?.tagList?.firstOrNull() ?: now?.station?.name ?: "radio").hashCode()
        val hue = ((seed % 360) + 360) % 360
        val made = listOf(hsv(hue.toFloat(), 0.8f, 1f), hsv((hue + 40f) % 360f, 0.75f, 1f), hsv((hue + 200f) % 360f, 0.7f, 1f))
        return (fromLogo + made).take(3)
    }

    fun lights(visual: RadioVisual, spectrum: RadioSpectrum, palette: List<Int>, timeMs: Long, playing: Boolean): RadioLightFrame {
        val a = palette.getOrElse(0) { 0xFF5AC8FA.toInt() }
        val b = palette.getOrElse(1) { a }
        val c = palette.getOrElse(2) { b }
        val t = timeMs / 1000.0
        if (!playing) {
            val breath = (0.15 + 0.15 * sin(t * 2 * PI / 3.2)).toFloat()
            val dim = scale(a, breath)
            return RadioLightFrame(dim, dim, dim, dim, List(GLOW) { dim }, breath)
        }
        return when (visual) {
            RadioVisual.Pulse -> {
                val main = listOf(a, b, c)[(spectrum.beats % 3).toInt()]
                val level = 0.14f + 0.86f * max(spectrum.beat, spectrum.bass * 0.75f)
                val color = scale(main, level)
                RadioLightFrame(color, color, color, color, List(GLOW) { i -> scale(mix(main, b, i / (GLOW - 1f)), level) }, level)
            }
            RadioVisual.Spectrum -> {
                fun band(from: Int, to: Int) = spectrum.bands.subList(from, to).average().toFloat()
                fun lit(v: Float) = 0.06f + 0.94f * v.coerceIn(0f, 1f).pow(0.8f)
                RadioLightFrame(
                    left1 = scale(a, lit(band(0, 5))),
                    left2 = scale(mix(a, b, 0.5f), lit(band(5, 12))),
                    right1 = scale(b, lit(band(12, 21))),
                    right2 = scale(c, lit(band(21, 32))),
                    glow = List(GLOW) { i ->
                        val from = i * 4
                        val f = i / (GLOW - 1f)
                        scale(if (f < 0.5f) mix(a, b, f * 2) else mix(b, c, f * 2 - 1), lit(band(from, from + 4)))
                    },
                    intensity = 0.3f + 0.7f * spectrum.level,
                )
            }
            RadioVisual.Aurora -> {
                fun flow(offset: Double): Int {
                    val phase = (sin(t * 0.35 + offset) + 1) / 2
                    val phase2 = (sin(t * 0.21 + offset * 1.7) + 1) / 2
                    val base = mix(mix(a, b, phase.toFloat()), c, (phase2 * 0.6).toFloat())
                    return scale(base, (0.35f + 0.45f * spectrum.level + 0.2f * phase2.toFloat()).coerceAtMost(1f))
                }
                RadioLightFrame(flow(0.0), flow(0.8), flow(2.1), flow(2.9), List(GLOW) { i -> flow(i * 0.45) }, 0.45f + 0.4f * spectrum.level)
            }
            RadioVisual.Orbit -> {
                // A beam goes round: left 1 → left 2 → right 2 → right 1, faster when the music is busy.
                val turns = orbitTurns(timeMs, spectrum)
                fun beam(position: Double): Float {
                    val d = cos(2 * PI * (turns - position))
                    return (0.05 + 0.95 * max(0.0, d).pow(3)).toFloat()
                }
                val color = listOf(a, b, c)[((spectrum.beats / 4) % 3).toInt()]
                RadioLightFrame(
                    left1 = scale(color, beam(0.0)),
                    left2 = scale(color, beam(0.25)),
                    right2 = scale(color, beam(0.5)),
                    right1 = scale(color, beam(0.75)),
                    glow = List(GLOW) { i -> scale(color, beam(i / GLOW.toDouble()) * 0.9f + 0.1f) },
                    intensity = 0.5f + 0.5f * spectrum.level,
                )
            }
            RadioVisual.Still -> {
                val level = (0.55 + 0.08 * sin(t * 2 * PI / 6)).toFloat()
                RadioLightFrame(scale(a, level), scale(a, level), scale(b, level), scale(b, level), List(GLOW) { i -> scale(mix(a, b, i / (GLOW - 1f)), level) }, level)
            }
        }
    }

    /** How far round the Orbit beam has gone (in turns); about one turn every 2 s, quicker with energy. */
    fun orbitTurns(timeMs: Long, spectrum: RadioSpectrum): Double {
        val speed = 0.35 + 0.5 * spectrum.level + 0.25 * spectrum.beat
        orbitPhase += (timeMs - orbitLast).coerceIn(0L, 100L) / 1000.0 * speed
        orbitLast = timeMs
        return orbitPhase
    }

    private var orbitPhase = 0.0
    private var orbitLast = 0L
    const val GLOW = 8

    fun hsv(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1 - abs((h / 60f) % 2 - 1))
        val m = v - c
        val (r, g, b) = when {
            h < 60 -> Triple(c, x, 0f)
            h < 120 -> Triple(x, c, 0f)
            h < 180 -> Triple(0f, c, x)
            h < 240 -> Triple(0f, x, c)
            h < 300 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return argb(((r + m) * 255).toInt(), ((g + m) * 255).toInt(), ((b + m) * 255).toInt())
    }

    fun argb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    fun scale(color: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        return argb(((color shr 16 and 0xFF) * k).toInt(), ((color shr 8 and 0xFF) * k).toInt(), ((color and 0xFF) * k).toInt())
    }

    fun mix(x: Int, y: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        fun ch(shift: Int) = ((x shr shift and 0xFF) * (1 - k) + (y shr shift and 0xFF) * k).toInt()
        return argb(ch(16), ch(8), ch(0))
    }
}

/** Milliseconds, advancing every frame while shown: drives the animations smoothly between audio updates. */
@Composable
fun rememberRadioClock(): () -> Long {
    var time by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameMillis { time = it }
    }
    return { time }
}

/**
 * The chosen animation, drawn around the centre (where the station's logo sits).
 * [hole] is the logo's radius as a fraction of the shorter side.
 */
@Composable
fun RadioVisualizer(
    visual: RadioVisual,
    spectrum: RadioSpectrum,
    palette: List<Int>,
    playing: Boolean,
    modifier: Modifier = Modifier,
    hole: Float = 0.2f,
    clock: () -> Long = rememberRadioClock(),
) {
    val bursts = remember { ArrayList<Pair<Long, Int>>() }
    val lastBeat = remember { longArrayOf(-1L) }
    val particles = remember { List(36) { Particle(it) } }
    Canvas(modifier = modifier) {
        val now = clock()
        val colors = palette.map { Color(it) }.ifEmpty { listOf(Color(0xFF5AC8FA)) }
        val a = colors[0]
        val b = colors.getOrElse(1) { a }
        val c = colors.getOrElse(2) { b }
        val center = Offset(size.width / 2, size.height / 2)
        val short = min(size.width, size.height)
        val inner = short * hole
        val energy = if (playing) spectrum.level else 0f

        // A soft glow behind everything, breathing with the bass.
        drawCircle(
            brush = Brush.radialGradient(
                listOf(a.copy(alpha = 0.18f + 0.3f * (if (playing) spectrum.bass else 0.1f)), Color.Transparent),
                center = center,
                radius = short * (0.55f + 0.15f * energy),
            ),
            radius = short * (0.55f + 0.15f * energy),
            center = center,
        )
        if (!playing) return@Canvas

        when (visual) {
            RadioVisual.Pulse -> {
                if (spectrum.beats != lastBeat[0]) {
                    if (lastBeat[0] >= 0) bursts += now to (spectrum.beats % 3).toInt()
                    lastBeat[0] = spectrum.beats
                }
                bursts.removeAll { now - it.first > 1_400L }
                val maxR = max(size.width, size.height) * 0.6f
                bursts.forEach { (start, index) ->
                    val f = ((now - start) / 1_400f).coerceIn(0f, 1f)
                    val eased = 1 - (1 - f).pow(3)
                    drawCircle(
                        color = colors.getOrElse(index) { a }.copy(alpha = 0.55f * (1 - f)),
                        radius = inner + (maxR - inner) * eased,
                        center = center,
                        style = Stroke(width = short * 0.018f * (1 - f) + 1.5f),
                    )
                }
                drawCircle(
                    brush = Brush.radialGradient(listOf(b.copy(alpha = 0.55f * spectrum.beat), Color.Transparent), center, inner * 1.9f),
                    radius = inner * 1.9f,
                    center = center,
                )
            }
            RadioVisual.Spectrum -> {
                val bars = RadioSpectrum.BANDS * 2
                val maxLen = short * 0.3f
                for (i in 0 until bars) {
                    // Mirrored: bass at the top, treble meeting at the bottom.
                    val band = if (i < RadioSpectrum.BANDS) i else bars - 1 - i
                    val v = spectrum.bands.getOrElse(band) { 0f }
                    val angle = -PI / 2 + 2 * PI * i / bars
                    val dir = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    val start = center + dir * (inner + short * 0.02f)
                    val end = start + dir * (short * 0.012f + maxLen * v)
                    val f = band / (RadioSpectrum.BANDS - 1f)
                    val color = if (f < 0.5f) lerp(a, b, f * 2) else lerp(b, c, f * 2 - 1)
                    drawLine(color.copy(alpha = 0.9f), start, end, strokeWidth = short * 0.016f, cap = StrokeCap.Round)
                }
            }
            RadioVisual.Aurora -> {
                val t = now / 1000.0
                listOf(a, b, c).forEachIndexed { i, color ->
                    val o = Offset(
                        center.x + (size.width * 0.32f * sin(t * (0.13 + i * 0.05) + i * 2.1)).toFloat(),
                        center.y + (size.height * 0.28f * cos(t * (0.11 + i * 0.04) + i * 1.3)).toFloat(),
                    )
                    val r = short * (0.55f + 0.2f * energy + 0.08f * sin(t * 0.5 + i).toFloat())
                    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.42f + 0.2f * energy), Color.Transparent), o, r), r, o)
                }
            }
            RadioVisual.Orbit -> {
                val turns = RadioLook.orbitTurns(now, spectrum)
                particles.forEach { p ->
                    val radius = inner + short * (0.06f + p.lane * 0.07f) + short * 0.03f * spectrum.bass
                    val angle = 2 * PI * (turns * p.speed + p.offset)
                    val color = listOf(a, b, c)[p.lane % 3]
                    for (k in 0 until 4) {
                        val back = angle - k * 0.07 * p.speed
                        val pos = center + Offset(cos(back).toFloat(), sin(back).toFloat()) * radius
                        drawCircle(color.copy(alpha = (0.85f - k * 0.2f) * (0.5f + 0.5f * spectrum.treble)), short * (0.007f + 0.006f * p.size) * (1 - k * 0.18f), pos)
                    }
                }
            }
            RadioVisual.Still -> Unit
        }
    }
}

private class Particle(seed: Int) {
    val lane = seed % 4
    val offset = (seed * 0.618034) % 1.0
    val speed = 0.6 + (seed * 0.37 % 1.0) * 0.8
    val size = (seed * 0.73f) % 1f
}

private fun lerp(x: Color, y: Color, f: Float): Color = Color(
    red = x.red + (y.red - x.red) * f,
    green = x.green + (y.green - x.green) * f,
    blue = x.blue + (y.blue - x.blue) * f,
    alpha = 1f,
)

@Suppress("unused")
private fun DrawScope.noop() = Unit
