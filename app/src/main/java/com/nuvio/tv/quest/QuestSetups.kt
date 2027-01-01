package com.nuvio.tv.quest

import android.content.SharedPreferences
import org.json.JSONObject

/**
 * What a viewer keeps for their places: up to three of them pinned to the front, and for each place, if they saved one,
 * how they like it there. Kept for each Nuvio profile. Seats go by their names, so a changed seat map can't mix them up.
 */
class QuestSetups(private val prefs: SharedPreferences) {
    /** The Nuvio profile whose choices these are. Null until the launcher knows it: nothing is read or kept before that. */
    var profile: Int? = null

    /** A place the way somebody left it. */
    class Setup(val seat: String, val glow: Int, val lights: Int, val crowd: Int, val sound: Int, val size: Int, val curve: Int) {
        fun json(): String = JSONObject().put("v", VERSION).put("seat", seat).put("glow", glow).put("lights", lights).put("crowd", crowd).put("sound", sound).put("size", size).put("curve", curve).toString()

        override fun equals(other: Any?) = other is Setup && json() == other.json()
        override fun hashCode() = json().hashCode()

        companion object {
            /** Null for anything that isn't one of ours; numbers out of range come back in range. */
            fun of(text: String?): Setup? = runCatching {
                val o = JSONObject(text ?: return null)
                if (o.getInt("v") != VERSION) return null
                fun n(key: String, normal: Int, most: Int) = o.optInt(key, normal).coerceIn(0, most)
                Setup(o.getString("seat"), n("glow", 10, 20), n("lights", 1, 1), n("crowd", 0, 2), n("sound", 1, 1), n("size", 1, 2), n("curve", 0, 3))
            }.getOrNull()
        }
    }

    private fun key(what: String) = profile?.let { "${what}_$it" }
    private fun text(what: String) = key(what)?.let { prefs.getString(it, null) }

    /** The pinned places' keys, in the order they were pinned. */
    val pins: List<String> get() = text("pins").orEmpty().split(',').filter { it.isNotEmpty() }

    /** Pins a place or takes its pin off. False: there are [MOST] already, and the viewer has to say which one goes. */
    fun pin(place: String, instead: String? = null): Boolean {
        val key = key("pins") ?: return true
        val now = pins
        val next = when {
            place in now -> now - place
            instead != null -> now.map { if (it == instead) place else it }
            now.size >= MOST -> return false
            else -> now + place
        }
        prefs.edit().putString(key, next.joinToString(",")).apply()
        return true
    }

    fun saved(place: String): Setup? = Setup.of(text("setup_$place"))
    fun save(place: String, setup: Setup?) {
        val key = key("setup_$place") ?: return
        prefs.edit().apply { if (setup == null) remove(key) else putString(key, setup.json()) }.apply()
    }

    /**
     * How everything was before a place with a setup of its own changed it: it comes back in places without one. The theater
     * has one brightness, screen size and so on for everybody, so this is everybody's too.
     */
    var usual: Setup?
        get() = Setup.of(prefs.getString("usual", null) ?: text("usual"))
        set(v) = prefs.edit().apply { if (v == null) remove("usual") else putString("usual", v.json()) }.apply()

    /** Somebody's setup is in force now, and [usual] waits to come back. Null: never noted (vr.23 and before). */
    var applied: Boolean?
        get() = if (prefs.contains("applied")) prefs.getBoolean("applied", false) else null
        set(v) = prefs.edit().apply { if (v == null) remove("applied") else putBoolean("applied", v) }.apply()

    companion object {
        const val VERSION = 1
        const val MOST = 3
    }
}
