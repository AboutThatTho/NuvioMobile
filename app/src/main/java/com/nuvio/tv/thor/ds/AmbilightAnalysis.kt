package com.nuvio.tv.thor.ds

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The picture, read the way a good ambilight reads it:
 *  - colour that wins, not colour that averages (a red car on a grey street reads red);
 *  - subtitles and still logos don't count (white text would wash every light out);
 *  - scene cuts are found, so the lights can jump with the picture instead of fading after it.
 */
internal object AmbilightAnalysis {
    private const val HUE_BINS = 12

    /** One frame, worked out once and shared by every light spot. */
    class Frame(
        val columns: Int,
        val rows: Int,
        val r: FloatArray, val g: FloatArray, val b: FloatArray, // linear light
        val bin: IntArray, // hue bin, or -1 for greys / near-black
        val chroma: FloatArray,
        val mask: FloatArray, // how much each cell counts (subtitles, logos count less)
        val cut: Float, // how different from the last frame (0–255)
        val motion: Float,
    )

    private var lastLuma: FloatArray? = null
    private var stillness: FloatArray? = null
    private var seen = 0

    fun read(pixels: IntArray, width: Int, top: Int, left: Int, columns: Int, rows: Int): Frame {
        val n = columns * rows
        val r = FloatArray(n)
        val g = FloatArray(n)
        val b = FloatArray(n)
        val bin = IntArray(n)
        val chroma = FloatArray(n)
        val mask = FloatArray(n) { 1f }
        val luma = FloatArray(n)
        val hsv = FloatArray(3)
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val i = row * columns + column
                val pixel = pixels[(top + row) * width + left + column]
                val pr = Color.red(pixel)
                val pg = Color.green(pixel)
                val pb = Color.blue(pixel)
                r[i] = LinearColor.toLinear[pr]
                g[i] = LinearColor.toLinear[pg]
                b[i] = LinearColor.toLinear[pb]
                luma[i] = 0.299f * pr + 0.587f * pg + 0.114f * pb
                Color.RGBToHSV(pr, pg, pb, hsv)
                chroma[i] = hsv[1] * hsv[2]
                bin[i] = if (hsv[1] < 0.22f || hsv[2] < 0.1f) -1 else ((hsv[0] / 360f) * HUE_BINS).toInt().coerceIn(0, HUE_BINS - 1)
                // Subtitles: bright, colourless, in the lower part of the picture.
                if (row >= rows * 0.7f && hsv[1] < 0.18f && hsv[2] > 0.82f) mask[i] = 0.08f
            }
        }

        // Scene change and motion: how far the brightness moved since the last frame.
        val previous = lastLuma?.takeIf { it.size == n }
        var change = 0f
        if (previous != null) for (i in 0 until n) change += abs(luma[i] - previous[i])
        change = if (previous != null) change / n else 0f

        // Logos: bright cells in the corners that never change over a few seconds.
        val still = stillness?.takeIf { it.size == n } ?: FloatArray(n) { 255f }.also { seen = 0 }
        if (previous != null) {
            for (i in 0 until n) still[i] = still[i] * 0.97f + abs(luma[i] - previous[i]) * 0.03f
        }
        seen++
        if (seen > 60 && change < 40f) {
            for (row in 0 until rows) for (column in 0 until columns) {
                val corner = (row < rows / 4 || row >= rows * 3 / 4) && (column < columns / 4 || column >= columns * 3 / 4)
                val i = row * columns + column
                if (corner && still[i] < 1.2f && luma[i] > 120f) mask[i] = min(mask[i], 0.12f)
            }
        }
        // After a cut, logo memory starts over (a different shot).
        if (change > 45f) for (i in 0 until n) still[i] = max(still[i], 20f)
        stillness = still
        lastLuma = luma
        return Frame(columns, rows, r, g, b, bin, chroma, mask, cut = change, motion = change)
    }

    /**
     * One light spot's colour (sRGB 0–255): the weighted average, or with [vivid] the colour that
     * dominates the area (when one does), blended in.
     */
    fun spot(frame: Frame, weights: FloatArray, vivid: Boolean, out: FloatArray, at: Int) {
        var total = 0f
        var r = 0f
        var g = 0f
        var b = 0f
        val binWeight = FloatArray(HUE_BINS)
        val binR = FloatArray(HUE_BINS)
        val binG = FloatArray(HUE_BINS)
        val binB = FloatArray(HUE_BINS)
        for (i in weights.indices) {
            val w = weights[i] * frame.mask[i]
            if (w <= 0f) continue
            total += w
            r += w * frame.r[i]
            g += w * frame.g[i]
            b += w * frame.b[i]
            val k = frame.bin[i]
            if (k >= 0) {
                // Strong colours count for more: they're what the eye picks out.
                val cw = w * (0.4f + frame.chroma[i])
                binWeight[k] += cw
                binR[k] += cw * frame.r[i]
                binG[k] += cw * frame.g[i]
                binB[k] += cw * frame.b[i]
            }
        }
        if (total <= 0f) {
            out[at] = 0f; out[at + 1] = 0f; out[at + 2] = 0f
            return
        }
        r /= total; g /= total; b /= total
        if (vivid) {
            // The winning hue, with its neighbours (a hue split across two bins still wins).
            var best = -1
            var bestWeight = 0f
            for (k in 0 until HUE_BINS) {
                val wk = binWeight[k] + 0.5f * (binWeight[(k + 1) % HUE_BINS] + binWeight[(k + HUE_BINS - 1) % HUE_BINS])
                if (wk > bestWeight) {
                    bestWeight = wk
                    best = k
                }
            }
            val share = if (best >= 0) binWeight[best] / total else 0f
            if (best >= 0 && share > 0.12f && binWeight[best] > 0f) {
                val mix = (0.45f + share).coerceAtMost(0.8f)
                val dr = binR[best] / binWeight[best]
                val dg = binG[best] / binWeight[best]
                val db = binB[best] / binWeight[best]
                // Keep the area's brightness; take the winning colour's hue.
                r = r * (1 - mix) + dr * mix
                g = g * (1 - mix) + dg * mix
                b = b * (1 - mix) + db * mix
            }
        }
        out[at] = LinearColor.toSrgb(r)
        out[at + 1] = LinearColor.toSrgb(g)
        out[at + 2] = LinearColor.toSrgb(b)
    }

    /**
     * Ambient mode: the strip of picture along the bottom, under where the bottom screen sits,
     * mirrored so it carries on downward from the picture's edge. Tiny: it's shown blurred.
     */
    fun ambientStrip(pixels: IntArray, width: Int, top: Int, left: Int, columns: Int, rows: Int): Bitmap {
        // The whole width of the picture (black bars already cut away): the light's left and right are the picture's.
        val from = left
        val to = left + columns.coerceAtLeast(1)
        val stripWidth = to - from
        val stripRows = (rows * 0.5f).toInt().coerceAtLeast(2)
        val out = IntArray(stripWidth * stripRows)
        for (y in 0 until stripRows) {
            // Row 0 of the strip is the picture's last row: the mirror line.
            val sourceRow = top + rows - 1 - y
            for (x in 0 until stripWidth) out[y * stripWidth + x] = pixels[sourceRow * width + from + x]
        }
        return Bitmap.createBitmap(out, stripWidth, stripRows, Bitmap.Config.ARGB_8888)
    }

    fun reset() {
        lastLuma = null
        stillness = null
        seen = 0
    }
}
