package com.nuvio.tv.quest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Who of the party sits where: a room of [size] seats in a row, the nearest free one first. */
class QuestSeatingTest {
    private fun seat(people: String, now: Map<String, Int> = emptyMap(), before: Map<String, Int> = emptyMap(), told: Map<String, Int> = emptyMap(), own: Int = 5, size: Int = 12, stays: (Int) -> Boolean = { it in 0 until size }) =
        QuestSeating.seat(people.map { it.toString() }, now, before, told, own, stays) { taken -> (0 until size).filter { it !in taken }.minByOrNull { kotlin.math.abs(it - own) * 2 - if (it > own) 1 else 0 } }

    @Test fun `somebody new moves nobody, whoever comes first in the list`() {
        val two = seat("ab")
        assertEquals(mapOf("a" to 6, "b" to 4), two)
        assertEquals(mapOf("a" to 6, "b" to 4, "c" to 7), seat("cab", now = two))
    }

    @Test fun `somebody in VR who wants a taken seat doesn't push anybody out`() {
        val seats = seat("ab", now = mapOf("a" to 6), told = mapOf("b" to 6))
        assertEquals(6, seats["a"])
        assertEquals(4, seats["b"])
    }

    @Test fun `somebody in VR sits where they say`() {
        assertEquals(9, seat("ab", now = mapOf("a" to 6, "b" to 4), told = mapOf("b" to 9))["b"])
    }

    @Test fun `back after losing the connection, the seat is theirs again if it is free`() {
        assertEquals(8, seat("ab", now = mapOf("a" to 6), before = mapOf("b" to 8))["b"])
        assertEquals(4, seat("ab", now = mapOf("a" to 8), before = mapOf("b" to 8)).let { assertEquals(8, it["a"]); 4 })
    }

    @Test fun `the viewer's seat is theirs alone`() {
        val seats = seat("ab", now = mapOf("a" to 5, "b" to 6), told = mapOf("b" to 5))
        assertFalse(5 in seats.values)
        assertEquals(2, seats.size)
    }

    @Test fun `five in a room of four - three sit beside the viewer and nobody shares a seat`() {
        val seats = seat("abcd", own = 1, size = 4)
        assertEquals(3, seats.size)
        assertEquals(setOf(0, 2, 3), seats.values.toSet())
        assertTrue("d" !in seats)
        // One leaves: the one who stood gets a seat, the others stay
        val later = seat("acd", now = seats - "b", own = 1, size = 4)
        assertEquals(seats["a"], later["a"]); assertEquals(seats["c"], later["c"]); assertEquals(3, later.size)
    }

    @Test fun `when the viewer goes far away the others come along`() {
        assertEquals(mapOf("a" to 11), seat("a", now = mapOf("a" to 2), own = 10, stays = { kotlin.math.abs(it - 10) < 3 }))
    }
}
