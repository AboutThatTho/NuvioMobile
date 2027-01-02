package com.nuvio.tv.quest

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.Log
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.nuvio.tv.R
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyError
import com.nuvio.tv.core.party.PartyMemberStatus
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.ui.screens.party.messageRes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/**
 * The watch party in the theater. The party itself is the launcher's own ([PartyRepository]), so friends join from any
 * Nuvio app. Here each of them gets a figure in a seat near the viewer, with their name over it. Friends who are in VR
 * too say which seat they took, over the party's own channel (`vr`; other apps pass it by). Everything else is what every
 * Nuvio app with watch parties already does: what they type in the party's chat is said over their seat, and the
 * viewer's own reactions and messages go to that chat.
 */
class QuestParty(private val context: Context, private val scope: CoroutineScope, private val room: QuestRoom, private val repository: PartyRepository) {
    class Friend(val id: String, val name: String, val picture: String?, val color: String?, val status: PartyMemberStatus?, val behindMs: Long?, val host: Boolean, val me: Boolean) {
        val here: Boolean get() = status != null
    }

    private class Place(val slot: Int, var seat: Int = -2, var tag: String = "")
    private class Where(val place: String, val seat: Int)

    val party: ActiveParty? get() = repository.state.value.party
    val busy: Boolean get() = repository.state.value.busy || waiting
    val canUse: Boolean get() = repository.canUse.value
    var friends: List<Friend> = emptyList()
        private set
    var note: String? = null
    var onChange: (() -> Unit)? = null
    private var waiting = false

    private val placed = LinkedHashMap<String, Place>()
    private val seatsInVr = HashMap<String, Where>()
    private val saying = HashMap<String, String>()
    /** The latest of the chat, oldest first: who and what. */
    val lines = ArrayDeque<Pair<String, String>>()
    /** Messages that came since the party page was last looked at. */
    var unread = 0
        private set

    fun read() { unread = 0 }

    /** The viewer wants to see more or less of the others in the theater. */
    fun showingChanged() {
        if (room.names != 0) saying.clear()
        seat()
    }

    private val pictures = HashMap<String, Bitmap>()
    private val asked = HashSet<String>()
    private var told: Job? = null
    private var pretend = false

    fun start(preview: String?) {
        if (preview != null) { // Made-up friends, to look at them without a party: name or name:status, with commas
            pretend = true
            friends = preview.split(',').mapIndexed { i, p ->
                val (name, status) = p.split(':').let { it[0] to it.getOrNull(1) }
                Friend(name, name, null, null, PartyMemberStatus.entries.firstOrNull { it.name.equals(status, true) } ?: PartyMemberStatus.Ready, 65_000L, i == 0, false)
            }
            seat()
            return
        }
        repository.refreshAvailability()
        scope.launch { repository.canUse.collect { onChange?.invoke() } }
        scope.launch {
            repository.state.collect { state ->
                val p = state.party
                val before = friends.map { it.id to it.here }
                friends = p?.members.orEmpty().map { m ->
                    val at = p!!.presence[m.id]
                    Friend(m.id, m.displayName, m.avatarUrl, m.avatarColor, at?.status, at?.behindMs, m.id == p.hostMemberId, m.id == p.memberId)
                }
                if (p == null) { seatsInVr.clear(); saying.clear(); lines.clear(); earlier.clear(); unread = 0 }
                seat()
                if (p != null && friends.map { it.id to it.here } != before) tell(1200)
                onChange?.invoke()
            }
        }
        scope.launch { repository.vr.collect(::heard) }
    }

    // ---- from and to the others in VR ----

    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull

    private fun heard(o: JsonObject) {
        val body = o.text("body")
        // Someone on a TV may chat from their phone, under a name of its own in the party.
        val who = friends.firstOrNull { it.id == o.text("member_id") } ?: friends.firstOrNull { body != null && it.name == o.text("name") } ?: return
        if (who.me) return
        val id = who.id
        if (body != null) { said(who, body); return }
        val place = o.text("place")
        val seat = (o["seat"] as? JsonPrimitive)?.intOrNull
        if (place != null && seat != null && room.places.any { it.key == place && seat in it.seats.indices }) seatsInVr[id] = Where(place, seat)
        seat()
    }

