package com.nuvio.tv.thor.theater

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** How much the audience moves on its own: not at all, a little (the default), or more. */
enum class IdleMotion(val label: String, val bigAtOnce: Int) { Off("Off", 0), Subtle("Subtle", 1), Expressive("Expressive", 2) }

/**
 * An idle pose, in the person's own units: [dx]/[dy] move head and shoulders (the seat, tag and touch target stay
 * put), [tilt] turns the head about the neck (0, 62), [side]/[up] raise one arm (eating, drinking, waving), [both] raises
 * both (a stretch), [wave] rocks the raised hand.
 */
data class IdlePose(
    val dx: Float = 0f, val dy: Float = 0f, val tilt: Float = 0f,
    val side: Int = 0, val up: Float = 0f, val both: Float = 0f, val wave: Float = 0f,
    /** Solo: the popcorn tub (-1) or the drink (1) is in the hand, lifted this far (0-1). */
    val prop: Int = 0, val propLift: Float = 0f, val propTilt: Float = 0f,
) {
    companion object { val NONE = IdlePose() }
}

/**
 * The room's one scheduler for idle motion: everyone breathes on their own rhythm, adjusts their head, shifts in the
 * seat, eats popcorn, sips a drink and now and then stretches, each on deadlines of their own (seeded by member id and
 * session, so the same party moves the same way on every Thor, yet nothing is sent over the party channel). At most
 * [IdleMotion.bigAtOnce] big gestures at a time; reactions and throws win; nothing while waiting or away (away for 90 s,
 * they nod off). A new arrival waves after their entrance. Read in the draw phase with the room's clock.
 */
/**
 * What's happening in the film, read from its light, for the audience to react to: a sudden flash, a cut that throws
 * the light to the other side, and long dark, quiet stretches (they lean in). Fed once per frame; nothing is sent over
 * the party channel (every Thor sees the same film, so everyone reacts alike anyway).
 */
class FilmCues {
    var flashAt = Long.MIN_VALUE
    var cutAt = Long.MIN_VALUE
    var cutSide = 0f
    /** 0–1: leaning in during a long dark stretch. */
    var leanIn = 0f
    private var fast = -1f
    private var slow = 0f
    private var balance = 0f
    private var darkSince = Long.MIN_VALUE
    private var last = 0L

    fun observe(l: FilmLight, now: Long) {
        val n = l.edge.size
        var left = 0f; var right = 0f
        l.edge.forEachIndexed { i, c -> val y = c.red * 0.3f + c.green * 0.59f + c.blue * 0.11f; if (i < n / 2) left += y else right += y }
        val b = if (left + right > 0.05f) ((right - left) / (left + right)).coerceIn(-1f, 1f) else 0f
        val k = l.k
        if (fast < 0f || now < last) { fast = k; slow = k; balance = b; last = now; return }
        val dt = (now - last).coerceIn(1L, 100L).toFloat()
        last = now
        fast += (k - fast) * (1f - exp(-dt / 60f))
        slow += (k - slow) * (1f - exp(-dt / 1_500f))
        // A flash: suddenly much brighter than the last second and a half.
        if (fast > slow * 1.6f && fast - slow > 0.25f && (flashAt == Long.MIN_VALUE || now - flashAt > 2_500L)) flashAt = now
        // A cut that moves the light to the other side of the picture: a glance that way.
        if (abs(b - balance) > 0.5f && k > 0.1f && (cutAt == Long.MIN_VALUE || now - cutAt > 3_000L)) { cutAt = now; cutSide = if (b > balance) 1f else -1f }
        balance += (b - balance) * (1f - exp(-dt / 400f))
        // Dark and quiet for 4 s: leaning in; back when it brightens.
        if (slow < 0.12f) { if (darkSince == Long.MIN_VALUE) darkSince = now } else if (slow > 0.2f) darkSince = Long.MIN_VALUE
        val target = if (darkSince != Long.MIN_VALUE && now - darkSince > 4_000L) 1f else 0f
        leanIn += (target - leanIn) * (1f - exp(-dt / 1_200f))
    }
}

