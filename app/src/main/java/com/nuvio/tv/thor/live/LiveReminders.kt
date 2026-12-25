package com.nuvio.tv.thor.live

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.thor.ui.redesign.ThorText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Live TV reminders, in the app: each profile's own, for a channel and listing by their stable identity. While Nuvio
 * is open a note appears when the show starts (never switching the channel or interrupting a film); they don't
 * reach you when the app is closed (system notifications aren't built yet).
 */
object LiveReminders {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var prefs: SharedPreferences? = null
    internal val book = MutableStateFlow(ReminderBook())
    /** The note on screen, if any: a reminder that's starting, or one the guide no longer lists. */
    val note = MutableStateFlow<Note?>(null)

    data class Note(val kicker: String, val text: String)

    private fun profile() = ActiveProfile.id.toString()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.getSharedPreferences("thor_live_reminders", Context.MODE_PRIVATE)
        prefs = p
        book.value = read(p.getString("all", "[]") ?: "[]").prune(LiveClock.now())
        scope.launch {
            while (true) {
                check()
                delay(20_000L)
            }
        }
    }

    fun has(c: LiveChannel, p: LiveProgram): Boolean = book.value.has(profile(), c.key, p.title, p.startMs)

    /** Sets or cancels the reminder for this airing; true when one is now set. */
    fun toggle(c: LiveChannel, p: LiveProgram): Boolean {
        val r = LiveReminder(profile(), c.key, "${c.number} ${c.name}", p.title, p.startMs, p.endMs)
        book.value = book.value.toggle(r)
        save()
        return book.value.all.any { it.id == r.id }
    }

    /** After the guide reloads: follow moved listings, and say which ones are gone. */
    fun reconcile() {
        val programs = LiveRepository.programs.value
        val horizon = LiveRepository.guideHorizon() ?: return
        val (next, dropped) = book.value.reconcile({ key -> programs[key]?.map { ReminderListing(it.startMs, it.endMs, it.title) } }, horizon)
        book.value = next
        save()
        dropped.firstOrNull { it.profile == profile() }?.let { show(Note("Reminder removed", "${it.title} is no longer in the guide for ${it.channelName}.")) }
    }

    private fun check() {
        val now = LiveClock.now()
        val due = book.value.due(profile(), now)
        if (due.isNotEmpty()) {
            book.value = book.value.markFired(due.map { it.id }).prune(now)
            save()
            val r = due.first()
            show(Note("Starting now · ${r.channelName}", "${r.title}. Open Live TV to watch."))
        } else if (book.value.all.any { it.endMs <= now }) {
            book.value = book.value.prune(now)
            save()
        }
    }

    /** A passing note from Live TV ("Tuning in to DBZ 24/7…"); [hold] keeps it up until [clear]. */
    fun flash(kicker: String, text: String, hold: Boolean = false) { if (hold) note.value = Note(kicker, text) else show(Note(kicker, text)) }

    fun clear() { note.value = null }

    private fun show(n: Note) {
        note.value = n
        scope.launch {
            delay(9_000L)
            if (note.value == n) note.value = null
        }
    }

    private fun save() {
        val a = JSONArray()
        book.value.all.forEach { r ->
            a.put(JSONObject().put("p", r.profile).put("k", r.channelKey).put("n", r.channelName).put("t", r.title).put("s", r.startMs).put("e", r.endMs).put("f", r.id in book.value.fired))
        }
        prefs?.edit()?.putString("all", a.toString())?.apply()
    }

    private fun read(json: String): ReminderBook = runCatching {
        val a = JSONArray(json)
        val list = (0 until a.length()).map { a.getJSONObject(it) }
        val all = list.map { o -> LiveReminder(o.optString("p"), o.optString("k"), o.optString("n"), o.optString("t"), o.optLong("s"), o.optLong("e")) }
        ReminderBook(all, all.filterIndexed { i, _ -> list[i].optBoolean("f") }.map { it.id }.toSet())
    }.getOrDefault(ReminderBook())
}

/** The reminder note, top right over whatever's on screen. It never takes focus. */
@Composable
fun LiveReminderNote() {
    val note by LiveReminders.note.collectAsState()
    Box(Modifier.fillMaxSize().padding(top = 24.dp, end = 32.dp), contentAlignment = Alignment.TopEnd) {
        AnimatedVisibility(note != null, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            val n = note ?: return@AnimatedVisibility
            Row(
                Modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xF2101826)).padding(horizontal = 18.dp, vertical = 14.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val face = com.nuvio.tv.thor.avatar.rememberNuvitarFace()
                if (face != null) com.nuvio.tv.thor.avatar.NuvitarHead(face, 34.dp, ring = LiveLook.Amber)
                else Box(Modifier.size(10.dp).clip(CircleShape).background(LiveLook.Amber))
                Spacer(Modifier.width(12.dp))
                Column {
                    ThorText(n.kicker, 13.sp, LiveLook.Amber, FontWeight.Bold)
                    ThorText(n.text, 16.sp, Color.White, FontWeight.SemiBold, lines = 2)
                }
            }
        }
    }
}
