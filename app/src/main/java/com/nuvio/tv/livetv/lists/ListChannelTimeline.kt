package com.nuvio.tv.livetv.lists

import kotlin.math.abs

/** Changes to a list channel's schedule while it is watched. Each returns null when nothing has to change. */
internal object ListChannelTimeline {
    private const val SAME_LENGTH_MS = 60_000L
    private const val SHORTEST_MS = 5 * 60_000L
    private const val STAND_IN_MS = 3 * 60_000L
    private const val REAL_MS = 10 * 60_000L

    /** [opened] really runs [actualMs]: what follows it moves along. */
    fun resized(slots: List<ListSlot>, opened: ListSlot, actualMs: Long, now: Long): List<ListSlot>? {
        if (actualMs < SHORTEST_MS) return null
        val at = slots.indexOfFirst { it.startMs == opened.startMs && it.videoId == opened.videoId }.takeIf { it >= 0 } ?: return null
        val end = slots[at].startMs + actualMs
        if (abs(end - slots[at].endMs) < SAME_LENGTH_MS || end < now + 20_000L) return null
        return endingAt(slots, at, end)
    }

    /** [opened] ended now, before the guide had it: what follows moves up. Also when another TV moved it a little meanwhile. */
    fun finished(slots: List<ListSlot>, opened: ListSlot, now: Long): List<ListSlot>? {
        val at = slots.indexOfFirst { it.videoId == opened.videoId && now in it.startMs until it.endMs }.takeIf { it >= 0 } ?: return null
        return endingAt(slots, at, now)
    }

    private fun endingAt(slots: List<ListSlot>, at: Int, end: Long): List<ListSlot> {
        val moved = end - slots[at].endMs
        return slots.mapIndexed { i, slot ->
            when {
                i < at -> slot
                i == at -> slot.copy(endMs = end)
                else -> slot.copy(startMs = slot.startMs + moved, endMs = slot.endMs + moved)
            }
        }
    }

    /**
     * The programme at [picked] plays now instead of the one at [airing]. Those passed over that [comeLater] says are on
     * their way follow right after it; the others are left out, as nothing plays them.
     */
    fun movedUp(slots: List<ListSlot>, airing: Int, picked: Int, now: Long, comeLater: (ListSlot) -> Boolean): List<ListSlot> {
        var at = now
        val before = slots.take(airing)
        val next = listOf(slots[picked]) + slots.subList(airing, picked).filter(comeLater) + slots.drop(picked + 1)
        return before + next.map { slot -> slot.copy(startMs = at, endMs = at + slot.durationMs).also { at = it.endMs } }
    }

    /** A clip of a minute or so in place of the programme: "being downloaded", "link expired". */
    fun isStandIn(fileMs: Long, slot: ListSlot?): Boolean = slot != null && fileMs in 1 until STAND_IN_MS && slot.durationMs >= REAL_MS
}
