package com.nuvio.tv.thor.ds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

/**
 * ChatGPT's thor.20 fixtures (page 4) on the shared screen-light sample: synthetic 64 x 36 frames as Ambilight's
 * analysis sees them (linear, with its subtitle mask), through ScreenLight.zones and ScreenLightFilter.
 */
class ScreenLightTest {
    private val w = 64
    private val h = 36

    private class Frame(val r: FloatArray, val g: FloatArray, val b: FloatArray, val mask: FloatArray)

    /** A frame whose colour at each pixel is [color] (sRGB int); [mask] as AmbilightAnalysis would set it. */
    private fun frame(color: (x: Int, y: Int) -> Int, mask: (x: Int, y: Int) -> Float = { _, _ -> 1f }): Frame {
        val n = w * h
        val f = Frame(FloatArray(n), FloatArray(n), FloatArray(n), FloatArray(n))
        for (y in 0 until h) for (x in 0 until w) {
            val c = color(x, y); val i = y * w + x
            f.r[i] = LinearColor.toLinear[(c shr 16) and 0xFF]
            f.g[i] = LinearColor.toLinear[(c shr 8) and 0xFF]
            f.b[i] = LinearColor.toLinear[c and 0xFF]
            f.mask[i] = mask(x, y)
        }
        return f
    }

    private fun zonesOf(f: Frame) = ScreenLight.zones(f.r, f.g, f.b, f.mask, w, h)
    private fun code(v: Float) = LinearColor.toSrgb(v)
    private fun ch(c: Int, shift: Int) = ((c shr shift) and 0xFF).toFloat()

    @Test fun uniformPatchesWithinTwoCodes() {
        listOf(0xFF0000, 0x00FF00, 0x0000FF, 0xFF8A20, 0x2040E0, 0x8A2BE2, 0x123456, 0xC0C0C0).forEach { c ->
            val z = zonesOf(frame({ _, _ -> c }))
            for (i in 0 until ScreenLight.ZONES) {
                assertEquals("R of #%06X".format(c), ch(c, 16), code(z[i * 3]), 2f)
                assertEquals("G of #%06X".format(c), ch(c, 8), code(z[i * 3 + 1]), 2f)
                assertEquals("B of #%06X".format(c), ch(c, 0), code(z[i * 3 + 2]), 2f)
            }
        }
    }

    @Test fun greysStayGrey() {
        listOf(16, 64, 128, 235).forEach { v ->
            val c = (v shl 16) or (v shl 8) or v
            val z = zonesOf(frame({ _, _ -> c }))
            for (i in 0 until ScreenLight.ZONES) {
                val rgb = floatArrayOf(code(z[i * 3]), code(z[i * 3 + 1]), code(z[i * 3 + 2]))
                assertTrue("grey $v spread ${rgb.toList()}", rgb.max() - rgb.min() <= 2f)
                assertEquals(v.toFloat(), rgb[0], 2f)
            }
        }
    }

    @Test fun halfBlackHalfWhiteIsLightNotCodes() {
        // Each zone 4 columns wide: two black, two white. Equal weight in linear light gives sRGB 188, not 128.
        val z = zonesOf(frame({ x, _ -> if (x % 4 < 2) 0x000000 else 0xFFFFFF }))
        for (i in 0 until ScreenLight.ZONES) assertEquals(188f, code(z[i * 3 + 1]), 2f)
    }

    @Test fun redLeftBlueRightStayOnTheirSides() {
        val z = zonesOf(frame({ x, _ -> if (x < w / 2) 0xE02020 else 0x2040E0 }))
        assertTrue(z[0] > z[2]) // first zone red
        val last = (ScreenLight.ZONES - 1) * 3
        assertTrue(z[last + 2] > z[last]) // last zone blue
    }

    @Test fun blackBesideOrangeGivesABlackZone() {
        val z = zonesOf(frame({ x, _ -> if (x < w / 2) 0x000000 else 0xFF8A20 }))
        assertEquals(0f, z[0] + z[1] + z[2], 0.0005f)
    }

    @Test fun whiteSubtitlesOnNavyLeaveNavy() {
        val navy = 0x101C5A
        val clean = zonesOf(frame({ _, _ -> navy }))
        // Subtitles across the middle of the bottom rows: bright, colourless, masked to 0.08 by the analysis.
        val sub = { x: Int, y: Int -> y >= h - 3 && x in 12 until 52 && (x + y) % 3 != 0 }
        val z = zonesOf(frame({ x, y -> if (sub(x, y)) 0xFFFFFF else navy }, { x, y -> if (sub(x, y)) 0.08f else 1f }))
        for (i in 0 until z.size) assertEquals("channel $i", code(clean[i]), code(z[i]), 5f)
    }

