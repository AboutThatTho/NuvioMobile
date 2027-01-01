package com.nuvio.tv.thor.theater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The room's idle scheduler on a fixed clock: how many big gestures at once, priorities, departures. */
class TheaterIdleTest {
    private val look = TheaterLook(0, 0, 0, 0, 0)
    private fun crowd(n: Int) = (0 until n).map { Guest("m$it", "G$it", look, TheaterScene.seatFor(it), me = it == 0) }

    /** The most big gestures (arms moving) seen at once over [minutes] of simulated time. */
    private fun peak(mode: IdleMotion, guests: List<Guest>, minutes: Int = 30): Int {
        val idle = RoomIdle(42L, mode)
        var peak = 0
        var t = 1_000L
        while (t < minutes * 60_000L) {
            idle.update(guests, t)
            val busy = guests.count { g -> idle.pose(g, t, reacting = false).let { it.side != 0 || it.both > 0f } }
            peak = maxOf(peak, busy)
            t += 100L
        }
        return peak
    }

    @Test fun subtleOneAtATime() = assertEquals(1, peak(IdleMotion.Subtle, crowd(15)))
    @Test fun expressiveTwoAtATime() = assertEquals(2, peak(IdleMotion.Expressive, crowd(15)))
    @Test fun offIsStill() = assertEquals(0, peak(IdleMotion.Off, crowd(15), minutes = 10))

    @Test fun breathingIsSmallAndIndividual() {
        val idle = RoomIdle(1L)
        val g = crowd(2)
        idle.update(g, 0L)
        val a = (0L until 6_000L step 50L).map { idle.pose(g[0], it, false).dy }
        val b = (0L until 6_000L step 50L).map { idle.pose(g[1], it, false).dy }
        assertTrue(a.all { kotlin.math.abs(it) <= 1.5f + 1e-4f })
        assertTrue("each breathes on their own rhythm", a != b)
    }

    @Test fun reactionsWin() {
        val idle = RoomIdle(1L)
        val g = crowd(1)
        idle.update(g, 0L)
        idle.force("m0", "eat", 100L, -1)
        assertTrue(idle.pose(g[0], 500L, reacting = false).side != 0)
        assertEquals(0, idle.pose(g[0], 500L, reacting = true).side)
    }

    @Test fun leavingCancels() {
        val idle = RoomIdle(1L)
        val g = crowd(2)
        idle.update(g, 0L)
        idle.force("m1", "stretch", 100L)
        idle.update(g.take(1), 200L)
        idle.update(g, 300L) // back: a fresh start, nothing queued from before
        assertEquals(0f, idle.pose(g[1], 400L, false).both, 0f)
    }

    @Test fun awayNodsOffAfter90s() {
        val idle = RoomIdle(1L)
        val g = crowd(1).map { it.copy(status = GuestStatus.Away) }
        idle.update(g, 0L)
        assertTrue(idle.pose(g[0], 60_000L, false).dy < 2f)
        assertTrue(idle.pose(g[0], 93_000L, false).dy > 6f)
    }
}
