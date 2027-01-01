package com.nuvio.tv.thor.theater

import androidx.compose.ui.graphics.Color
import com.nuvio.tv.thor.ds.ScreenLit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The real path from the shared screen light to the room's light (filmLightOf), for the pictures that went wrong. */
class FilmLightTest {
    private fun of(edge: List<Long>, left: Long, right: Long, dim: Float = 1f): FilmLight {
        // Each of the given colours over its share of the 16 zones.
        val zones = List(16) { i -> edge[i * edge.size / 16].toInt() }
        return filmLightOf(ScreenLit.of(zones, left.toInt(), right.toInt()), dim)
    }

    @Test fun blackIsDark() {
        val l = of(List(8) { 0xFF000000 }, 0xFF000000, 0xFF000000)
        assertEquals(0f, l.k, 0f)
        assertTrue("no colour from black: ${l.edge.first()}", l.edge.all { it.red + it.green + it.blue < 0.01f })
    }

    @Test fun whiteIsStrongButCappedAndPale() {
        val l = of(List(8) { 0xFFFFFFFF }, 0xFFFFFFFF, 0xFFFFFFFF)
        assertTrue("capped at 0.9, was ${l.k}", l.k <= 0.9f)
        assertTrue(l.k > 0.8f)
        assertTrue("white is a pale scene: ${l.pale}", l.pale > 0.95f)
    }

    @Test fun paleSkyKeepsItsBlueWithoutPushingIt() {
        val sky = 0xFFD8E6F7
        val l = of(List(8) { sky }, sky, sky)
        assertTrue("more blue than red: ${l.a}", l.a.blue > l.a.red)
        // Natural: the hue as the picture has it (normalised so its brightest channel is full), not pushed further.
        val ratio = (0xD8 / 255f) / (0xF7 / 255f)
        assertTrue("red/blue ${l.a.red / l.a.blue} close to the picture's $ratio", kotlin.math.abs(l.a.red / l.a.blue - ratio) < 0.04f)
    }

    @Test fun leftStaysLeft() {
        val red = 0xFFE02020; val blue = 0xFF2040E0
        val l = of(List(4) { red } + List(4) { blue }, red, blue)
        assertTrue(l.edge.first().red > l.edge.first().blue)
        assertTrue(l.edge.last().blue > l.edge.last().red)
    }

    @Test fun blackBesideOrangeCastsNothing() {
        val l = of(List(4) { 0xFF000000 } + List(4) { 0xFFFF8A20 }, 0xFF000000, 0xFFFF8A20)
        assertTrue("black zone stays black: ${l.edge.first()}", l.edge.first().let { it.red + it.green + it.blue } < 0.01f)
        assertTrue(l.edge.last().red > 0.9f)
    }

    @Test fun lightsDownIsLessThanHalf() {
        val c = List(8) { 0xFFC08040 }
        val up = of(c, 0xFFC08040, 0xFFC08040)
        val down = of(c, 0xFFC08040, 0xFFC08040, dim = 0.45f)
        assertEquals(up.k * 0.45f, down.k, 0.001f)
    }

    @Test fun darkScenesFadeInSmoothly() {
        // 0.5% to 2.5% luminance: no step from nothing to full.
        val ks = listOf(0xFF0A0A0A, 0xFF101010, 0xFF181818, 0xFF202020, 0xFF2C2C2C).map { g -> of(List(8) { g }, g, g).k }
        assertEquals(0f, ks.first(), 0.01f)
        for (i in 1 until ks.size) assertTrue("rising: $ks", ks[i] >= ks[i - 1])
        assertTrue("no jump: $ks", ks.zipWithNext().all { (a, b) -> b - a < 0.2f })
    }

    @Test fun nothingReadIsTheWarmRoom() {
        assertEquals(FilmLight.DEFAULT.a, filmLightOf(null, 1f).a)
        assertTrue(Color.Black != filmLightOf(null, 1f).a)
    }
}