    /** Tells the others in VR where the viewer sits, after a moment, so that a walk along a row is told once. */
    private fun tell(after: Long) {
        val p = party ?: return
        val o = buildJsonObject {
            put("member_id", p.memberId)
            put("place", room.place.key)
            put("seat", room.seat)
        }
        told?.cancel()
        told = scope.launch { delay(after); repository.sendVr(o) }
    }

    /** The viewer moved, or went to another place. */
    fun moved(newPlace: Boolean) {
        if (newPlace) placed.values.forEach { it.seat = -2 }
        seat(beside = true)
        tell(1200)
    }

    /** Into the party's chat; a single emoji is a reaction. */
    fun say(text: String) {
        val body = text.trim().ifEmpty { return }
        if (pretend) { friends.firstOrNull()?.let { said(it, body) }; return }
        remember(friends.firstOrNull { it.me }?.name.orEmpty(), body)
        scope.launch { if (!repository.sendChat(body)) { note = context.getString(R.string.quest_party_not_sent); onChange?.invoke() } }
    }

    fun pretendSaid(who: Int) { if (pretend) friends.getOrNull(who)?.let { said(it, "Did you see that?") } }

    private fun remember(who: String, body: String) {
        note = null
        lines.addLast(who to body)
        while (lines.size > 6) lines.removeFirst()
        onChange?.invoke()
    }

    private fun said(who: Friend, body: String) {
        if (!who.me) unread++
        remember(who.name, body)
        if (room.names != 0) return // It waits on the tablet
        saying[who.id] = body
        placed[who.id]?.let { QuestNative.guestSays(it.slot, body == WAVE, if (body in EMOJI) 4.2f else 9f) }
        seat()
        scope.launch {
            delay(if (body in EMOJI) 4200 else 9000)
            if (saying[who.id] === body) { saying.remove(who.id); seat() }
        }
    }

    // ---- seats ----

    /** Where somebody sat, for each place, for when they come back to this party. */
    private val earlier = HashMap<String, HashMap<String, Int>>()

    /** Here, but the place has no seat for them. */
    fun standing(f: Friend) = !f.me && f.here && (placed[f.id]?.seat ?: -2) == -2

    /**
     * Gives everybody a seat: their own if they are in this place too, otherwise the nearest free one beside the viewer.
     * [beside]: the viewer moved, so those who are now far away come along.
     */
    private fun seat(beside: Boolean = false) {
        if (room.places.isEmpty()) return
        // Places beside the viewer go along with them
        if (beside) placed.values.forEach { if (it.seat <= -10) it.seat = -2 }
        val all = friends.filter { !it.me && it.here }
        val others = (all.filter { it.id in placed } + all.filter { it.id !in placed }).take(SLOTS)
        val gone = placed.keys - others.map { it.id }.toSet()
        gone.forEach { id -> placed.remove(id)?.let { QuestNative.guest(it.slot, false, 0, 0f, 0f, 0f, 0f, 0f, 0f, 0, -1) } }
        val spots = room.place.seats
        val me = spots[room.seat]
        val extra = room.place.extra(room.seat)
        val before = earlier.getOrPut(room.place.key) { HashMap() }
        val given = QuestSeating.seat(
            people = others.map { it.id },
            now = placed.mapValues { it.value.seat }.filterValues { it != -2 },
            before = before,
            told = seatsInVr.filterValues { it.place == room.place.key }.mapValues { it.value.seat },
            own = room.seat,
            stays = { if (it < 0) -10 - it in extra.indices else it in spots.indices && (!beside || score(me, spots[it], false) < 3f) },
            free = { taken -> extra.indices.map { -10 - it }.firstOrNull { it !in taken } ?: spots.indices.filter { it !in taken }.minByOrNull { score(me, spots[it], room.place.theater) } },
        )
        before.putAll(given)
        others.forEach { f ->
            val at = given[f.id]
            val p = placed.getOrPut(f.id) { Place((0 until SLOTS).first { s -> placed.values.none { it.slot == s } }) }
            if (at == null) { if (p.seat != -2) { p.seat = -2; QuestNative.guest(p.slot, false, 0, 0f, 0f, 0f, 0f, 0f, 0f, 0, -1) }; return@forEach }
            if (at != p.seat) {
                p.seat = at
                if (room.names == 1) QuestNative.guestSays(p.slot, false, 5f)
                val s = if (at >= 0) spots[at] else extra[-10 - at]
                val c = colorOf(f)
                QuestNative.guest(p.slot, true, if (at >= 0) at else -1, s.x, s.y, s.z, linear(Color.red(c)), linear(Color.green(c)), linear(Color.blue(c)), (f.id.hashCode() ushr 3) and 15, if (at < 0) 1 else -1)
            }
            QuestNative.guestBusy(p.slot, f.status == PartyMemberStatus.Browsing)
            tag(p, f)
        }
    }

