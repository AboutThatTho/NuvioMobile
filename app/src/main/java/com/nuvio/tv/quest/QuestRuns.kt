package com.nuvio.tv.quest

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * The 60-second check of the Headset test page: adds up what the headset tells once a second while a film plays in front of
 * the viewer, and keeps the last three results. Nothing about what was watched or by whom is kept.
 */
class QuestRuns(private val prefs: SharedPreferences) {
    /** One finished check. */
    class Run(private val o: JSONObject) {
        fun json(): String = o.toString()
        fun text(key: String): String = o.optString(key)
        fun int(key: String) = o.optInt(key)
        fun time(key: String): Float? = o.optDouble(key, 0.0).toFloat().takeIf { it > 0f }
        val lateShare get() = if (int("frames") == 0) 0f else int("late") * 100f / int("frames")
    }

    /** Where it is done: what makes two checks comparable. */
    class Where(val place: String, val seat: String, val crowd: Int, val steady: Int)

    private class Going(val where: Where, val first: QuestCheck) {
        var seconds = 0
        var frames = 0
        var late = 0
        var lowest = first.sharp
        var changes = 0
        var drawing = 0f
        var thinking = 0f
        var timed = 0
        var last = first
    }

    private var going: Going? = null
    var done: List<Run> = runCatching { JSONArray(prefs.getString(KEY, "[]")).let { a -> List(a.length()) { Run(a.getJSONObject(it)) } } }.getOrDefault(emptyList())
        private set

    /** Seconds still to go; null: no check is going on. */
    val left: Int? get() = going?.let { (LENGTH - it.seconds).coerceAtLeast(0) }

    fun start(where: Where, now: QuestCheck) { going = Going(where, now) }
    fun cancel() { going = null }
    fun clear() { done = emptyList(); prefs.edit().remove(KEY).apply() }

    enum class Step { NOTHING, DONE, MOVED }

    /** The headset's news of the last second; it only counts while a film plays. Another place or seat ends the check. */
    fun add(q: QuestCheck, where: Where, playing: Boolean, build: String, date: String): Step {
        val g = going ?: return Step.NOTHING
        if (where.place != g.where.place || where.seat != g.where.seat || where.crowd != g.where.crowd || where.steady != g.where.steady || q.frames < g.last.frames) { going = null; return Step.MOVED }
        val news = q.frames - g.last.frames
        if (playing && news > 0) {
            g.seconds++
            g.frames += news
            g.late += q.late - g.last.late
            if (q.sharp != g.last.sharp || q.detail != g.last.detail) g.changes++
            g.lowest = minOf(g.lowest, q.sharp)
            if (q.drawing != null) { g.drawing += q.drawing; g.thinking += q.thinking ?: 0f; g.timed++ }
        }
        g.last = q
        if (g.seconds < LENGTH) return Step.NOTHING
        val a = g.first
        val o = JSONObject().put("build", build).put("date", date).put("headset", q.headset).put("place", where.place).put("seat", where.seat).put("crowd", where.crowd).put("steady", where.steady)
            .put("seconds", g.seconds).put("frames", g.frames).put("late", g.late).put("from", a.sharp).put("to", q.sharp).put("lowest", g.lowest).put("changes", g.changes).put("detail", q.detail).put("width", q.width).put("height", q.height)
            .put("placeLost", q.placeLost - a.placeLost).put("placeSeconds", q.placeSeconds - a.placeSeconds).put("turnLost", q.turnLost - a.turnLost).put("turnSeconds", q.turnSeconds - a.turnSeconds)
            .put("failed", q.failed - a.failed).put("problem", if (q.failed > a.failed) q.problem else "")
        if (g.timed > 0) o.put("drawing", (g.drawing / g.timed).toDouble()).put("thinking", (g.thinking / g.timed).toDouble())
        done = (listOf(Run(o)) + done).take(3)
        prefs.edit().putString(KEY, JSONArray(done.map { r -> JSONObject(r.json()) }).toString()).apply()
        going = null
        return Step.DONE
    }

    private companion object {
        const val KEY = "checks"
        const val LENGTH = 60
    }
}
