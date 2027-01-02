package com.nuvio.tv.quest

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.sin
import kotlin.random.Random
import org.json.JSONArray

/** The places, the seat in each, and how the viewer likes the room. All of it is kept for next time. */
class QuestRoom(private val context: Context) {
    class Seat(val x: Float, val z: Float, val name: String, val y: Float = 0f)
    class Place(val key: String, val name: String, val sound: String, val best: Int, val wings: Boolean, val theater: Boolean, val seats: List<Seat>, private val screen: FloatArray, val free: Boolean) {
        var thumb: Bitmap? = null

        /** What the screen looks like from a seat, at screen size [size]. */
        fun view(i: Int, size: Int): View {
            val s = seats[i]
            val k = screen.getOrElse(4 + size) { 1f }
            val w = screen[0] * k
            val h = screen[1] * k
            val far = (s.z - screen[3]).coerceAtLeast(0.5f)
            val eye = s.y + 1.2f
            fun deg(a: Float) = Math.toDegrees(atan(a / far).toDouble()).toFloat()
            val wide = deg(w / 2 - s.x) + deg(w / 2 + s.x)
            val aside = deg(abs(s.x))
            val top = deg(screen[2] + h / 2 - eye)
            val near = far < 0.45f * w || top > 50f || deg(screen[2] - eye) > 35f
            // The limits cinema designers work with: how far to the side, how steep, and how much of the view it fills.
            return View(
                wide.toInt(),
                when {
                    theater && near -> Fit.TOO_CLOSE
                    theater && aside > 45f -> Fit.TOO_FAR_ASIDE
                    wide in 36f..80f && aside <= 30f && top <= 40f && far >= 0.6f * w -> Fit.GREAT
                    else -> Fit.FINE
                },
            )
        }

        /** Spots beside a seat that has no seats next to it: both sides of the truck bed. */
        fun extra(seat: Int): List<Seat> = if (key == "drive" && seat == 0) listOf(Seat(0.68f, -0.02f, ""), Seat(-0.68f, -0.02f, "")) else emptyList()
    }

    enum class Fit { GREAT, FINE, TOO_CLOSE, TOO_FAR_ASIDE; val good get() = this == GREAT || this == FINE }
    class View(val degrees: Int, val fit: Fit)

    fun view(i: Int): View = place.view(i, size)

    private val prefs = context.getSharedPreferences("quest_vr", Context.MODE_PRIVATE)
    private val work = Executors.newSingleThreadExecutor()
    val places: List<Place> = runCatching { read() }.onFailure { Log.e("NuvioVR", "places", it) }.getOrDefault(emptyList())

    var index = places.indexOfFirst { it.key == prefs.getString("place", "giant") }.coerceAtLeast(0)
        private set
    val place: Place get() = places[index]
    var seat = savedSeat(index)
        private set

    var size by Kept("size", 1)
    var format by Kept("format", 0)
    var sides by Kept("sides", 1)
    var rumble by Kept("rumble", 0)
    var lights by Kept("lights", 1)
    var dim by Kept("dim", 10)
    var glow by Kept("glow", 10)
    var warm by Kept("warm", 0)
    var sharp by Kept("sharp", 1)
    var sound by Kept("sound", 1)
    var timing by Kept("timing", 0)
    /** What shows of friends in the theater: 0 names and messages, 1 names when they come or are looked at, 2 nothing. */
    var names by Kept("names", 0)
    /** How the viewer sits: 0 upright, 1 relaxed, 2 leaning far back. */
    var posture by Kept("posture", 0)
    /** Taller or shorter, in steps of 2 cm. */
    var eyes by Kept("eyes", 0)
    var crowd by Kept("crowd", 0)
    var contrast by Kept("contrast", 10)
    var colour by Kept("colour", 10)
    var curve by Kept("curve", 0)
    var lift by Kept("lift", 0)
    /** The hand that points: 0 left, 1 right. The other one takes over with a press of its trigger. */
    var hand by Kept("hand", 1)
    /** A small tap in the hand for every press. */
    var ticks by Kept("ticks", 1)
    /** Steady quality on the original Quest: a trial, off until it is switched on. */
    var steady by Kept("steady", 0)
    /** Why the theater last stopped by itself, and when; empty: it never did. */
    val stopped: String get() = prefs.getString("stopped", "").orEmpty()
    /** The tablet while a film is on: 0 a small one, 1 the whole one. */
    var filmPanel by Kept("film_panel", 0)
    /** 0: the tablets put themselves away during a film; 1: they stay. */
    var stay by Kept("stay", 0)
    /** The thumbstick doesn't change the seat while a film plays. */
    var seatLock by Kept("seat_lock", 0)
    /** How many seconds a film goes back after a break; 0: none. */
    var replay by Kept("replay", 8)
    /** Pinned places and saved setups. */
    val setups = QuestSetups(prefs)
    var lying = false
        private set

