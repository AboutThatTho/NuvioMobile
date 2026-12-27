package com.nuvio.tv.livetv.lists

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListChannelTimelineTest {
    private val minute = 60_000L
    private fun slot(id: String, from: Long, to: Long) = ListSlot("i$id", "series", id, 1, 1, id, null, null, from * minute, to * minute)
    private val slots = listOf(slot("a", 0, 40), slot("b", 40, 80), slot("c", 80, 120))
    private fun List<ListSlot>.times() = map { Triple(it.videoId, it.startMs / minute, it.endMs / minute) }

    @Test
    fun `the real length moves what follows`() {
        val moved = ListChannelTimeline.resized(slots, slots[1], 45 * minute, 50 * minute)!!
        assertEquals(listOf(Triple("a", 0L, 40L), Triple("b", 40L, 85L), Triple("c", 85L, 125L)), moved.times())
        assertNull(ListChannelTimeline.resized(slots, slots[1], 40 * minute + 30_000, 50 * minute))
    }

    @Test
    fun `an early end moves the next programme up, also after another TV shifted it`() {
        val shifted = slots.map { it.copy(startMs = it.startMs + minute, endMs = it.endMs + minute) }
        val done = ListChannelTimeline.finished(shifted, slots[1], 78 * minute)!!
        assertEquals(listOf(Triple("a", 1L, 41L), Triple("b", 41L, 78L), Triple("c", 78L, 118L)), done.times())
        assertNull(ListChannelTimeline.finished(slots, slots[0], 78 * minute))
    }

    @Test
    fun `a title being downloaded follows the one that took its place, one nobody has is left out`() {
        val now = 10 * minute
        assertEquals(
            listOf(Triple("c", 10L, 50L), Triple("b", 50L, 90L)),
            ListChannelTimeline.movedUp(slots, 0, 2, now) { it.videoId == "b" }.times(),
        )
        assertEquals(
            listOf(Triple("a", 0L, 40L), Triple("c", 50L, 90L)),
            ListChannelTimeline.movedUp(slots, 1, 2, 50 * minute) { false }.times(),
        )
    }

    @Test
    fun `a clip of a minute is not the programme`() {
        assertTrue(ListChannelTimeline.isStandIn(30_000, slots[0]))
        assertFalse(ListChannelTimeline.isStandIn(38 * minute, slots[0]))
        assertFalse(ListChannelTimeline.isStandIn(2 * minute, slot("short", 0, 5)))
        assertFalse(ListChannelTimeline.isStandIn(0, slots[0]))
    }
}
