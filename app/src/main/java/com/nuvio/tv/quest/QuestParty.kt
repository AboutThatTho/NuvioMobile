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
 * too say which seat they took and send reactions, over the party's own channel (`vr`; other apps pass it by).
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
    private val reactions = HashMap<String, String>()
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
                if (p == null) { seatsInVr.clear(); reactions.clear() }
                seat()
                if (p != null && friends.map { it.id to it.here } != before) tell(null, 1200)
                onChange?.invoke()
            }
        }
        scope.launch { repository.vr.collect(::heard) }
    }

    // ---- from and to the others in VR ----

    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull

    private fun heard(o: JsonObject) {
        val id = o.text("member_id") ?: return
        if (friends.none { it.id == id && !it.me }) return
        val place = o.text("place")
        val seat = (o["seat"] as? JsonPrimitive)?.intOrNull
        if (place != null && seat != null && room.places.any { it.key == place && seat in it.seats.indices }) seatsInVr[id] = Where(place, seat)
        o.text("react")?.takeIf { it in REACTIONS }?.let { show(id, it) }
        seat()
    }

    /** Tells the others in VR where the viewer sits, after a moment, so that a walk along a row is told once. */
    private fun tell(react: String?, after: Long) {
        val p = party ?: return
        val o = buildJsonObject {
            put("member_id", p.memberId)
            put("place", room.place.key)
            put("seat", room.seat)
            react?.let { put("react", it) }
        }
        if (react != null) { repository.sendVr(o); return }
        told?.cancel()
        told = scope.launch { delay(after); repository.sendVr(o) }
    }

    /** The viewer moved, or went to another place. */
    fun moved(newPlace: Boolean) {
        if (newPlace) placed.values.forEach { it.seat = -2 }
        seat()
        tell(null, 1200)
    }

    fun react(what: String) {
        if (pretend) friends.firstOrNull()?.let { show(it.id, what) }
        tell(what, 0)
    }

    private fun show(id: String, what: String) {
        reactions[id] = what
        placed[id]?.let { if (what == WAVE) QuestNative.guestWave(it.slot, true) else QuestNative.guestWave(it.slot, false) }
        seat()
        scope.launch {
            delay(4200)
            if (reactions[id] == what) { reactions.remove(id); seat() }
        }
    }

    // ---- seats ----

    /** Gives everybody a seat: their own if they are in this place too, otherwise the nearest free one beside the viewer. */
    private fun seat() {
        if (room.places.isEmpty()) return
        val others = friends.filter { !it.me && it.here }.take(SLOTS)
        val gone = placed.keys - others.map { it.id }.toSet()
        gone.forEach { id -> placed.remove(id)?.let { QuestNative.guest(it.slot, false, 0, 0f, 0f, 0f, 0f, 0f, 0f, 0, -1) } }
        val spots = room.place.seats
        val taken = hashSetOf(room.seat)
        val given = HashMap<String, Int>()
        others.forEach { f -> seatsInVr[f.id]?.takeIf { it.place == room.place.key && it.seat !in taken }?.let { given[f.id] = it.seat; taken += it.seat } }
        val me = spots[room.seat]
        val extra = room.place.extra(room.seat)
        others.filter { it.id !in given }.forEach { f ->
            val before = placed[f.id]?.seat
            val best = (if (before != null && before in spots.indices && before !in taken && score(me, spots[before], false) < 3f) before else null)
                ?: extra.indices.map { -10 - it }.firstOrNull { it !in taken }
                ?: spots.indices.filter { it !in taken }.minByOrNull { score(me, spots[it], room.place.theater) } ?: return@forEach
            given[f.id] = best
            taken += best
        }
        others.forEach { f ->
            val at = given[f.id]
            val p = placed.getOrPut(f.id) { Place((0 until SLOTS).first { s -> placed.values.none { it.slot == s } }) }
            if (at == null) { if (p.seat != -2) { p.seat = -2; QuestNative.guest(p.slot, false, 0, 0f, 0f, 0f, 0f, 0f, 0f, 0, -1) }; return@forEach }
            if (at != p.seat) {
                p.seat = at
                val s = if (at >= 0) spots[at] else extra[-10 - at]
                val c = colorOf(f)
                QuestNative.guest(p.slot, true, if (at >= 0) at else -1, s.x, s.y, s.z, linear(Color.red(c)), linear(Color.green(c)), linear(Color.blue(c)), (f.id.hashCode() ushr 3) and 7, if (at < 0) 1 else -1)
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
        val react = reactions[f.id]
        val key = "${f.name}|$status|$react|${f.host}|${f.picture}"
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
        if (react != null) {
            paint.color = Color.WHITE
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 112f
            c.drawText(EMOJI.getValue(react), TAG_W / 2f, 72f - (paint.ascent() + paint.descent()) / 2, paint)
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

    companion object {
        const val SLOTS = 9
        const val WAVE = "wave"
        private const val TAG_W = 640
        private const val TAG_H = 240
        val EMOJI = linkedMapOf(WAVE to "\uD83D\uDC4B", "laugh" to "\uD83D\uDE02", "love" to "\u2764\uFE0F", "wow" to "\uD83D\uDE2E", "clap" to "\uD83D\uDC4F")
        val REACTIONS = EMOJI.keys
        private val COLORS = intArrayOf(0xFFE0564A.toInt(), 0xFF4A8FE0.toInt(), 0xFFE0A83A.toInt(), 0xFF4FB477.toInt(), 0xFFA766D6.toInt(), 0xFF35B3B8.toInt(), 0xFFE07AA8.toInt())
    }
}