    var onChange: (() -> Unit)? = null

    /** The viewer sits somewhere else now; true: in another place. */
    var onMoved: ((Boolean) -> Unit)? = null

    private inner class Kept(private val key: String, private val normal: Int) {
        operator fun getValue(me: QuestRoom, p: kotlin.reflect.KProperty<*>): Int = prefs.getInt(key, normal)
        operator fun setValue(me: QuestRoom, p: kotlin.reflect.KProperty<*>, v: Int) {
            prefs.edit().putInt(key, v).apply()
            push()
        }
    }

    private fun read(): List<Place> {
        val list = JSONArray(asset("rooms.json").decodeToString())
        return List(list.length()) { i ->
            val o = list.getJSONObject(i)
            val s = o.getJSONArray("seats")
            Place(
                o.getString("key"), o.getString("name"), o.optString("amb"), o.getInt("best"), o.optBoolean("wing"), o.optBoolean("chair"),
                List(s.length()) { k -> s.getJSONArray(k).let { Seat(it.getDouble(0).toFloat(), it.getDouble(2).toFloat(), it.getString(3), it.getDouble(1).toFloat()) } },
                o.getJSONArray("scr").let { q -> FloatArray(q.length()) { q.getDouble(it).toFloat() } }, o.optBoolean("free"),
            )
        }
    }

    private fun asset(name: String): ByteArray = context.assets.open("vr/$name").use { it.readBytes() }

    /** How this place is right now, as it would be saved. */
    fun setup() = QuestSetups.Setup(place.seats[seat].name, glow, lights, crowd, sound, size, curve)

    private fun take(s: QuestSetups.Setup) {
        prefs.edit().putInt("glow", s.glow).putInt("lights", s.lights).putInt("crowd", s.crowd).putInt("sound", s.sound).putInt("size", s.size).putInt("curve", s.curve).apply()
        push()
    }

    fun saveSetup() {
        if (setups.profile == null) return
        setups.save(place.key, setup())
        setups.applied = true
        onChange?.invoke()
    }

    /**
     * The launcher's profile, or another one: its own pins and setups from now on. The first one since the app started
     * comes into the place as it saved it, whoever was here last; later ones aren't moved.
     */
    fun profile(id: Int) {
        val first = setups.profile == null
        setups.profile = id
        if (first) {
            val own = setups.applied ?: (setups.saved(place.key) != null)
            if (!own) setups.usual = setup()
            val was = seat
            enter(own)
            soundChanged()
            if (seat != was) { QuestNative.seat(seat); onMoved?.invoke(false) }
        }
        onChange?.invoke()
    }

    /** Forgets this place's setup: the place's best seat, and everything else as it usually is. */
    fun resetSetup() {
        if (setups.profile == null) return
        setups.save(place.key, null)
        take(setups.usual ?: NORMAL)
        setups.applied = false
        soundChanged()
        sit(place.best)
        onChange?.invoke()
    }

    /** The saved seat isn't there any more: [onMissing] is told its name, and the best seat is taken instead. */
    var onMissing: ((String) -> Unit)? = null

    private fun savedSeat(i: Int): Int = places.getOrNull(i)?.let { prefs.getInt("seat_${it.key}", it.best).takeIf { s -> s in it.seats.indices } ?: it.best } ?: 0