class RoomIdle(private val session: Long, var mode: IdleMotion = IdleMotion.Subtle) {
    /** The film, as the audience reacts to it (see [FilmCues]). */
    val cues = FilmCues()

    private enum class Big(val ms: Long) { Eat(1_800L), Sip(2_200L), Stretch(2_400L) }

    private class Viewer(val id: String, seed: Long, now: Long) {
        val random = java.util.Random(seed)
        val breathPeriod = 3_800L + Math.floorMod(seed, 1_601L)
        val breathPhase = Math.floorMod(seed ushr 12, breathPeriod)
        var nextHead = now + between(15_000, 40_000)
        var headAt = Long.MIN_VALUE; var headSide = 1f
        var nextShift = now + between(45_000, 120_000)
        var shiftAt = Long.MIN_VALUE; var shiftFrom = 0f; var shiftTo = 0f
        var nextEat = now + between(60_000, 180_000)
        var nextSip = now + between(90_000, 240_000)
        var nextStretch = now + between(300_000, 600_000)
        var big: Big? = null; var bigAt = Long.MIN_VALUE; var bigSide = 1
        var lookAt = Long.MIN_VALUE; var lookSide = 0f
        var awaySince = Long.MIN_VALUE
        var flinchAt = Long.MIN_VALUE

        fun between(a: Int, b: Int): Long = (a + random.nextInt(b - a + 1)).toLong()
    }

    private val viewers = LinkedHashMap<String, Viewer>()
    private var lastPulse = 0f
    private var flinchArmed = true
    private var lastFlinch = Long.MIN_VALUE
    private var flinchRound = 0

    /** Who is in the room now, and the 4D pulse (Expressive: a big hit makes one viewer flinch). */
    fun update(guests: List<Guest>, now: Long, pulse: Float = 0f) {
        // Departures: their queued gestures go with them.
        val ids = guests.mapTo(HashSet()) { it.id }
        viewers.keys.retainAll(ids)
        guests.forEach { g ->
            val v = viewers.getOrPut(g.id) { Viewer(g.id, (g.id.hashCode().toLong() and 0xffffffffL) xor session, now) }
            if (g.status == GuestStatus.Away) { if (v.awaySince == Long.MIN_VALUE) v.awaySince = now } else v.awaySince = Long.MIN_VALUE
        }
        if (mode == IdleMotion.Off) return
        val busy = viewers.values.count { it.big != null && now - it.bigAt < it.big!!.ms }
        var free = mode.bigAtOnce - busy
        for (g in guests) {
            val v = viewers[g.id] ?: continue
            if (v.big != null && now - v.bigAt >= v.big!!.ms) v.big = null
            val still = g.status != GuestStatus.Watching
            if (now >= v.nextHead) {
                if (!still) { v.headAt = now; v.headSide = if (v.random.nextBoolean()) 1f else -1f }
                v.nextHead = now + v.between(15_000, 40_000)
            }
            if (now >= v.nextShift) {
                if (!still) { v.shiftFrom = shiftNow(v, now); v.shiftTo = listOf(-5f, 0f, 5f).filter { it != v.shiftFrom }[v.random.nextInt(2)]; v.shiftAt = now }
                v.nextShift = now + v.between(45_000, 120_000)
            }
            fun due(next: Long, big: Big, reschedule: () -> Unit) {
                if (now < next) return
                if (still || v.big != null) { reschedule(); return }
                if (free <= 0) return postpone(v, big)
                v.big = big; v.bigAt = now; v.bigSide = if (g.me && guests.size == 1) (if (big == Big.Eat) -1 else 1) else if (v.random.nextBoolean()) 1 else -1
                free--
                reschedule()
            }
            due(v.nextEat, Big.Eat) { v.nextEat = now + v.between(60_000, 180_000) }
            due(v.nextSip, Big.Sip) { v.nextSip = now + v.between(90_000, 240_000) }
            due(v.nextStretch, Big.Stretch) { v.nextStretch = now + v.between(300_000, 600_000) }
        }
        // Someone nearby reacts: turn towards them for 750 ms (then not again for 8 s).
        guests.filter { it.reaction != null && it.reactedAt > 0L && now - it.reactedAt in 0L..200L }.forEach { r ->
            guests.forEach { g ->
                val v = viewers[g.id] ?: return@forEach
                if (g.id == r.id || g.status != GuestStatus.Watching) return@forEach
                val dc = r.seat % 5 - g.seat % 5; val dr = abs(r.seat / 5 - g.seat / 5)
                if (abs(dc) <= 1 && dr <= 1 && now - v.lookAt > 8_000L) { v.lookAt = now; v.lookSide = if (dc == 0) 0f else dc.toFloat() }
            }
        }
        // Expressive only: a rising 4D pulse over 0.8 makes one viewer flinch (3 px, 220 ms); rearmed under 0.3; 12 s apart.
        if (mode == IdleMotion.Expressive) {
            if (flinchArmed && pulse > 0.8f && lastPulse <= 0.8f && now - lastFlinch > 12_000L && guests.isNotEmpty()) {
                val pick = guests[Math.floorMod(flinchRound++ + session.toInt(), guests.size)]
                viewers[pick.id]?.flinchAt = now
                lastFlinch = now; flinchArmed = false
            }
            if (pulse < 0.3f) flinchArmed = true
        }
        lastPulse = pulse
    }

