package com.nuvio.tv.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkLogosTest {
    private fun logo(vararg colours: Pair<Long, Int>) = colours.flatMap { (c, n) -> List(n) { c.toInt() } }.toIntArray()

    @Test fun `a black or navy logo is too dark for the page`() {
        assertTrue(DarkLogos.tooDark(logo(0xFF000000 to 100, 0x00FFFFFFL to 900)))
        assertTrue(DarkLogos.tooDark(logo(0xFF101C4A to 100)))
        assertTrue(DarkLogos.tooDark(logo(0xFF111111 to 97, 0xFFFFFFFF to 3)))
    }

    @Test fun `a white, red or blue one is not, nor a black one with light letters`() {
        assertFalse(DarkLogos.tooDark(logo(0xFFFFFFFF to 100)))
        assertFalse(DarkLogos.tooDark(logo(0xFFE50914 to 100)))
        assertFalse(DarkLogos.tooDark(logo(0xFF2255DD to 100)))
        assertFalse(DarkLogos.tooDark(logo(0xFF000000 to 80, 0xFFFFFFFF to 20)))
    }

    @Test fun `a picture with nothing drawn on it says nothing`() = assertFalse(DarkLogos.tooDark(logo(0x00000000L to 50)))
}