    /** The surfaces, the seats, the room to start in, then the small pictures for the tablet. */
    fun load() {
        push()
        work.execute {
            listOf("texA" to 30, "texN" to 30, "cards" to 12).forEachIndexed { which, (name, layers) ->
                runCatching {
                    val b = asset("$name.webp").let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    val out = ByteBuffer.allocate(b.width * b.height * 4)
                    b.copyPixelsToBuffer(out)
                    b.recycle()
                    QuestNative.texture(which, layers, 512, out.array())
                }.onFailure { Log.e("NuvioVR", name, it) }
            }
            runCatching { QuestNative.people(asset("people.nvr")) }.onFailure { Log.e("NuvioVR", "people", it) }
            runCatching { QuestNative.seats(asset("seats.nvr")) }.onFailure { Log.e("NuvioVR", "seats", it) }
            if (places.isNotEmpty()) send(index, seat)
            android.os.Handler(context.mainLooper).post { onMoved?.invoke(true) }
            places.forEach { p -> p.thumb = runCatching { asset("th_${p.key}.jpg").let { BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull() }
            android.os.Handler(context.mainLooper).post { onChange?.invoke() }
        }
    }

    private fun send(i: Int, s: Int) {
        runCatching { QuestNative.room(asset("${places[i].key}.nvr"), s) }.onFailure { Log.e("NuvioVR", "room", it) }
    }

    fun go(i: Int) {
        if (i == index || i !in places.indices) return
        val own = setups.applied == true
        if (!own) setups.usual = setup()
        index = i
        enter(own)
        prefs.edit().putString("place", place.key).apply()
        val s = seat
        work.execute { if (i == index) { send(i, s); android.os.Handler(context.mainLooper).post { if (i == index) onMoved?.invoke(true) } } }
        startSound()
        onChange?.invoke()
    }

    /**
     * Takes the seat of the place that was come to. A place with a setup of its own comes back that way; after it, the
     * other places are as they were. [own]: a setup was in force until now.
     */
    private fun enter(own: Boolean) {
        before = -1
        val mine = setups.saved(place.key)
        val there = mine?.let { m -> place.seats.indexOfFirst { it.name == m.seat } }
        seat = if (there != null && there >= 0) there else if (mine != null) place.best else savedSeat(index)
        if (there == -1) mine?.let { onMissing?.invoke(it.seat) }
        (mine ?: if (own) setups.usual else null)?.let { take(it) }
        setups.applied = mine != null
        prefs.edit().putInt("seat_${place.key}", seat).apply()
    }

    fun surprise() = go((places.indices - index).random())

    /** The seat to go back to for a few seconds after moving, or -1. Moves that follow each other count as one. */
    private var before = -1
    var movedAt = 0L
        private set
    val undo: Int? get() = before.takeIf { it in place.seats.indices && it != seat && android.os.SystemClock.uptimeMillis() - movedAt < 5_000 }

    fun undoSeat() { undo?.let { sit(it); before = -1 } }

    fun sit(i: Int) {
        if (i == seat || i !in place.seats.indices) return
        if (undo == null) before = seat
        movedAt = android.os.SystemClock.uptimeMillis()
        seat = i
        prefs.edit().putInt("seat_${place.key}", i).apply()
        QuestNative.seat(i)
        onMoved?.invoke(false)
        onChange?.invoke()
    }

    /** The next seat that way: [dx] right, [dz] back. */
    fun step(dx: Int, dz: Int) {
        val here = place.seats[seat]
        var best = -1
        var least = Float.MAX_VALUE
        place.seats.forEachIndexed { i, q ->
            val x = q.x - here.x
            val z = q.z - here.z
            val along = x * dx + z * dz
            if (along >= 0.2f && view(i).fit.good) {
                val d = along + (kotlin.math.abs(x * dz) + kotlin.math.abs(z * dx)) * 2.5f
                if (d < least) { least = d; best = i }
            }
        }
        if (best >= 0) sit(best)
    }

    fun row(back: Boolean): Int {
        val good = place.seats.indices.filter { view(it).fit.good }.ifEmpty { place.seats.indices.toList() }
        val z = good.map { place.seats[it].z }.let { if (back) it.max() else it.min() }
        return good.minBy { kotlin.math.abs(place.seats[it].x) + kotlin.math.abs(place.seats[it].z - z) * 99 }
    }

    /** Puts the viewer in the seat again; [lie] tips the room back, to watch lying down. */
    fun recenter(lie: Boolean) {
        lying = lie
        QuestNative.recenter(lie)
        onChange?.invoke()
    }

    fun push() {
        QuestBass.delayMs = 280L + timing * 40L
        QuestNative.names(names)
        QuestNative.crowd(crowd)
        QuestNative.posture(DOWN[posture.coerceIn(0, 2)] + eyes * 0.02f, BACK[posture.coerceIn(0, 2)])
        QuestNative.look(0.6f + contrast * 0.04f, colour * 0.1f, curve, lift * 0.25f)
        QuestNative.options(size, format, sides, rumble, lights == 1, 0.25f + dim * 0.075f, glow / 10f, warm / 10f, sharp == 1)
        QuestNative.steady(steady == 1)
    }

    fun keepStop(why: String) {
        val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date())
        prefs.edit().putString("stopped", "$date: $why").apply()
    }

    // ---- the room's own quiet sound ----

    private var track: AudioTrack? = null
    private var awake = false

    fun resume() { awake = true; startSound() }
    fun pause() { awake = false; stopSound() }
    fun soundChanged() { startSound() }

    private fun stopSound() {
        val t = track ?: return
        track = null
        runCatching { t.stop(); t.release() }
    }

    private fun startSound() {
        stopSound()
        if (!awake || sound == 0 || places.isEmpty()) return
        val kind = place.sound
        Thread {
            val samples = make(kind) ?: return@Thread
            runCatching {
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * 2).build()
                t.write(samples, 0, samples.size)
                t.setLoopPoints(0, samples.size / 2, -1)
                android.os.Handler(context.mainLooper).post {
                    if (awake && sound == 1 && place.sound == kind && track == null) { track = t; t.play() } else t.release()
                }
            }.onFailure { Log.w("NuvioVR", "room sound", it) }
        }.start()
    }