    private fun postpone(v: Viewer, big: Big) {
        val later = 3_000L + v.random.nextInt(5_001)
        when (big) {
            Big.Eat -> v.nextEat += later
            Big.Sip -> v.nextSip += later
            Big.Stretch -> v.nextStretch += later
        }
    }

    private fun shiftNow(v: Viewer, now: Long): Float {
        if (v.shiftAt == Long.MIN_VALUE) return 0f
        val p = ((now - v.shiftAt) / 1_400f).coerceIn(0f, 1f)
        return v.shiftFrom + (v.shiftTo - v.shiftFrom) * smooth(p)
    }

    /** For previews and tests: [id] starts [gesture] ("eat", "sip", "stretch", "head", "shift", "look") at [at]. */
    fun force(id: String, gesture: String, at: Long, side: Int = 1) {
        val v = viewers[id] ?: return
        when (gesture) {
            "eat" -> { v.big = Big.Eat; v.bigAt = at; v.bigSide = side }
            "sip" -> { v.big = Big.Sip; v.bigAt = at; v.bigSide = side }
            "stretch" -> { v.big = Big.Stretch; v.bigAt = at }
            "head" -> { v.headAt = at; v.headSide = side.toFloat() }
            "shift" -> { v.shiftFrom = 0f; v.shiftTo = 5f * side; v.shiftAt = at }
            "look" -> { v.lookAt = at; v.lookSide = side.toFloat() }
            "away" -> v.awaySince = at
        }
    }

