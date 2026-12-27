package com.nuvio.tv.livetv.lists

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListChannelSharingTest {
    private val hour = 3_600_000L
    private val now = 100 * hour
    private fun slot(id: String, from: Long, to: Long) = ListSlot("i", "movie", id, null, null, id, "About $id", null, from, to)
    private fun schedule(since: Long, changed: Long = now, cursor: Int = 5, ends: Long = now + 10 * hour, source: String = "s", keeper: String = "tv1") =
        SharedSchedule(source, since, changed, keeper, cursor, listOf(slot("a", now - hour, ends)))

    @Test
    fun `it is the same after sending`() {
        val all = mapOf("one" to schedule(1), "two" to schedule(2, keeper = "tv2"))
        assertEquals(all, ListChannelSharing.parse(ListChannelSharing.write(all)))
        assertNull(ListChannelSharing.parse("not json"))
    }

    @Test
    fun `both sides keep the same one, whichever combines`() {
        val cases = listOf(
            schedule(10 * hour) to schedule(99 * hour), // a TV that just woke up doesn't start everyone over
            schedule(1, cursor = 9, changed = 1) to schedule(1, cursor = 5), // carried on further
            schedule(1, changed = now) to schedule(1, changed = now - 1),
            schedule(99 * hour) to schedule(1, ends = now - 1), // the old one ran out
            schedule(99 * hour, source = "new lists") to schedule(1, source = "old lists"),
        )
        cases.forEach { (kept, other) ->
            assertEquals(kept, ListChannelSharing.better(kept, other, now))
            assertEquals(kept, ListChannelSharing.better(other, kept, now))
        }
    }

    @Test
    fun `channels only one side has are kept, run out ones are not`() {
        val local = ListChannelSharing.write(mapOf("a" to schedule(1), "old" to schedule(1, ends = now - 1)))
        val remote = ListChannelSharing.write(mapOf("b" to schedule(2)))
        assertEquals(setOf("a", "b"), ListChannelSharing.parse(ListChannelSharing.merge(local, remote, now))!!.keys)
        assertEquals(setOf("b"), ListChannelSharing.parse(ListChannelSharing.merge(null, remote, now))!!.keys)
        assertNull(ListChannelSharing.merge("", "", now))
    }

    @Test
    fun `small shifts are not worth a save, a longer schedule is`() {
        val shared = schedule(1, changed = now - hour)
        val minute = 60_000L
        assertTrue(ListChannelSharing.worthSharing(schedule(1), null, now))
        assertFalse(ListChannelSharing.worthSharing(shared, shared, now))
        assertFalse(ListChannelSharing.worthSharing(schedule(1, ends = now + 10 * hour + minute), shared, now))
        assertTrue(ListChannelSharing.worthSharing(schedule(1, ends = now + 10 * hour + 3 * minute), shared, now))
        assertFalse(ListChannelSharing.worthSharing(schedule(1, ends = now + 10 * hour + 3 * minute), schedule(1, changed = now - minute), now))
        assertTrue(ListChannelSharing.worthSharing(schedule(1, cursor = 6), shared, now))
        assertFalse(ListChannelSharing.worthSharing(schedule(50 * hour), shared, now))
    }

    @Test
    fun `only what is still to come is sent`() {
        val slots = listOf(slot("past", now - 2 * hour, now - hour), slot("on", now - hour, now + hour).copy(description = "x".repeat(400)))
        val sent = ListChannelSharing.outline(slots, now)
        assertEquals(listOf("on"), sent.map { it.videoId })
        assertEquals(160, sent.single().description!!.length)
    }

    @Test
    fun `other lists are another schedule, another name is not`() {
        val channel = ListChannel("1", "Name", listOf(ListRef.Library("a", "A"), ListRef.Library("b", "B")), 7)
        assertEquals(ListChannelSharing.sourceOf(channel), ListChannelSharing.sourceOf(channel.copy(name = "Other", refs = channel.refs.reversed())))
        assertFalse(ListChannelSharing.sourceOf(channel) == ListChannelSharing.sourceOf(channel.copy(refs = channel.refs.take(1))))
    }
}