    private fun make(kind: String): ShortArray? {
        val n = RATE * 8
        val left = FloatArray(n)
        val right = FloatArray(n)
        val r = Random(kind.hashCode())
        fun noise(cut: Float, level: Float, low: Float = 0f, swell: Float = 0f) {
            for (side in arrayOf(left, right)) {
                var a = 0f; var b = 0f
                val ka = (1 - kotlin.math.exp(-2 * PI * cut / RATE)).toFloat()
                val kb = (1 - kotlin.math.exp(-2 * PI * low / RATE)).toFloat()
                val fade = RATE // The end runs into the start
                val raw = FloatArray(n + fade) { a += (r.nextFloat() * 2 - 1 - a) * ka; b += (a - b) * kb; if (low > 0) a - b else a }
                for (i in 0 until n) {
                    val v = if (i < fade) raw[i] * (i / fade.toFloat()) + raw[n + i] * (1 - i / fade.toFloat()) else raw[i]
                    side[i] += v * level * (1 + swell * sin(2 * PI * i / n).toFloat())
                }
            }
        }
        fun chirps(hz: Float, every: Float, pan: Float, level: Float) {
            var t = every * 0.3f
            while (t < 7.6f) {
                for (k in 0..2) {
                    val at = ((t + k * 0.055f) * RATE).toInt()
                    for (i in 0 until (RATE * 0.03f).toInt()) {
                        if (at + i >= n) break
                        val v = sin(2 * PI * hz * i / RATE).toFloat() * sin(PI * i / (RATE * 0.03)).toFloat() * level
                        left[at + i] += v * (1 - pan); right[at + i] += v * (1 + pan)
                    }
                }
                t += every
            }
        }
        fun hum(hz: Double, level: Float) { for (i in 0 until n) { val v = sin(2 * PI * kotlin.math.round(hz * 8) / 8 * i / RATE).toFloat() * level; left[i] += v; right[i] += v } }
        when (kind) {
            "hush" -> noise(160f, 0.10f)
            "rain" -> { noise(5000f, 0.035f, 900f); noise(420f, 0.10f, swell = 0.2f) }
            "crickets" -> { noise(300f, 0.05f); chirps(4300f, 0.83f, -0.7f, 0.010f); chirps(4750f, 1.07f, 0.6f, 0.008f) }
            "night" -> { noise(240f, 0.06f, swell = 0.3f); noise(1200f, 0.006f, 300f, 0.6f); chirps(4500f, 1.9f, 0.8f, 0.004f) }
            "forest" -> { noise(500f, 0.07f, swell = 0.35f); chirps(3900f, 1.31f, 0.8f, 0.007f) }
            "city" -> { noise(260f, 0.12f, swell = 0.25f); noise(1800f, 0.012f, 500f, 0.5f); hum(59.0, 0.006f) }
            "cave" -> { noise(140f, 0.12f, swell = 0.3f); var t = 0.4f; while (t < 7.2f) { val at = (t * RATE).toInt(); val hz = 900 + r.nextInt(900); val p = r.nextFloat() * 1.6f - 0.8f
                for (i in 0 until (RATE * 0.5f).toInt()) { if (at + i >= n) break; val v = (sin(2 * PI * hz * i / RATE) * kotlin.math.exp(-i / (RATE * 0.045))).toFloat() * 0.02f; left[at + i] += v * (1 - p); right[at + i] += v * (1 + p) }; t += 0.7f + r.nextFloat() * 1.5f } }
            "space" -> { noise(110f, 0.16f); hum(48.0, 0.012f); hum(72.0, 0.006f) }
            "sea" -> { noise(240f, 0.20f, swell = 0.6f); noise(900f, 0.02f, 200f, 0.6f) }
            "breeze" -> { noise(420f, 0.07f, swell = 0.5f); chirps(3300f, 2.6f, 0.5f, 0.005f) }
            else -> return null
        }
        return ShortArray(n * 2) { i -> ((if (i % 2 == 0) left else right)[i / 2] * 32767 * 0.6f).toInt().coerceIn(-32768, 32767).toShort() }
    }

    companion object {
        /** A place nobody changed anything in. */
        val NORMAL = QuestSetups.Setup("", 10, 1, 0, 1, 1, 0)
        private const val RATE = 24_000

        // Leaning back in a theater seat lowers the eyes by 5 to 15 cm and takes them back by 5 to 25.
        private val DOWN = floatArrayOf(0f, -0.07f, -0.14f)
        private val BACK = floatArrayOf(0f, 0.08f, 0.20f)
    }
}