    /**
     * [g]'s idle pose now. [reacting]: a reaction or throw is playing, which wins over everything but breathing.
     * [arrive]: their entrance ended at this time (they wave), or 0.
     */
    fun pose(g: Guest, now: Long, reacting: Boolean): IdlePose {
        if (mode == IdleMotion.Off) return IdlePose.NONE
        val v = viewers[g.id] ?: return IdlePose.NONE
        val breath = 1.5f * sin(2.0 * PI * Math.floorMod(v.breathPhase + now, v.breathPeriod) / v.breathPeriod).toFloat()
        var dy = breath
        var dx = 0f
        // Away for 90 s: nodding off (8 px lower over 2 s); back: straight up.
        if (v.awaySince != Long.MIN_VALUE) dy += 8f * smooth(((now - v.awaySince - 90_000L) / 2_000f).coerceIn(0f, 1f))
        val flinch = if (v.flinchAt != Long.MIN_VALUE && now - v.flinchAt in 0L..220L) 3f * sin(PI * (now - v.flinchAt) / 220.0).toFloat() else 0f
        dy += flinch
        if (reacting || g.status != GuestStatus.Watching) return IdlePose(dy = dy)
        dx += shiftNow(v, now)
        var tilt = 0f
        // Reacting to the film, each a moment apart (0–220 ms): a flinch at a flash, a glance after a cut, leaning in
        // during a long dark stretch. More in Expressive.
        val more = if (mode == IdleMotion.Expressive) 1.5f else 1f
        val delay = Math.floorMod(v.breathPhase, 221L)
        val cues = this.cues
        if (cues.flashAt != Long.MIN_VALUE) {
            val t = now - cues.flashAt - delay
            if (t in 0L..700L) { val e = bell(t / 700f, 0.12f, 0.4f); dy += 3.5f * more * e; tilt += 1.5f * more * e * (if (v.headSide > 0) 1f else -1f) }
        }
        if (cues.cutAt != Long.MIN_VALUE) {
            val t = now - cues.cutAt - delay
            if (t in 0L..1_000L) { val e = bell(t / 1_000f, 0.25f, 0.6f); tilt += 3f * more * cues.cutSide * e; dx += 2f * more * cues.cutSide * e }
        }
        dy -= 4f * more * cues.leanIn
        if (v.headAt != Long.MIN_VALUE && now - v.headAt in 0L..1_800L) {
            // 3 degrees over 900 ms, back over 900.
            val t = (now - v.headAt).toFloat()
            tilt += 3f * v.headSide * smooth(if (t < 900f) t / 900f else 1f - (t - 900f) / 900f)
        }
        if (v.lookAt != Long.MIN_VALUE && now - v.lookAt in 0L..750L) {
            val e = sin(PI * (now - v.lookAt) / 750.0).toFloat()
            tilt += 6f * v.lookSide * e
            dx += 4f * v.lookSide * e
        }
        // A new arrival waves twice in a second, after their 420 ms entrance.
        if (g.arrivedAt > 0L) {
            val t = now - g.arrivedAt - 420L
            if (t in 0L..1_000L) {
                val p = t / 1_000f
                return IdlePose(dx = dx, dy = dy, tilt = tilt, side = 1, up = 0.85f * bell(p, 0.15f, 0.85f), wave = 14f * sin(2 * PI * 2 * p).toFloat())
            }
        }
        val big = v.big
        if (big != null) {
            val t = (now - v.bigAt).toFloat()
            if (t in 0f..big.ms.toFloat()) {
                val solo = g.me
                return when (big) {
                    // Reach down, lift to the mouth, hold, lower.
                    Big.Eat -> { val e = bell(t / 1_800f, 0.3f, 0.72f); IdlePose(dx, dy + 2f * e, tilt - 2f * v.bigSide * e, v.bigSide, 0.74f * e, prop = if (solo) -1 else 0, propLift = e) }
                    // Lift and tip the drink 12 degrees, back over 2.2 s.
                    Big.Sip -> { val e = bell(t / 2_200f, 0.3f, 0.7f); IdlePose(dx, dy, tilt, v.bigSide, 0.78f * e, prop = if (solo) 1 else 0, propLift = e, propTilt = 12f * e) }
                    // Both arms half up for 2.4 s.
                    Big.Stretch -> { val e = bell(t / 2_400f, 0.25f, 0.75f); IdlePose(dx, dy - 2f * e, tilt, both = 0.5f * e) }
                }
            }
        }
        return IdlePose(dx = dx, dy = dy, tilt = tilt)
    }

    private fun smooth(p: Float): Float { val t = p.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

    /** Up by [rise], held until [fall], down by the end. */
    private fun bell(p: Float, rise: Float, fall: Float): Float = when {
        p < 0f || p > 1f -> 0f
        p < rise -> smooth(p / rise)
        p < fall -> 1f
        else -> 1f - smooth((p - fall) / (1f - fall))
    }
}
