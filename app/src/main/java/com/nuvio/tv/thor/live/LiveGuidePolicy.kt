package com.nuvio.tv.thor.live

/** Reference policy. Supply fresh time and the latest listing at activation.
 * Resolve stale focus by stable identity before calling. Never interpret a
 * vanished program as an intentional selection of a channel-only row. */
internal object LiveGuidePolicy {
    enum class Action { WATCH_LIVE, RETURN_TO_PLAYER, FUTURE_DETAILS, PAST_DETAILS, REFRESH_SELECTION }
    data class Listing(val startMs: Long, val endMs: Long) {
        val valid get() = startMs >= 0 && endMs > startMs
        fun contains(ms: Long) = valid && ms >= startMs && ms < endMs
    }
    fun channel(alreadyPlaying: Boolean) =
        if (alreadyPlaying) Action.RETURN_TO_PLAYER else Action.WATCH_LIVE

    fun program(item: Listing?, nowMs: Long, alreadyPlaying: Boolean): Action = when {
        item == null || !item.valid -> Action.REFRESH_SELECTION
        nowMs < item.startMs -> Action.FUTURE_DETAILS
        nowMs >= item.endMs -> Action.PAST_DETAILS
        else -> channel(alreadyPlaying)
    }

    /** Return null to omit the progress bar. */
    fun progress(item: Listing?, nowMs: Long): Float? {
        if (item == null || !item.contains(nowMs)) return null
        return ((nowMs - item.startMs).toDouble() / (item.endMs - item.startMs)).toFloat()
            .coerceIn(0f, 1f)
    }

    /** Carry the same absolute instant across rows, even when a game spans
     * several slots. Null means land on a gap or channel action, never a
     * different time. Resolve overlapping listings by latest start. */
    fun verticalTarget(items: List<Listing>, anchorMs: Long): Int? =
        items.indices.filter { items[it].contains(anchorMs) }.maxByOrNull { items[it].startMs }
}

internal fun verifyGuidePolicy() {
    val slot = LiveGuidePolicy.Listing(100L, 200L)
    fun pick(t: Long) = LiveGuidePolicy.program(slot, t, false)
    check(pick(99) == LiveGuidePolicy.Action.FUTURE_DETAILS)
    check(pick(100) == LiveGuidePolicy.Action.WATCH_LIVE)
    check(pick(199) == LiveGuidePolicy.Action.WATCH_LIVE)
    check(pick(200) == LiveGuidePolicy.Action.PAST_DETAILS)
    check(LiveGuidePolicy.program(slot, 150, true) == LiveGuidePolicy.Action.RETURN_TO_PLAYER)
    check(LiveGuidePolicy.program(null, 150, false) == LiveGuidePolicy.Action.REFRESH_SELECTION)
    check(LiveGuidePolicy.progress(slot, 150) == 0.5f)
    check(LiveGuidePolicy.progress(slot.copy(endMs = 100L), 100) == null)
    check(LiveGuidePolicy.verticalTarget(listOf(slot), 200) == null)
    check(LiveGuidePolicy.verticalTarget(listOf(slot, slot.copy(startMs = 110)), 150) == 1)
}
