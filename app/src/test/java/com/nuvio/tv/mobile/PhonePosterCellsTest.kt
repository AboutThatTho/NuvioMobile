package com.nuvio.tv.mobile

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class PhonePosterCellsTest {
    private fun cells(room: Int, card: Int) = with(PhonePosterCells(100.dp, card.dp)) { Density(1f).calculateCrossAxisCellSizes(room, 0) }

    /** Each poster stood at the start of a wider cell, so the last one ended 12 dp short of the page's margin. */
    @Test fun `posters keep the size they have on Home, three across on a phone`() {
        assertEquals(listOf(109, 109, 109), cells(room = 379, card = 109))
    }

    @Test fun `bigger posters shrink to stay three across`() {
        assertEquals(List(3) { 118 }, cells(room = 379, card = 140))
    }

    @Test fun `six across on a tablet`() {
        assertEquals(List(6) { 109 }, cells(room = 768, card = 109))
    }
}
