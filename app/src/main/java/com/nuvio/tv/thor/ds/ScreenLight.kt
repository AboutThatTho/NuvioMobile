package com.nuvio.tv.thor.ds

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * One reading of the film's light, shared by Glow, the theater and the remote: [ZONES] stretches of the picture's
 * bottom edge (left to right, next to the hinge) and its two sides. Linear light, 0–1. A zone nothing could be read
 * from is NaN. Read once per captured frame from Ambilight's own analysis (nothing is captured twice).
 */
internal class ScreenSample(
    /** ZONES x 3 (r, g, b), linear. */
    val zones: FloatArray,
    /** How much of each zone counted (subtitles and logos count for almost nothing), 0–1. */
    val coverage: FloatArray,
    val left: FloatArray,
    val right: FloatArray,
    /** Uptime ms of the capture. */
    val atMs: Long,
    /** A confirmed scene cut: the light jumps to this sample instead of easing. */
    val cut: Boolean,
    val source: String = "",
    /** How long reading this frame took, ms. */
    val frameMs: Float = 0f,
) {
    val count: Int get() = coverage.size
}

internal object ScreenLight {
    const val ZONES = 16

    /** The three rows nearest the hinge, nearest first. */
    private val ROW_WEIGHTS = floatArrayOf(0.5f, 0.3f, 0.2f)

    /**
     * How much a cell counts for the light: the analysis mask, cubed. Subtitles (0.08) and logos (0.12) fall to almost
     * nothing, so white text on navy leaves navy; yet a zone that is all "subtitle-like" (snow, a white wall) still has
     * weight and reads its own colour rather than going dark.
     */
    fun weightOf(mask: Float): Float = mask.coerceIn(0f, 1f).let { it * it * it }

    /** Relative luminance of linear sRGB. */
    fun luma(r: Float, g: Float, b: Float): Float = 0.2126f * r + 0.7152f * g + 0.0722f * b

    /**
     * The bottom edge in [count] zones from one analysed frame (active picture only: the bars are already cut away).
     * Narrower than [count] columns: one zone per column, resampled at the zone centres.
     */
    fun zones(
        r: FloatArray, g: FloatArray, b: FloatArray, mask: FloatArray, w: Int, h: Int,
        count: Int = ZONES, out: FloatArray = FloatArray(count * 3), coverage: FloatArray = FloatArray(count),
    ): FloatArray {
        require(w > 0 && h > 0 && out.size >= count * 3 && coverage.size >= count)
        val n = min(count, w)
        val zr = FloatArray(n); val zg = FloatArray(n); val zb = FloatArray(n); val zc = FloatArray(n)
        val rows = min(3, h)
        var full = 0f
        for (d in 0 until rows) full += ROW_WEIGHTS[d]
        for (zone in 0 until n) {
            val x0 = zone * w / n
            val x1 = max(x0 + 1, (zone + 1) * w / n)
            var sr = 0f; var sg = 0f; var sb = 0f; var valid = 0f; var unmasked = 0f
            for (d in 0 until rows) {
                val row = (h - 1 - d) * w
                val weight = ROW_WEIGHTS[d]
                for (x in x0 until x1) {
                    val i = row + x
                    val m = mask[i].coerceIn(0f, 1f)
                    val k = weight * weightOf(m)
                    valid += k
                    unmasked += weight * m
                    sr += r[i] * k; sg += g[i] * k; sb += b[i] * k
                }
            }
            if (valid > 1e-9f) {
                zr[zone] = sr / valid; zg[zone] = sg / valid; zb[zone] = sb / valid
            } else {
                zr[zone] = Float.NaN; zg[zone] = Float.NaN; zb[zone] = Float.NaN
            }
            zc[zone] = unmasked / (full * (x1 - x0))
        }
        for (i in 0 until count) {
            val src = if (n == count) i else (((i + 0.5f) / count) * n).toInt().coerceIn(0, n - 1)
            out[i * 3] = zr[src]; out[i * 3 + 1] = zg[src]; out[i * 3 + 2] = zb[src]
            coverage[i] = zc[src]
        }
        return out
    }

    /** One side of the picture: the existing Ambilight spot weights for that wall, in linear light. */
    fun side(r: FloatArray, g: FloatArray, b: FloatArray, mask: FloatArray, weights: FloatArray): FloatArray {
        var sr = 0f; var sg = 0f; var sb = 0f; var total = 0f
        for (i in weights.indices) {
            if (i >= mask.size) break
            val k = weights[i] * weightOf(mask[i])
            if (k <= 0f) continue
            total += k
            sr += r[i] * k; sg += g[i] * k; sb += b[i] * k
        }
        return if (total > 1e-9f) floatArrayOf(sr / total, sg / total, sb / total) else floatArrayOf(0f, 0f, 0f)
    }

    /** Vivid screen light, applied once here and nowhere else: colour pushed away from its own grey, brightness kept. */
    fun vivid(rgb: FloatArray, at: Int = 0, amount: Float = 1.35f) {
        val r = rgb[at]; val g = rgb[at + 1]; val b = rgb[at + 2]
        if (r.isNaN()) return
        val y = luma(r, g, b)
        rgb[at] = (y + (r - y) * amount).coerceIn(0f, 1f)
        rgb[at + 1] = (y + (g - y) * amount).coerceIn(0f, 1f)
        rgb[at + 2] = (y + (b - y) * amount).coerceIn(0f, 1f)
    }
}

