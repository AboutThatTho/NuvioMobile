package com.nuvio.tv.livetv.lists

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/** One channel's schedule as the viewer's devices share it. */
internal data class SharedSchedule(
    /** What the channel plays from ([ListChannelSharing.sourceOf]): another choice of lists is another schedule. */
    val source: String,
    /** When this schedule was begun, and when it last changed. */
    val since: Long,
    val changedAt: Long,
    /** The device that carries it on. */
    val keeper: String,
    val cursor: Int,
    val slots: List<ListSlot>,
) {
    val endsAt: Long get() = slots.lastOrNull()?.endMs ?: 0L
}

/**
 * The list channels' schedules under one key that Setup Sync carries, so every TV of the account shows the same programme
 * at about the same point. One device carries a schedule on ([SharedSchedule.keeper]); another takes over when that one
 * hasn't for hours. Combining is the same whichever side does it, so all devices end up with one schedule.
 */
internal object ListChannelSharing {
    const val KEY = "list_channel_schedules"
    private const val DESCRIPTION_LENGTH = 160
    private const val SMALL_DRIFT_MS = 2 * 60_000L
    /** Each save sends the whole setup: small shifts wait for each other. */
    private const val DRIFT_EVERY_MS = 30 * 60_000L

    fun sourceOf(channel: ListChannel): String = (channel.refs.map(ListRef::key).sorted().joinToString("\n") + channel.seed).hashCode().toString(16)

    /** The one all devices keep: the schedule that has run longest, then the one carried on furthest, then the latest change. */
    fun better(a: SharedSchedule, b: SharedSchedule, now: Long): SharedSchedule = when {
        (a.endsAt > now) != (b.endsAt > now) -> if (a.endsAt > now) a else b
        // The lists were changed: the schedule made after that.
        a.source != b.source -> if (a.since >= b.since) a else b
        a.since != b.since -> if (a.since < b.since) a else b
        a.cursor != b.cursor -> if (a.cursor > b.cursor) a else b
        else -> if (a.changedAt >= b.changedAt) a else b
    }

    /** True when [mine] is news to the devices that have [shared]. */
    fun worthSharing(mine: SharedSchedule, shared: SharedSchedule?, now: Long): Boolean {
        if (mine.endsAt <= now) return false
        if (shared == null) return true
        if (better(mine, shared, now) !== mine || mine == shared) return false
        if (mine.source != shared.source || mine.since != shared.since || mine.cursor != shared.cursor) return true
        return abs(mine.endsAt - shared.endsAt) >= SMALL_DRIFT_MS && now - shared.changedAt >= DRIFT_EVERY_MS
    }

    /** Both devices' schedules, channel by channel; those that ran out are dropped. Null when neither can be read. */
    fun merge(localRaw: String?, remoteRaw: String?, now: Long = System.currentTimeMillis()): String? {
        val local = parse(localRaw)
        val remote = parse(remoteRaw)
        if (local == null && remote == null) return null
        return write(combined(local.orEmpty(), remote.orEmpty(), now))
    }

    fun combined(a: Map<String, SharedSchedule>, b: Map<String, SharedSchedule>, now: Long): Map<String, SharedSchedule> =
        (a.keys + b.keys).sorted().mapNotNull { id ->
            val first = a[id]
            val second = b[id]
            val kept = if (first != null && second != null) better(first, second, now) else first ?: second
            kept?.takeIf { it.endsAt > now }?.let { id to it }
        }.toMap()

    fun write(schedules: Map<String, SharedSchedule>): String = JSONObject().also { out ->
        schedules.forEach { (id, it) ->
            out.put(
                id,
                JSONObject().put("source", it.source).put("since", it.since).put("changed", it.changedAt).put("keeper", it.keeper).put("cursor", it.cursor)
                    .put("slots", JSONArray().also { array -> it.slots.forEach { slot -> array.put(slot.toJson()) } }),
            )
        }
    }.toString()

    fun parse(raw: String?): Map<String, SharedSchedule>? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val json = JSONObject(raw)
            json.keys().asSequence().mapNotNull { id ->
                val o = json.optJSONObject(id) ?: return@mapNotNull null
                val slots = o.optJSONArray("slots")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.toSlot() } }.orEmpty()
                id to SharedSchedule(o.optString("source"), o.optLong("since"), o.optLong("changed"), o.optString("keeper"), o.optInt("cursor"), slots)
            }.toMap()
        }.getOrNull()
    }

    /** What is worth sending of a schedule: from now on, with short descriptions. */
    fun outline(slots: List<ListSlot>, now: Long): List<ListSlot> =
        slots.filter { it.endMs > now }.map { it.copy(description = it.description?.take(DESCRIPTION_LENGTH)) }
}