    @Test fun narrowPictureResamplesZoneCentres() {
        val n = 8
        val r = FloatArray(n * 3) { if (it % n < n / 2) 1f else 0f }
        val g = FloatArray(n * 3); val b = FloatArray(n * 3) { if (it % n >= n / 2) 1f else 0f }
        val z = ScreenLight.zones(r, g, b, FloatArray(n * 3) { 1f }, n, 3)
        assertTrue(z[0] > z[2]); assertTrue(z[15 * 3 + 2] > z[15 * 3])
    }

    @Test fun allMaskedIsMissingNotWhite() {
        val f = frame({ _, _ -> 0xFFFFFF }, { _, _ -> 0f })
        val z = zonesOf(f)
        assertTrue(z[0].isNaN())
        val filter = ScreenLightFilter()
        val lit = zonesOf(frame({ _, _ -> 0x808080 }))
        filter.step(sample(lit, 0), 0, 16f)
        val held = filter.zones[0]
        filter.step(sample(z, 40), 60, 16f)
        assertEquals("held for 120 ms", held, filter.zones[0], 1e-6f)
        var t = 60L
        repeat(200) { t += 16; filter.step(sample(z, t), t, 16f) }
        assertTrue("then faded toward black, never white: ${filter.zones[0]}", filter.zones[0] < 0.01f)
    }

    private fun sample(z: FloatArray, at: Long, cut: Boolean = false) =
        ScreenSample(z, FloatArray(ScreenLight.ZONES) { 1f }, floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 0f, 0f), at, cut)

    @Test fun cutsJumpAfterTwoConsistentSamples() {
        val gate = ScreenCutGate()
        val red = zonesOf(frame({ _, _ -> 0xE02020 }))
        val blue = zonesOf(frame({ _, _ -> 0x2040E0 }))
        val filter = ScreenLightFilter()
        filter.step(sample(red, 0, gate.check(red, 0f)), 0, 16f)
        // A one-frame flash is not a cut.
        assertFalse(gate.check(blue, 80f))
        assertFalse(gate.check(red, 80f))
        // A real cut: blue twice.
        assertFalse(gate.check(blue, 80f))
        val cut = gate.check(blue, 2f)
        assertTrue(cut)
        filter.step(sample(blue, 80, cut), 80, 16f)
        assertEquals("no stale red after the cut", blue[0], filter.zones[0], 1e-6f)
    }

    @Test fun slowFadeDoesNotPulse() {
        val filter = ScreenLightFilter()
        var t = 0L
        val ys = mutableListOf<Float>()
        for (step in 0..120) {
            val v = (235 - step * 2).coerceAtLeast(0) // fading out over about 5 s
            val c = (v shl 16) or (v shl 8) or v
            t += 40
            filter.step(sample(zonesOf(frame({ _, _ -> c })), t), t, 40f)
            ys += ScreenLight.luma(filter.zones[0], filter.zones[1], filter.zones[2])
        }
        assertTrue("monotonic fade", ys.zipWithNext().all { (a, b) -> b <= a + 1e-6f })
    }

    @Test fun oneGainForAllChannels() {
        // Orange fading to black keeps its hue on the way down (no channel racing ahead).
        val filter = ScreenLightFilter()
        val orange = zonesOf(frame({ _, _ -> 0xFF8A20 }))
        val black = zonesOf(frame({ _, _ -> 0x000000 }))
        filter.step(sample(orange, 0), 0, 16f)
        val ratio = orange[1] / orange[0]
        var t = 0L
        repeat(10) { t += 16; filter.step(sample(black, t), t, 16f) }
        assertEquals(ratio, filter.zones[1] / filter.zones[0], 1e-4f)
    }

    @Test fun vividOnlyPushesColour() {
        val grey = floatArrayOf(0.4f, 0.4f, 0.4f)
        ScreenLight.vivid(grey)
        assertEquals(0.4f, grey[0], 1e-6f); assertEquals(0.4f, grey[2], 1e-6f)
        val c = floatArrayOf(0.6f, 0.2f, 0.1f)
        val y = ScreenLight.luma(c[0], c[1], c[2])
        ScreenLight.vivid(c)
        assertTrue(c[0] > 0.6f && c[2] < 0.1f)
        assertEquals(y, ScreenLight.luma(c[0], c[1], c[2]), 0.02f)
        assertTrue(max(c[0], max(c[1], c[2])) <= 1f && min(c[0], min(c[1], c[2])) >= 0f)
    }
}
