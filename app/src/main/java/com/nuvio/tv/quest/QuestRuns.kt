package com.nuvio.tv.quest

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * The 60-second check of the Headset test page. cpp/vr/trial.h does the measuring, on a real clock; this starts it, ends it
 * when something changes, and keeps the last three results. Nothing about what was watched or by whom is kept.
 */
class QuestRuns(private val prefs: SharedPreferences, private val trial: (id: Int, on: Boolean) -> Unit) {
    /** One finished check. */
    class Run(private val o: JSONObject) {
        fun json(): String = o.toString()
        fun text(key: String): String = o.optString(key)
        fun int(key: String) = o.optInt(key)
        fun number(key: String): Float = o.optDouble(key, 0.0).toFloat()
        /** Null: the headset never said. */
        fun time(key: String): Float? = number(key).takeIf { it > 0f }
        /** Made by vr.22 or vr.23, which counted reports instead of seconds. */
        val old get() = !o.has("elapsed")
        private val lateShare get() = if (int("frames") == 0) 0f else int("late") * 100f / int("frames")
        val verdict get() = if (!old && (int("frames") == 0 || int("freezes") > 0)) QuestCheck.Verdict.FROZE else QuestCheck.verdict(int("frames"), lateShare)
        val share get() = lateShare
    }

    /** Where it is done: what makes two checks comparable. */
    data class Where(val place: String, val seat: String, val crowd: Int, val steady: Int)

    private var id = 0
    private var going: Where? = null
    private var active = 0f
    var done: List<Run> = runCatching { JSONArray(prefs.getString(KEY, "[]")).let { a -> List(a.length()) { Run(a.getJSONObject(it)) } } }.getOrDefault(emptyList())
        private set

    /** Seconds still to go; null: no check is going on. */
    val left: Int? get() = going?.let { kotlin.math.ceil(LENGTH - active).toInt().coerceAtLeast(0) }

    fun start(where: Where) { going = where; active = 0f; trial(++id, true) }
    fun cancel() { if (going != null) { going = null; trial(id, false) } }
    fun clear() { done = emptyList(); prefs.edit().remove(KEY).apply() }

    /** Another place, seat, audience or kind of quality ends the check; true: it just did. */
    fun moved(where: Where): Boolean {
        if (going == null || going == where) return false
        cancel()
        return true
    }

    /** News of the check, as `tell` in cpp/vr/xr.cpp writes it; true: it is finished, and the first of [done]. */
    fun news(text: String, headset: String, build: String, date: String): Boolean {
        val p = text.split('|', limit = NAMES.size + 1)
        val where = going ?: return false
        if (p.size != NAMES.size + 1 || p[0].toIntOrNull() != id) return false // of a check that was taken back
        active = p[2].toFloatOrNull() ?: return false
        if (p[1] != "1") return false
        val o = JSONObject().put("build", build).put("date", date).put("headset", headset).put("place", where.place).put("seat", where.seat).put("crowd", where.crowd).put("steady", where.steady)
        NAMES.forEachIndexed { i, name -> if (i > 1) p[i].toDoubleOrNull()?.let { o.put(name, it) } }
        o.put("problem", p.last())
        done = (listOf(Run(o)) + done).take(3)
        prefs.edit().putString(KEY, JSONArray(done.map { r -> JSONObject(r.json()) }).toString()).apply()
        going = null
        return true
    }

    private companion object {
        const val KEY = "checks"
        const val LENGTH = 60f
        val NAMES = listOf("id", "done", "seconds", "elapsed", "frames", "late", "freezes", "frozen", "from", "to", "lowest", "changes", "detail", "width", "height", "placeLost", "placeSeconds", "turnLost", "turnSeconds", "failed", "drawing", "thinking")
    }
}