/**
 * Scene cuts for the light: a big jump in the picture is believed only when the next sample agrees with it (two
 * consistent samples), so a flash or one bad frame doesn't snap the room.
 */
internal class ScreenCutGate {
    private var candidate: FloatArray? = null

    fun check(zones: FloatArray, cutScore: Float): Boolean {
        val pending = candidate
        candidate = null
        if (pending != null && pending.size == zones.size) {
            var diff = 0f; var n = 0
            for (i in zones.indices) if (!zones[i].isNaN() && !pending[i].isNaN()) { diff += abs(zones[i] - pending[i]); n++ }
            if (n > 0 && diff / n < 0.06f) return true
        }
        if (cutScore > 38f) candidate = zones.copyOf()
        return false
    }
}

/**
 * The one filter every view runs on the samples: per zone, one gain for all three channels (so colours don't shift
 * while they fade), 120 ms to rise and 320 ms to fall in linear light; a confirmed cut jumps. A zone that can't be read
 * holds for 120 ms, then fades to black: missing is never white.
 */
internal class ScreenLightFilter(val count: Int = ScreenLight.ZONES) {
    val zones = FloatArray(count * 3)
    val left = FloatArray(3)
    val right = FloatArray(3)
    private val lastValid = LongArray(count) { Long.MIN_VALUE }
    private var lastCutAt = Long.MIN_VALUE
    var started = false
        private set

    fun step(s: ScreenSample, nowMs: Long, dtMs: Float) {
        val snap = !started || (s.cut && s.atMs != lastCutAt)
        if (s.cut) lastCutAt = s.atMs
        val goal = FloatArray(3)
        for (i in 0 until count) {
            val src = if (s.count == count) i else ((i + 0.5f) / count * s.count).toInt().coerceIn(0, s.count - 1)
            val at = i * 3
            val gr = s.zones[src * 3]
            if (!gr.isNaN()) {
                lastValid[i] = nowMs
                goal[0] = gr; goal[1] = s.zones[src * 3 + 1]; goal[2] = s.zones[src * 3 + 2]
            } else if (lastValid[i] != Long.MIN_VALUE && nowMs - lastValid[i] < 120L) {
                goal[0] = zones[at]; goal[1] = zones[at + 1]; goal[2] = zones[at + 2]
            } else {
                goal[0] = 0f; goal[1] = 0f; goal[2] = 0f
            }
            ease(zones, at, goal, snap, dtMs)
        }
        ease(left, 0, s.left, snap, dtMs)
        ease(right, 0, s.right, snap, dtMs)
        started = true
    }

    private fun ease(cur: FloatArray, at: Int, goal: FloatArray, snap: Boolean, dtMs: Float) {
        if (snap) { cur[at] = goal[0]; cur[at + 1] = goal[1]; cur[at + 2] = goal[2]; return }
        val rising = ScreenLight.luma(goal[0], goal[1], goal[2]) > ScreenLight.luma(cur[at], cur[at + 1], cur[at + 2])
        val a = 1f - exp(-dtMs.coerceIn(0f, 200f) / if (rising) 120f else 320f)
        for (c in 0 until 3) cur[at + c] += (goal[c] - cur[at + c]) * a
    }

    /** Adjacent zones averaged in linear light (16 -> 8 for the remote). */
    fun pairs(): FloatArray {
        val n = count / 2
        return FloatArray(n * 3) { j -> (zones[(j / 3) * 6 + j % 3] + zones[(j / 3) * 6 + 3 + j % 3]) / 2f }
    }
}

/** A linear colour as a display colour (sRGB), only at the drawing boundary. */
internal fun linearToColor(r: Float, g: Float, b: Float, alpha: Float = 1f): androidx.compose.ui.graphics.Color =
    androidx.compose.ui.graphics.Color(
        LinearColor.toSrgb(r) / 255f, LinearColor.toSrgb(g) / 255f, LinearColor.toSrgb(b) / 255f, alpha.coerceIn(0f, 1f),
    )

/** What the debug strip and the light log show (Light test strip, under More). */
internal object ScreenLightDebug {
    @Volatile var on = false
    private val log = ArrayDeque<String>()

    fun record(s: ScreenSample) {
        if (!on) return
        val line = buildString {
            append(s.atMs).append(" ").append(s.source).append(" ").append("%.1f ms".format(s.frameMs))
            if (s.cut) append(" cut")
            for (i in 0 until s.count) {
                val r = s.zones[i * 3]; val g = s.zones[i * 3 + 1]; val b = s.zones[i * 3 + 2]
                if (r.isNaN()) { append(" | --"); continue }
                append(" | #%02X%02X%02X".format(LinearColor.toSrgb(r).toInt(), LinearColor.toSrgb(g).toInt(), LinearColor.toSrgb(b).toInt()))
                append(" Y%.3f c%d".format(ScreenLight.luma(r, g, b), (s.coverage[i] * 100).toInt()))
            }
        }
        synchronized(log) {
            log.addLast(line)
            while (log.size > 250) log.removeFirst()
        }
    }

    fun text(): String = synchronized(log) { log.joinToString("\n") }
}
