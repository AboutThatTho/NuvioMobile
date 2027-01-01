package com.nuvio.tv.thor.theater

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.nuvio.tv.thor.ds.AmbiColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The real path from Ambilight's colours to the room's light (filmLightOf), for the pictures that went wrong. */
class FilmLightTest {
    private fun of(edge: List<Long>, left: Long, right: Long, lightsUp: Boolean = true) =
        filmLightOf(AmbiColors(edge.map { it.toInt() }, left.toInt(), right.toInt()), lightsUp)

    @Test fun blackIsDark() {
        val l = of(List(8) { 0xFF000000 }, 0xFF000000, 0xFF000000)
        assertEquals(0f, l.k, 0f)
    }

    @Test fun whiteIsStrongButCapped() {
        val l = of(List(8) { 0xFFFFFFFF }, 0xFFFFFFFF, 0xFFFFFFFF)
        assertTrue("capped at 0.9, was ${l.k}", l.k <= 0.9f)
        assertTrue(l.k > 0.8f)
    }

    @Test fun paleSkyKeepsItsBlue() {
        // Roger Rabbit's sky: nearly white with a little blue.
        val sky = 0xFFD8E6F7
        val l = of(List(8) { sky }, sky, sky)
        assertTrue("more blue than red: ${l.a}", l.a.blue - l.a.red > (0xF7 - 0xD8) / 255f) // richer than the picture
        assertTrue(l.k <= 0.9f)
    }

    @Test fun leftStaysLeft() {
        val red = 0xFFE02020; val blue = 0xFF2040E0
        val l = of(List(4) { red } + List(4) { blue }, red, blue)
        assertTrue(l.edge.first().red > l.edge.first().blue)
        assertTrue(l.edge.last().blue > l.edge.last().red)
    }

    @Test fun lightsDownIsLessThanHalf() {
        val c = List(8) { 0xFFC08040 }
        val up = of(c, 0xFFC08040, 0xFFC08040)
        val down = of(c, 0xFFC08040, 0xFFC08040, lightsUp = false)
        assertEquals(up.k * 0.45f, down.k, 0.001f)
    }

    @Test fun dimButNotDarkStillLights() {
        val grey = 0xFF303030
        val l = of(List(8) { grey }, grey, grey)
        assertTrue(Color(grey.toInt()).luminance() > 0.02f)
        assertTrue(l.k > 0f)
    }
}
