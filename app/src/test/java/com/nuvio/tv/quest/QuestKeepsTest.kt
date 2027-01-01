package com.nuvio.tv.quest

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the theater keeps for each profile, pulling the time bar, and the results of the 60-second check. */
class QuestKeepsTest {
    private class Prefs : SharedPreferences {
        val kept = HashMap<String, Any?>()
        override fun getAll() = kept
        override fun getString(k: String, d: String?) = kept[k] as String? ?: d
        override fun getStringSet(k: String, d: MutableSet<String>?) = d
        override fun getInt(k: String, d: Int) = kept[k] as Int? ?: d
        override fun getLong(k: String, d: Long) = d
        override fun getFloat(k: String, d: Float) = d
        override fun getBoolean(k: String, d: Boolean) = kept[k] as Boolean? ?: d
        override fun contains(k: String) = k in kept
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun edit() = object : SharedPreferences.Editor {
            override fun putString(k: String, v: String?) = apply { kept[k] = v }
            override fun putStringSet(k: String, v: MutableSet<String>?) = this
            override fun putInt(k: String, v: Int) = apply { kept[k] = v }
            override fun putLong(k: String, v: Long) = this
            override fun putFloat(k: String, v: Float) = this
            override fun putBoolean(k: String, v: Boolean) = apply { kept[k] = v }
            override fun remove(k: String) = apply { kept.remove(k) }
            override fun clear() = apply { kept.clear() }
            override fun commit() = true
            override fun apply() = Unit
        }
    }

    private fun seat(name: String, glow: Int = 10) = QuestSetups.Setup(name, glow, 1, 0, 1, 1, 0)

    @Test fun `each profile has its own setups and pins, over restarts and resets`() {
        val prefs = Prefs()
        var s = QuestSetups(prefs).apply { profile = 1 }
        s.save("giant", seat("Row H, seat 14")); s.pin("giant")
        s.profile = 2
        assertNull(s.saved("giant")); assertTrue(s.pins.isEmpty())
        s.save("giant", seat("Row C, seat 3", 4)); s.pin("palace")
        repeat(2) {
            s = QuestSetups(prefs)
            s.profile = 1; assertEquals("Row H, seat 14", s.saved("giant")?.seat); assertEquals(listOf("giant"), s.pins)
            s.profile = 2; assertEquals("Row C, seat 3", s.saved("giant")?.seat); assertEquals(listOf("palace"), s.pins)
        }
        s.save("giant", null)
        assertNull(s.saved("giant"))
        s.profile = 1
        assertEquals(seat("Row H, seat 14"), s.saved("giant"))
    }

    @Test fun `before the profile is known nothing is read or kept`() {
        val prefs = Prefs()
        QuestSetups(prefs).apply { profile = 1; save("giant", seat("Row H, seat 14")); pin("giant") }
        val before = HashMap(prefs.kept)
        val s = QuestSetups(prefs)
        assertNull(s.saved("giant")); assertTrue(s.pins.isEmpty())
        s.save("giant", seat("Row A, seat 1")); s.save("giant", null); s.pin("palace")
        assertEquals(before, prefs.kept)
    }

    private fun film(id: String, long: Long = 1_200_000) = QuestVr.Film(0, long, id)

    @Test fun `an uninterrupted pull winds once`() {
        val w = QuestWind()
        w.pull(film("a"), .2f); w.pull(film("a"), .5f)
        assertEquals(600_000L, w.release(film("a"))); assertNull(w.release(film("a")))
        w.pull(film("a"), 1f); assertEquals(1_195_000L, w.release(film("a")))
    }

    @Test fun `the next episode isn't wound, even when it is exactly as long`() {
        val w = QuestWind()
        w.pull(film("a"), .5f); assertNull(w.release(film("b")))
        w.pull(film("a"), .5f); w.pull(film("b"), .6f); assertNull(w.release(film("b")))
        w.pull(film("a"), .5f); assertFalse(w.lost(film("a"))); assertTrue(w.lost(film("b"))); assertNull(w.release(film("a")))
    }

    @Test fun `interrupted, live or closed meanwhile goes nowhere`() {
        val w = QuestWind()
        w.pull(film("a"), .5f); w.cancel(); assertNull(w.release(film("a")))
        w.pull(film("a"), .5f); assertNull(w.release(null))
        w.pull(film("a"), .5f); assertTrue(w.lost(null))
    }

    @Test fun `a clip shorter than five seconds never goes below its start`() {
        val w = QuestWind()
        w.pull(film("a", 3_000), .9f); assertEquals(0L, w.release(film("a", 3_000)))
    }

    private fun news(id: Int, done: Int, active: String, drawing: String = "-1.0", thinking: String = "6.0", freezes: Int = 0, problem: String = "") =
        "$id|$done|$active|70.2|4320|3|$freezes|0.0|100|86|78|4|1|1216|1344|1|2.5|0|0.0|0|$drawing|$thinking|$problem"

    @Test fun `a check keeps its result, and says what was never measured`() {
        val prefs = Prefs(); val told = ArrayList<Pair<Int, Boolean>>()
        val r = QuestRuns(prefs) { id, on -> told += id to on }
        val here = QuestRuns.Where("Giant screen", "H14", 0, 1)
        r.start(here); assertEquals(60, r.left)
        assertFalse(r.news(news(1, 0, "20.0"), "Quest", "x", "d")); assertEquals(40, r.left)
        assertFalse(r.moved(here.copy()))
        assertTrue(r.news(news(1, 1, "60.0", problem = "a | b"), "Quest", "x", "d")); assertNull(r.left)
        val run = QuestRuns(prefs) { _, _ -> }.done.single()
        assertEquals(60, run.int("seconds")); assertEquals(70, run.int("elapsed")); assertEquals(4320, run.int("frames"))
        assertNull(run.time("drawing")); assertEquals(6f, run.time("thinking")!!, 0f); assertEquals("a | b", run.text("problem"))
        assertEquals(QuestCheck.Verdict.SMOOTH, run.verdict); assertEquals(listOf(1 to true), told)
    }

    @Test fun `another seat ends it, and late news of it is ignored`() {
        val told = ArrayList<Pair<Int, Boolean>>()
        val r = QuestRuns(Prefs()) { id, on -> told += id to on }
        val here = QuestRuns.Where("Giant screen", "H14", 0, 1)
        r.start(here)
        assertTrue(r.moved(here.copy(seat = "H15"))); assertFalse(r.moved(here.copy(seat = "H15")))
        r.start(here)
        assertFalse(r.news(news(1, 1, "60.0"), "Quest", "x", "d")); assertEquals(60, r.left); assertTrue(r.done.isEmpty())
        assertEquals(listOf(1 to true, 1 to false, 2 to true), told)
    }

    @Test fun `a check that froze doesn't look clean`() {
        val r = QuestRuns(Prefs()) { _, _ -> }
        r.start(QuestRuns.Where("Giant screen", "H14", 0, 1)); r.news(news(1, 1, "60.0", freezes = 1), "Quest", "x", "d")
        assertEquals(QuestCheck.Verdict.FROZE, r.done.single().verdict)
    }
}
