package com.nuvio.tv.thor.theater

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.nuvio.tv.thor.ds.LinearColor
import kotlin.math.exp
import kotlin.math.max

/**
 * The film's light across the room, as one smooth field: the screen is above the top edge, each stretch of the
 * picture's bottom edge shines down in its own colour and spreads out as it travels, so neighbouring colours blend
 * (no streaks), and everything gets darker the farther it is from the screen. When the bright part of the picture moves,
 * the light in the room moves with it. Linear light; nothing lit is pure black (the OLED is off there).
 *
 * u: 0 (left) to 1 (right) across the room; v: 0 at the top (by the screen) to 1 at the bottom.
 */
class LightField private constructor(
    private val zones: FloatArray, private val n: Int, private val strength: Float,
) {
    /** The light at ([u], [v]), linear RGB into [out]. */
    fun at(u: Float, v: Float, out: FloatArray = FloatArray(3)): FloatArray {
        out[0] = 0f; out[1] = 0f; out[2] = 0f
        if (strength <= 0f || n == 0) return out
        val vv = v.coerceIn(0f, 1.2f)
        // Narrow right under the screen, wide by the time it reaches the front rows.
        val sigma = 0.07f + 0.34f * vv
        var total = 0f
        for (i in 0 until n) {
            val d = u - (i + 0.5f) / n
            val w = exp(-(d * d) / (2f * sigma * sigma))
            total += w
            out[0] += zones[i * 3] * w; out[1] += zones[i * 3 + 1] * w; out[2] += zones[i * 3 + 2] * w
        }
        // Falling off with distance from the screen: a quarter by halfway down, about 5% (black on the OLED) at the
        // bottom of the display.
        val fall = strength * 1.25f * exp(-3f * vv)
        val k = if (total > 1e-6f) fall / total else 0f
        out[0] *= k; out[1] *= k; out[2] *= k
        return out
    }

    /** How bright the light is at ([u], [v]), 0–1 (relative luminance). */
    fun luminance(u: Float, v: Float): Float {
        val c = at(u, v)
        return 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]
    }

    /** The colour of the light at ([u], [v]) at full strength (for rims): brightest channel 1. */
    fun hue(u: Float, v: Float): Color {
        val c = at(u, v)
        val top = max(c[0], max(c[1], c[2]))
        if (top < 1e-5f) return Color.Black
        return Color(LinearColor.toSrgb(c[0] / top) / 255f, LinearColor.toSrgb(c[1] / top) / 255f, LinearColor.toSrgb(c[2] / top) / 255f)
    }

    companion object {
        fun of(l: FilmLight): LightField {
            val edge = l.edge.ifEmpty { listOf(l.b, l.a, l.a, l.a, l.b) }
            val z = FloatArray(edge.size * 3)
            edge.forEachIndexed { i, c ->
                z[i * 3] = lin(c.red); z[i * 3 + 1] = lin(c.green); z[i * 3 + 2] = lin(c.blue)
            }
            // A bright, nearly neutral picture lights the room less, so it doesn't turn grey.
            return LightField(z, edge.size, (l.k * 1.15f * (1f - 0.35f * l.pale)).coerceIn(0f, 1.1f))
        }

        /** From the screen light's colours as they are (brightness included), for Glow and the remote. */
        fun ofEdge(edge: List<Color>, strength: Float): LightField {
            val z = FloatArray(edge.size * 3)
            edge.forEachIndexed { i, c -> z[i * 3] = lin(c.red); z[i * 3 + 1] = lin(c.green); z[i * 3 + 2] = lin(c.blue) }
            return LightField(z, edge.size, strength.coerceIn(0f, 1.2f))
        }

        private fun lin(v: Float) = LinearColor.toLinear[(v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()]
    }
}

private const val FIELD_W = 32
private const val FIELD_H = 24
private var fieldImage: ImageBitmap? = null
private val fieldPixels = IntArray(FIELD_W * FIELD_H)
private val fieldPoint = FloatArray(3)

/**
 * The field as a small picture (32 x 24) stretched smoothly over [width] x [height]: multiplied over a room to light
 * it, or added (Screen) as light on its own. Drawing only (main thread).
 */
fun DrawScope.drawLightField(field: LightField, width: Float, height: Float, blendMode: BlendMode, alpha: Float = 1f) {
    if (width < 1f || height < 1f || alpha <= 0f) return
    val bmp = fieldImage ?: ImageBitmap(FIELD_W, FIELD_H).also { fieldImage = it }
    for (y in 0 until FIELD_H) for (x in 0 until FIELD_W) {
        val c = field.at((x + 0.5f) / FIELD_W, (y + 0.5f) / FIELD_H, fieldPoint)
        fun ch(v: Float) = LinearColor.toSrgb(v.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        fieldPixels[y * FIELD_W + x] = (0xFF shl 24) or (ch(c[0]) shl 16) or (ch(c[1]) shl 8) or ch(c[2])
    }
    bmp.asAndroidBitmap().setPixels(fieldPixels, 0, FIELD_W, 0, 0, FIELD_W, FIELD_H)
    drawImage(
        bmp, IntOffset.Zero, IntSize(FIELD_W, FIELD_H), IntOffset.Zero, IntSize(width.toInt(), height.toInt()),
        alpha = alpha.coerceIn(0f, 1f), blendMode = blendMode, filterQuality = FilterQuality.Low,
    )
}