    private fun score(me: QuestRoom.Seat, s: QuestRoom.Seat, theater: Boolean): Float {
        val dx = abs(s.x - me.x)
        val dz = s.z - me.z
        return when {
            abs(dz) < 0.3f -> dx - (if (s.x > me.x) 0.01f else 0f)
            !theater -> hypot(dx, dz) + if (dz > 0) 3f else 0f
            dz < 0 -> 3f + dx + abs(dz) * 2
            else -> 60f + dx + dz
        }
    }

    private fun linear(v: Int) = (v / 255f).pow(2.2f)

    fun colorOf(f: Friend): Int = runCatching { Color.parseColor(f.color) }.getOrElse { COLORS[(f.id.hashCode() and 0x7fffffff) % COLORS.size] }

    fun statusOf(f: Friend): String? = when (f.status) {
        null -> context.getString(R.string.quest_party_away)
        PartyMemberStatus.Browsing -> context.getString(R.string.quest_party_browsing)
        PartyMemberStatus.Loading, PartyMemberStatus.Buffering -> context.getString(R.string.quest_party_loading)
        PartyMemberStatus.Behind -> f.behindMs?.let { context.getString(R.string.quest_party_behind, if (it >= 60_000) "${it / 60_000} min" else "${it / 1000} s") }
        PartyMemberStatus.Ready -> null
    }

    // ---- name plates ----

