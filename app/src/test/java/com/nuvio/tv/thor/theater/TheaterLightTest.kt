package com.nuvio.tv.thor.theater

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The room's light field: black is black, it falls off, it blends, and it moves with the picture. */
class TheaterLightTest {
    private fun field(edge: List<Color>, k: Float = 0.8f) = LightField.of(FilmLight(Color.White, Color.White, k, edge))
    private val white = Color.White
    private val black = Color.Black

    @Test fun darkIsTrueBlack() {
        val f = field(List(16) { white }, k = 0f)
        assertEquals(0f, f.luminance(0.5f, 0.1f), 0f)
    }

    @Test fun fallsOffAwayFromTheScreen() {
        val f = field(List(16) { white })
        val ys = listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { f.luminance(0.5f, it) }
        assertTrue(ys.zipWithNext().all { (a, b) -> b < a })
        assertTrue("about a fifth at the bottom: $ys", ys.last() < ys.first() * 0.3f)
    }

    @Test fun movesWithThePicture() {
        val left = field(List(4) { white } + List(12) { black })
        val right = field(List(12) { black } + List(4) { white })
        assertTrue(left.luminance(0.15f, 0.3f) > left.luminance(0.85f, 0.3f) * 4f)
        assertTrue(right.luminance(0.85f, 0.3f) > right.luminance(0.15f, 0.3f) * 4f)
    }

    @Test fun neighboursBlendWithoutStreaks() {
        // Alternating red and blue stretches: no sharp bands across the room, a smooth mix.
        val f = field(List(16) { if (it % 2 == 0) Color.Red else Color.Blue })
        val row = (0..40).map { f.at(it / 40f, 0.4f) }
        assertTrue(row.zipWithNext().all { (a, b) -> kotlin.math.abs(a[0] - b[0]) < 0.02f && kotlin.math.abs(a[2] - b[2]) < 0.02f })
    }

    @Test fun flashIsNoticed() {
        val cues = FilmCues()
        val dim = FilmLight(Color.White, Color.White, 0.1f, List(16) { white })
        val bright = FilmLight(Color.White, Color.White, 0.9f, List(16) { white })
        var t = 0L
        repeat(100) { t += 16; cues.observe(dim, t) }
        repeat(10) { t += 16; cues.observe(bright, t) }
        assertTrue(cues.flashAt > 0L)
    }

    @Test fun darkStretchLeansIn() {
        val cues = FilmCues()
        val dark = FilmLight(Color.White, Color.White, 0.03f, List(16) { white })
        var t = 0L
        repeat(600) { t += 16; cues.observe(dark, t) } // about 10 s
        assertTrue(cues.leanIn > 0.9f)
    }
}