    fun picture(f: Friend): Bitmap? {
        val url = f.picture ?: return null
        pictures[url]?.let { return it }
        if (!asked.add(url)) return null
        scope.launch {
            val result = runCatching { context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(160).allowHardware(false).build()) }.getOrNull()
            val b = (result as? SuccessResult)?.image?.toBitmap()
            if (b == null) { Log.w("NuvioVR", "no picture for a friend"); return@launch }
            pictures[url] = b
            placed.values.forEach { it.tag = "" }
            seat()
            onChange?.invoke()
        }
        return null
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun drawFace(c: Canvas, f: Friend, x: Float, y: Float, r: Float) {
        paint.style = Paint.Style.FILL
        paint.color = colorOf(f)
        c.drawCircle(x, y, r, paint)
        val b = picture(f)
        if (b != null) {
            val k = 2 * r / minOf(b.width, b.height)
            paint.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate(x - b.width * k / 2, y - b.height * k / 2) }) }
            c.drawCircle(x, y, r, paint)
            paint.shader = null
        } else {
            paint.color = 0xFF17141D.toInt()
            paint.typeface = medium
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = r * 1.1f
            c.drawText(f.name.trim().take(1).uppercase(), x, y - (paint.ascent() + paint.descent()) / 2, paint)
        }
    }

    private fun tag(p: Place, f: Friend) {
        val status = statusOf(f)
        val says = saying[f.id]
        val key = "${f.name}|$status|$says|${f.host}|${f.picture}"
        if (key == p.tag) return
        p.tag = key
        val b = Bitmap.createBitmap(TAG_W, TAG_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        paint.typeface = medium
        paint.textSize = 44f
        val name = android.text.TextUtils.ellipsize(f.name, android.text.TextPaint(paint), 330f, android.text.TextUtils.TruncateAt.END).toString()
        var wide = paint.measureText(name)
        paint.textSize = 27f
        if (status != null) wide = maxOf(wide, paint.measureText(status))
        val w = wide + 88 + 34 + if (f.host) 34 else 0
        val r = RectF(TAG_W / 2f - w / 2, TAG_H - 96f, TAG_W / 2f + w / 2, TAG_H - 4f)
        paint.style = Paint.Style.FILL
        paint.color = 0xD917141D.toInt()
        c.drawRoundRect(r, 46f, 46f, paint)
        drawFace(c, f, r.left + 46, r.centerY(), 37f)
        paint.typeface = medium
        paint.textAlign = Paint.Align.LEFT
        paint.color = 0xFFF3EDE2.toInt()
        paint.textSize = if (status == null) 44f else 38f
        c.drawText(name, r.left + 96, (if (status == null) r.centerY() else r.top + 33) - (paint.ascent() + paint.descent()) / 2, paint)
        if (status != null) {
            paint.textSize = 27f
            paint.color = 0xFFF0B45A.toInt()
            c.drawText(status, r.left + 96, r.top + 68 - (paint.ascent() + paint.descent()) / 2, paint)
        }
        if (f.host) { paint.color = 0xFFF0B45A.toInt(); c.drawCircle(r.right - 32, r.centerY(), 9f, paint) }
        if (says in EMOJI) {
            paint.color = Color.WHITE
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 112f
            c.drawText(says!!, TAG_W / 2f, 72f - (paint.ascent() + paint.descent()) / 2, paint)
        } else if (says != null) {
            val ink = android.text.TextPaint(paint).apply { color = 0xFF17141D.toInt(); textSize = 34f; textAlign = Paint.Align.LEFT; typeface = medium }
            val text = android.text.StaticLayout.Builder.obtain(says, 0, says.length, ink, TAG_W - 80).setMaxLines(3).setEllipsize(android.text.TextUtils.TruncateAt.END).setIncludePad(false).build()
            var widest = 0f
            for (i in 0 until text.lineCount) widest = maxOf(widest, text.getLineWidth(i))
            val top = TAG_H - 96f - 12 - text.height - 24
            paint.color = 0xF5F3EDE2.toInt()
            c.drawRoundRect(RectF(TAG_W / 2f - widest / 2 - 28, top, TAG_W / 2f + widest / 2 + 28, top + text.height + 24), 26f, 26f, paint)
            c.save()
            c.translate(TAG_W / 2f - widest / 2, top + 12)
            text.draw(c)
            c.restore()
        }
        QuestNative.guestTag(p.slot, b)
        b.recycle()
    }

    // ---- joining and leaving ----

    fun join(code: String) = ask { repository.join(code) }

    private fun ask(what: suspend () -> PartyError?) {
        if (busy) return
        waiting = true
        note = null
        onChange?.invoke()
        scope.launch {
            val error = what()
            waiting = false
            note = error?.let { context.getString(it.messageRes) }
            if (error == null) party?.let { QuestVr.watchParty?.invoke(it) }
            onChange?.invoke()
        }
    }

    fun leave() { note = null; repository.leave() }
    fun end() { note = null; repository.end() }

    /** Leaves and then does [then], so that what it does stays here. A party takes a pause for everybody's. */
    fun leaveThen(then: () -> Unit) {
        if (party == null) return then()
        scope.launch {
            repository.leave()
            kotlinx.coroutines.withTimeoutOrNull(5_000) { repository.state.first { it.party == null } }
            then()
        }
    }

    companion object {
        const val SLOTS = 9
        const val WAVE = "\uD83D\uDC4B"
        private const val TAG_W = 640
        private const val TAG_H = 240
        val EMOJI = listOf(WAVE, "\uD83D\uDE02", "\u2764\uFE0F", "\uD83D\uDE2E", "\uD83D\uDC4F")
        private val COLORS = intArrayOf(0xFFE0564A.toInt(), 0xFF4A8FE0.toInt(), 0xFFE0A83A.toInt(), 0xFF4FB477.toInt(), 0xFFA766D6.toInt(), 0xFF35B3B8.toInt(), 0xFFE07AA8.toInt())
    }
}
