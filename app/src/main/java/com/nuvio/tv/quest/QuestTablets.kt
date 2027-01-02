package com.nuvio.tv.quest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.R
import com.nuvio.tv.core.media.SleepTimer
import com.nuvio.tv.core.party.PARTY_CODE_ALPHABET
import com.nuvio.tv.core.party.PARTY_CODE_LENGTH
import com.nuvio.tv.core.party.formatPartyCode
import com.nuvio.tv.ui.navigation.Screen
import kotlin.math.hypot

/**
 * The tablets floating by the viewer: the controls in front ([MAIN]), the launcher's side menu to their left ([MENU]),
 * and a keyboard that comes up when a text box is being typed in ([KEYS]). Drawn by hand and pointed at with the
 * controllers. They put themselves away when a film has been playing for a while.
 */
class QuestTablets(private val activity: QuestVrActivity, private val room: QuestRoom, private val party: QuestParty) {
    private class Spot(val at: RectF, val id: Int, val drag: ((Float) -> Unit)? = null, val press: (Float) -> Unit)

    private inner class Tablet(val index: Int, val w: Int, val h: Int, val meters: Float, val draw: (Canvas) -> Unit) {
        val bitmap: Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val spots = ArrayList<Spot>()
        var hover = -1
        var held: Spot? = null
        var shown = false
        var stale = true

        /** What is pointed at; a point in the gap between two keys counts for the nearer one. */
        fun spotAt(x: Float, y: Float): Spot? = spots.lastOrNull { it.at.contains(x, y) }
            ?: spots.map { it to hypot(x - x.coerceIn(it.at.left, it.at.right), y - y.coerceIn(it.at.top, it.at.bottom)) }.filter { it.second < 14f }.minByOrNull { it.second }?.first

        fun redraw() {
            stale = false
            spots.clear()
            bitmap.eraseColor(0)
            val c = Canvas(bitmap)
            fill(c, RectF(0f, 0f, w.toFloat(), h.toFloat()), 40f, PANEL)
            draw(c)
            QuestNative.tablet(index, bitmap, meters)
        }
    }

    private enum class Page(val title: Int, val tab: Boolean = true) { PLACES(R.string.quest_tab_places), SEAT(R.string.quest_tab_seat), PICTURE(R.string.quest_tab_picture), COMFORT(R.string.quest_tab_comfort), PARTY(R.string.quest_tab_party), CONTROLS(R.string.quest_tab_controls), MOVIE(R.string.quest_movie, tab = false), CHECK(R.string.quest_check, tab = false), CAPTIONS(R.string.quest_captions_title, tab = false) }

    private val main: Tablet = Tablet(MAIN, 1200, 900, 0.92f, ::paintMain)
    /** In the same spot as [main]: the small one for while a film is on. */
    private val bar: Tablet = Tablet(MAIN, 1200, 300, 0.92f, ::paintBar)
    private val menu: Tablet = Tablet(MENU, 520, 900, 0.40f, ::paintMenu)
    private val keys: Tablet = Tablet(KEYS, 1400, 560, 1.0f, ::paintKeys)
    private val hint: Tablet = Tablet(HINT, 760, 150, 0.62f, ::paintHint)
    private val note: Tablet = Tablet(NOTE, 560, 110, 0.42f, ::paintNote)
    private val all = listOf(main, bar, menu, keys, hint, note)
    /** The seat pointed at in the room itself, or -1. */
    private var aimed = -1
    private var page = Page.PLACES
    private var menuTop = 0
    private val handler = Handler(Looper.getMainLooper())
    private val audio = activity.getSystemService(AudioManager::class.java)
    private var open = true
    private var typing = false
    private var lastTouch = now()
    private var playing = false
    private var battery = -1
    private var charging = false
    private var clock = ""
    /** When the sleep timer ends, by [now]; 0: it is off. It is the launcher's own ([SleepTimer]), so both always agree. */
    private val sleepAt get() = SleepTimer.running(activity).value?.let { it.endsAt - android.os.SystemClock.elapsedRealtime() + now() } ?: 0L
    private var asleep = false
    private var dimmed = false
    private var asleepAt = 0L
    private var leftParty = false
    private var running = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private fun now() = android.os.SystemClock.uptimeMillis()
    private fun s(id: Int, vararg a: Any): String = activity.getString(id, *a)

    init {
        QuestVr.onMenuChanged = { menu.stale = true; main.stale = true }
        room.onChange = { main.stale = true; bar.stale = true }
        room.onMissing = { say(s(R.string.quest_seat_gone, it), s(R.string.quest_seat_gone_more), 7_000) }
        party.onChange = { main.stale = true; bar.stale = true }
        QuestVr.onStop = { fallAsleep() }
    }

    // ---- being awake ----

    private val batteryNews = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            i ?: return
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            if (level != battery) { battery = level; main.stale = true }
        }
    }

    private var told = false
    private var toldTicks = -1

    fun resume() {
        if (running) return
        running = true
        runCatching { activity.registerReceiver(batteryNews, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
        lastTouch = now()
        all.forEach { it.stale = true }
        handler.post(beat)
    }

    fun pause() {
        if (!running) return
        running = false
        handler.removeCallbacks(beat)
        runCatching { activity.unregisterReceiver(batteryNews) }
    }

    /** Ten times a second: notices what changed and draws only that. */
    private val beat = object : Runnable {
        private var n = 0
        override fun run() {
            if (!running) return
            if (n++ % 5 == 0) look()
            if (wind.lost(QuestVr.film?.invoke())) all.forEach { it.held = null; it.stale = true }
            if (runs.moved(where())) say(s(R.string.quest_run_moved), s(R.string.quest_run_moved_more), 6_000)
            val tiny = small
            show(if (tiny) main else bar, false, over = open && !typing)
            show(if (tiny) bar else main, open && !typing)
            show(menu, open && !typing)
            show(keys, typing)
            show(hint, open && !typing && aimed in room.place.seats.indices)
            val undo = room.undo
            val kind = if (sleepSoon > 0) -sleepSoon else if (now() - notedAt < notedFor && (undo == null || notedAt >= room.movedAt)) 1 else if (undo != null) 2 + undo * 1_000 + room.seat else 0
            if (kind != noteKind) { noteKind = kind; note.stale = true; QuestNative.noteButton(kind > 1 || kind < 0) }
            show(note, kind != 0)
            // What was just applied stays on the film until the player has it too
            if (keeping != null && (now() > keepingUntil || QuestVr.captions?.now()?.let { QuestVr.Look(it.size, it.height) } == keeping)) keeping = null
            QuestVr.trying = if (main.shown && page == Page.CAPTIONS && ask == null) look else keeping
            if (asleep && now() - asleepAt < 3_500) QuestNative.sleepFade(((1f - (now() - asleepAt) / 3_000f) * fadeFrom).coerceIn(0f, 1f))
            val list = QuestVr.panelOpen?.invoke() == true
            if (list != told || room.ticks != toldTicks) { told = list; toldTicks = room.ticks; QuestNative.pointing(if (n == 1) room.hand else -1, list, room.ticks == 1) }
            all.forEach { if (it.shown && it.stale) it.redraw() }
            handler.postDelayed(this, 100)
        }
    }

    /** [over]: another tablet takes its place at once, so the spot isn't empty in between. */
    private fun show(t: Tablet, on: Boolean, over: Boolean = false) {
        if (t.shown == on) return
        t.shown = on
        if (on) t.redraw() else { t.hover = -1; t.held = null; wind.cancel() }
        if (!over) QuestNative.showTablet(t.index, on)
    }

    private fun look() {
        val time = android.text.format.DateFormat.getTimeFormat(activity).format(java.util.Date())
        if (time != clock) { clock = time; main.stale = true }
        val media = runCatching {
            audio.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA || it.audioAttributes.contentType == AudioAttributes.CONTENT_TYPE_MOVIE }
        }.getOrDefault(false)
        val on = media && QuestVr.watching
        if (!QuestVr.watching) { whole = false; lockTold = false }
        if (open && QuestVr.watching) { // The film's time moves on
            val second = (QuestVr.film?.invoke()?.at ?: 0L) / 1_000
            if (second != shownSecond) { shownSecond = second; if (small) bar.stale = true else if (page != Page.PARTY) main.stale = true }
        }
        if (on != playing) { playing = on; lastTouch = now(); main.stale = true; bar.stale = true }
        QuestNative.playing(playing, QuestVr.watching)
        if (open && playing && room.stay == 0 && ask == null && page != Page.CAPTIONS && now() - lastTouch > (if (small) 4_000 else 9_000)) open = false
        if (!open) { whole = false; ask = null }
        if (!open && !QuestVr.watching && !typing && !asleep) open = true
        checkTyping()
        sleepCheck()
    }

    /** Seconds until the sleep timer ends, in its last half minute; otherwise 0. */
    private var sleepSoon = 0
    private var fadeFrom = 1f

    private fun sleepCheck() {
        if (asleep) return
        if (QuestVr.stopsAtEnd && !QuestVr.watching) { if (++notWatching > 20) QuestVr.stopAtEnd(false) } else notWatching = 0
        val at = sleepAt
        val left = if (at == 0L) Long.MAX_VALUE else at - now()
        // A moment early, so that it ends here, where a party can be left first, and not with the launcher's alarm
        if (left < 700) return fallAsleep()
        sleepSoon = if (left <= 30_000) ((left + 999) / 1_000).toInt() else 0
        if (left <= 60_000) main.stale = true
        fadeFrom = if (sleepSoon > 0) (left / 30_000f).coerceIn(0.05f, 1f) else 1f
        if (sleepSoon > 0 || dimmed) { dimmed = sleepSoon > 0; QuestNative.sleepFade(fadeFrom) }
    }

    private var notWatching = 0

    /**
     * The film stops and the theater goes dark. A party takes a pause for everybody's, so the viewer leaves it first and the
     * others watch on.
     */
    private fun fallAsleep() {
        SleepTimer.set(activity, null)
        QuestVr.stopAtEnd(false)
        asleep = true
        QuestVr.asleep = true
        asleepAt = now()
        sleepSoon = 0
        open = false
        leftParty = party.party != null
        party.leaveThen { if (QuestVr.watching) activity.key(KeyEvent.KEYCODE_MEDIA_PAUSE) }
    }

    /** Light again. */
    private fun awake() {
        asleep = false
        QuestVr.asleep = false
        dimmed = false
        sleepSoon = 0
        QuestNative.sleepFade(1f)
        if (leftParty) { leftParty = false; say(s(R.string.quest_sleep_left), s(R.string.quest_sleep_left_more), 8_000) }
        main.stale = true
    }

    /** Any press while the sleep timer is dimming the room, or after it has, only brings the room back. */
    fun wakeOnly(): Boolean {
        if (!asleep && sleepSoon == 0) return false
        if (!asleep) SleepTimer.set(activity, null)
        awake()
        return true
    }

    fun touched() { lastTouch = now() }

    fun pressedNothing() { if (!wakeOnly() && !typing) open = !open }

    // ---- controllers ----

    fun pointer(target: Int, type: Int, x: Float, y: Float) {
        lastTouch = now()
        if (target == QuestVrActivity.SEATS) { seatPointer(type, x.toInt()); return }
        val t = all.firstOrNull { it.index == target && it.shown } ?: return
        val px = x * t.w
        val py = y * t.h
        when (type) {
            QuestVrActivity.HOVER -> {
                val on = t.spotAt(px, py)?.id ?: -1
                if (on != t.hover) { t.hover = on; t.stale = true; if (on >= 0) QuestNative.tick(0) }
            }
            QuestVrActivity.LEAVE -> { t.hover = -1; t.stale = true; t.held = null; wind.cancel() }
            QuestVrActivity.DOWN -> {
                if (!(t === note && noteKind < 0) && wakeOnly()) return
                val spot = t.spotAt(px, py) ?: return
                t.held = spot
                QuestNative.tick(1)
                val f = ((px - spot.at.left) / spot.at.width()).coerceIn(0f, 1f)
                if (spot.drag != null) spot.drag.invoke(f) else spot.press(f)
                t.stale = true
            }
            QuestVrActivity.DRAG -> t.held?.let { spot -> spot.drag?.let { it(((px - spot.at.left) / spot.at.width()).coerceIn(0f, 1f)); t.stale = true } }
            QuestVrActivity.UP -> {
                t.held = null
                // Only in the film it was pulled in: another one may have started meanwhile
                if (wind.to >= 0) { wind.release(QuestVr.film?.invoke())?.let { QuestVr.seekTo?.invoke(it) }; t.stale = true }
            }
        }
    }

    /** Pointing at a seat of the theater names it; the trigger sits down there. */
    private fun seatPointer(type: Int, seat: Int) {
        when (type) {
            QuestVrActivity.HOVER -> if (seat != aimed) { aimed = seat; hint.stale = true; QuestNative.hoverSeat(seat); QuestNative.tick(0) }
            QuestVrActivity.LEAVE -> { aimed = -1; QuestNative.hoverSeat(-1) }
            QuestVrActivity.DOWN -> {
                if (wakeOnly() || seat !in room.place.seats.indices) return
                QuestNative.tick(1)
                if (room.view(seat).fit.good) { aimed = -1; QuestNative.hoverSeat(-1); room.sit(seat) }
            }
        }
    }

    private fun describe(i: Int): String {
        val v = room.view(i)
        return s(
            when (v.fit) {
                QuestRoom.Fit.GREAT -> R.string.quest_view_great
                QuestRoom.Fit.FINE -> R.string.quest_view_fine
                QuestRoom.Fit.TOO_CLOSE -> R.string.quest_view_close
                QuestRoom.Fit.TOO_FAR_ASIDE -> R.string.quest_view_aside
            },
            v.degrees,
        )
    }

    private fun paintHint(c: Canvas) {
        val seat = room.place.seats.getOrNull(aimed) ?: return
        text(c, seat.name, 380f, 52f, 38f, WHITE, true, Paint.Align.CENTER, 700f)
        text(c, describe(aimed), 380f, 104f, 27f, if (room.view(aimed).fit.good) AMBER else GREY, false, Paint.Align.CENTER, 720f)
    }

    val controls = QuestControls(activity, room, object : QuestControls.Host {
        override val typing get() = this@QuestTablets.typing
        override val trying get() = main.shown && page == Page.CONTROLS
        override val overMenu get() = menu.shown && menu.hover >= 0
        override fun touched() = this@QuestTablets.touched()
        override fun wakeOnly() = this@QuestTablets.wakeOnly()
        override fun closeKeys() = this@QuestTablets.closeKeys()
        override fun toggle() { open = !open }
        override fun scrollMenu(by: Int) { menuTop = (menuTop + by).coerceAtLeast(0); menu.stale = true }
        override fun changeVolume(by: Int): Int {
            volume(by)
            return audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        }
        override fun note(text: String) { say(text, "", 1_500) }
        override fun lit() { main.stale = true }
        override fun cancel(): Boolean { if (ask == null) return false; ask = null; main.stale = true; return true }
        override fun seatLocked(): Boolean {
            if (room.seatLock == 0 || !QuestVr.watching || !playing) return false
            if (!lockTold) { lockTold = true; say(s(R.string.quest_seat_locked), s(R.string.quest_seat_locked_more), 5_000) }
            return true
        }
    })

    /** A few words below the screen, for a moment: the volume, or where the film is after a skip. */
    private var noted = ""
    private var notedMore = ""
    private var notedAt = -9_000L
    private var notedFor = 0L

    private fun say(text: String, more: String, ms: Long) { noted = text; notedMore = more; notedAt = now(); notedFor = ms; note.stale = true }

    /** The headset lost its place, as in a dark room, or found it again somewhere else ([moved]). */
    fun placeNote(moved: Boolean) = if (moved) say(s(R.string.quest_moved), s(R.string.quest_moved_more), 7_000) else say(s(R.string.quest_dark), s(R.string.quest_dark_more), 7_000)

    private var noteKind = 0
    private var lockTold = false

    /** "Row H, seat 14" as "H14". */
    private fun brief(seat: String) = Regex("Row (\\w+), seat (\\d+)").matchEntire(seat)?.destructured?.let { (row, n) -> row + n } ?: seat

    private fun paintNote(c: Canvas) {
        if (noteKind < 0) { // Going to sleep: more time, or not at all
            text(c, s(R.string.quest_sleep_soon), 24f, 36f, 25f, GREY, width = 200f)
            text(c, s(R.string.quest_sleep_soon_in, -noteKind), 24f, 74f, 30f, WHITE, true, width = 200f)
            note.button(c, RectF(226f, 14f, 394f, 96f), s(R.string.quest_sleep_add), hot = true, size = 26f) { SleepTimer.extend(activity, 15); awake() }
            note.button(c, RectF(404f, 14f, 548f, 96f), s(R.string.quest_cancel), size = 26f) { SleepTimer.set(activity, null); awake() }
            return
        }
        val back = room.undo
        if (noteKind > 1 && back != null) {
            val over = note.spot(RectF(0f, 0f, 560f, 110f)) { room.undoSeat() }
            if (over) fill(c, RectF(0f, 0f, 560f, 110f), 40f, LIFTED)
            text(c, s(R.string.quest_undo_what, brief(room.place.seats[back].name), brief(room.place.seats[room.seat].name)), 280f, 36f, 27f, WHITE, true, Paint.Align.CENTER, 530f)
            text(c, s(R.string.quest_undo), 280f, 78f, 28f, AMBER, true, Paint.Align.CENTER, 530f)
            return
        }
        if (notedMore.isEmpty()) return text(c, noted, 280f, 55f, 40f, WHITE, true, Paint.Align.CENTER, 520f)
        text(c, noted, 280f, 36f, 29f, WHITE, true, Paint.Align.CENTER, 530f)
        text(c, notedMore, 280f, 76f, 24f, GREY, false, Paint.Align.CENTER, 530f)
    }

    // ---- drawing helpers ----

    private fun fill(c: Canvas, r: RectF, round: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        c.drawRoundRect(r, round, round, paint)
    }

    private fun text(c: Canvas, t: String, x: Float, middle: Float, size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT, width: Float = 0f) {
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.typeface = if (bold) medium else regular
        paint.textSize = size
        paint.textAlign = align
        val shown = if (width > 0) android.text.TextUtils.ellipsize(t, android.text.TextPaint(paint), width, android.text.TextUtils.TruncateAt.END).toString() else t
        c.drawText(shown, x, middle - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private fun Tablet.spot(r: RectF, drag: ((Float) -> Unit)? = null, press: (Float) -> Unit = {}): Boolean {
        val id = spots.size
        spots += Spot(r, id, drag, press)
        return hover == id
    }

    private fun Tablet.button(c: Canvas, r: RectF, label: String, hot: Boolean = false, note: String? = null, size: Float = 28f, press: () -> Unit) {
        val over = spot(r) { press() }
        fill(c, r, 20f, if (hot) (if (over) AMBER_LIT else AMBER) else if (over) LIFTED else KEY)
        val ink = if (hot) INK else WHITE
        if (note == null) text(c, label, r.centerX(), r.centerY(), size, ink, true, Paint.Align.CENTER, r.width() - 16)
        else {
            text(c, note, r.centerX(), r.top + r.height() * 0.32f, 23f, if (hot) INK else GREY, false, Paint.Align.CENTER, r.width() - 16)
            text(c, label, r.centerX(), r.top + r.height() * 0.68f, size, ink, true, Paint.Align.CENTER, r.width() - 16)
        }
    }

    private fun Tablet.slider(c: Canvas, r: RectF, label: String, shown: String, v: Float, set: (Float) -> Unit) {
        text(c, label, r.left, r.top + 18, 25f, WHITE, true)
        text(c, shown, r.right, r.top + 18, 25f, GREY, false, Paint.Align.RIGHT)
        val y = r.top + 66
        val over = spot(RectF(r.left, y - 28, r.right, y + 28), drag = set)
        fill(c, RectF(r.left, y - 7, r.right, y + 7), 7f, TRACK)
        val x = r.left + r.width() * v.coerceIn(0f, 1f)
        fill(c, RectF(r.left, y - 7, x.coerceAtLeast(r.left + 14), y + 7), 7f, AMBER)
        paint.color = if (over) AMBER_LIT else AMBER
        c.drawCircle(x.coerceIn(r.left + 14, r.right - 14), y, if (over) 20f else 16f, paint)
    }

    private val icons = HashMap<ImageVector, Path>()

    private fun icon(c: Canvas, v: ImageVector, x: Float, y: Float, size: Float, color: Int) {
        val path = icons.getOrPut(v) {
            Path().also { all ->
                fun walk(g: VectorGroup) { for (n in g) when (n) { is VectorPath -> all.addPath(PathParser().addPathNodes(n.pathData).toPath().asAndroidPath()); is VectorGroup -> walk(n) } }
                walk(v.root)
            }
        }
        c.save()
        c.translate(x - size / 2, y - size / 2)
        c.scale(size / v.viewportWidth, size / v.viewportHeight)
        paint.style = Paint.Style.FILL
        paint.color = color
        c.drawPath(path, paint)
        c.restore()
    }

    // ---- the launcher's side menu ----

    private fun DrawerItem.picture(): ImageVector = icon ?: when (route) {
        Screen.Home.route -> Icons.Default.Home
        Screen.Search.route -> Icons.Default.Search
        Screen.Library.route -> Icons.Default.VideoLibrary
        Screen.Settings.route -> Icons.Default.Settings
        Screen.YouTube.route -> Icons.Default.PlayCircleFilled
        else -> Icons.Default.Menu
    }

    private fun paintMenu(c: Canvas) {
        val t = menu
        val w = t.w
        val who = QuestVr.profileName
        text(c, who.ifEmpty { s(R.string.quest_menu_title) }, 40f, 62f, 34f, WHITE, true, width = w - 80f)
        val items = QuestVr.menu
        if (items.isEmpty()) {
            text(c, s(R.string.quest_menu_empty_1), 40f, 150f, 25f, GREY, width = w - 80f)
            text(c, s(R.string.quest_menu_empty_2), 40f, 186f, 25f, GREY, width = w - 80f)
            return
        }
        val rowH = 84f
        val fits = 9
        menuTop = menuTop.coerceIn(0, (items.size - fits).coerceAtLeast(0))
        items.drop(menuTop).take(fits).forEachIndexed { i, item ->
            val r = RectF(20f, 112f + i * rowH, w - 20f, 112f + i * rowH + rowH - 8)
            val on = item.route == QuestVr.selected
            val over = t.spot(r) { QuestVr.open(item) }
            if (on || over) fill(c, r, 20f, if (on) AMBER else LIFTED)
            icon(c, item.picture(), 66f, r.centerY(), 40f, if (on) INK else WHITE)
            text(c, item.label, 112f, r.centerY(), 29f, if (on) INK else WHITE, on, width = r.right - 130f)
            if (item.badge) { paint.color = RED; c.drawCircle(r.right - 26, r.centerY(), 8f, paint) }
        }
        if (items.size > fits) { // How far down the list it is
            val h = fits * rowH
            fill(c, RectF(w - 12f, 112f, w - 6f, 112f + h), 3f, TRACK)
            val a = 112f + h * menuTop / items.size
            fill(c, RectF(w - 12f, a, w - 6f, a + h * fits / items.size), 3f, GREY)
        }
    }

    // ---- the controls ----

    /** The small tablet of a film: what is needed most, clear of the picture. "More" brings the whole one. */
    private var whole = false
    private var shownSecond = -1L
    private val small get() = room.filmPanel == 0 && !whole && ask == null && QuestVr.watching && (QuestVr.film?.invoke() != null || QuestVr.channel != null)

    private fun paintBar(c: Canvas) {
        val t = bar
        val film = QuestVr.film?.invoke()
        val channel = QuestVr.channel
        text(c, s(R.string.quest_two, room.place.name, brief(room.place.seats[room.seat].name)), 32f, 42f, 24f, GREY, width = 660f)
        text(c, clock, 1168f, 42f, 24f, WHITE, true, Paint.Align.RIGHT)
        if (party.unread > 0) text(c, activity.resources.getQuantityString(R.plurals.quest_party_unread, party.unread, party.unread), 1040f, 42f, 24f, AMBER, true, Paint.Align.RIGHT, 320f)
        if (film != null) wind(c, film, t, 108f)
        else { fill(c, RectF(32f, 88f, 132f, 128f), 20f, RED); text(c, s(R.string.quest_live), 82f, 108f, 23f, WHITE, true, Paint.Align.CENTER) }
        val list = buildList<Pair<String, () -> Unit>> {
            if (film != null) add(s(R.string.quest_less_10) to { activity.key(KeyEvent.KEYCODE_MEDIA_REWIND) }) else if (channel != null) add(s(R.string.quest_channel_down) to { channel(-1) })
            add(s(if (playing) R.string.quest_pause else R.string.quest_play) to { activity.key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) })
            if (film != null) add(s(R.string.quest_more_10) to { activity.key(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) }) else if (channel != null) add(s(R.string.quest_channel_up) to { channel(1) })
            QuestVr.captions?.takeIf { film != null }?.let { show -> add(s(R.string.quest_captions) to { openCaptions(show.now()); whole = true }) }
            add(s(R.string.quest_seats) to { page = Page.SEAT; whole = true; main.stale = true })
            add(s(R.string.quest_more) to { whole = true; main.stale = true })
        }
        list.forEachIndexed { i, (label, press) ->
            t.button(c, cell(i, 0, list.size, 164f, 108f), label, hot = i == 1) { press() }
        }
    }

    /** A question that takes the whole tablet until it is answered. The last of [choices] changes nothing. */
    private class Ask(val title: String, val lines: List<String>, val choices: List<Pair<String, () -> Unit>>)
    private var ask: Ask? = null

    private fun paintAsk(c: Canvas, q: Ask) {
        text(c, q.title, 600f, 200f, 40f, WHITE, true, Paint.Align.CENTER, 1100f)
        q.lines.forEachIndexed { i, line -> text(c, line, 600f, 272f + i * 42, 27f, GREY, false, Paint.Align.CENTER, 1100f) }
        val top = 320f + q.lines.size * 42
        if (q.choices.size > 5) { // Many: three across
            q.choices.forEachIndexed { i, (label, press) -> main.button(c, cell(i % 3, i / 3, 3, top, 96f), label) { ask = null; press(); main.stale = true } }
            return
        }
        q.choices.forEachIndexed { i, (label, press) ->
            main.button(c, RectF(330f, top + i * 100, 870f, top + i * 100 + 84), label, hot = i < q.choices.size - 1 && q.choices.size == 2) { ask = null; press(); main.stale = true }
        }
    }

    private fun pin(place: QuestRoom.Place) {
        if (room.setups.pin(place.key)) return
        val cancel: Pair<String, () -> Unit> = s(R.string.quest_cancel) to {}
        ask = Ask(s(R.string.quest_pin_full, place.name), listOf(s(R.string.quest_pin_full_more)), room.setups.pins.mapNotNull { k -> room.places.firstOrNull { it.key == k } }.map { old -> old.name to { room.setups.pin(place.key, old.key); Unit } } + cancel)
    }

    private fun paintMain(c: Canvas) {
        val t = main
        ask?.let { paintAsk(c, it); return }
        if (page == Page.PARTY) party.read()
        var x = 28f
        Page.entries.filter { it.tab }.forEach { p ->
            val label = if (p == Page.PARTY && party.unread > 0) s(R.string.quest_party_tab_unread, party.unread) else s(p.title)
            paint.typeface = medium; paint.textSize = 28f
            val wide = paint.measureText(label) + 44
            val r = RectF(x, 24f, x + wide, 86f)
            val over = t.spot(r) { page = p }
            if (p == page) fill(c, r, 31f, AMBER) else if (over) fill(c, r, 31f, LIFTED)
            text(c, label, r.centerX(), r.centerY(), 28f, if (p == page) INK else WHITE, true, Paint.Align.CENTER)
            x += wide + 4
        }
        var right = 1164f
        if (battery >= 0) {
            val low = battery <= 20 && !charging
            text(c, s(R.string.quest_battery, battery), right, 55f, 26f, if (low) RED else GREY, low, Paint.Align.RIGHT)
            paint.textSize = 26f
            right -= paint.measureText(s(R.string.quest_battery, battery)) + 28
        }
        text(c, clock, right, 55f, 26f, WHITE, true, Paint.Align.RIGHT)
        when (page) {
            Page.PLACES -> places(c)
            Page.SEAT -> seats(c)
            Page.PICTURE -> picture(c)
            Page.COMFORT -> comfort(c)
            Page.PARTY -> party(c)
            Page.CONTROLS -> controlsPage(c)
            Page.MOVIE -> moviePage(c)
            Page.CHECK -> checkPage(c)
            Page.CAPTIONS -> captionsPage(c)
        }
        // Always there: what a remote is for
        val y = 772f
        fill(c, RectF(28f, y - 16, 1172f, y - 14), 1f, TRACK)
        val film = if (QuestVr.watching) QuestVr.film?.invoke() else null
        val h = if (film != null) 74f else 96f
        fun at(from: Float, wide: Float) = RectF(from, y, from + wide, y + h)
        t.button(c, at(28f, 150f), s(R.string.quest_back)) { activity.key(KeyEvent.KEYCODE_BACK) }
        t.button(c, at(202f, 134f), s(R.string.quest_volume_down)) { volume(-1) }
        t.button(c, at(346f, 134f), s(R.string.quest_skip_back)) { activity.key(KeyEvent.KEYCODE_MEDIA_REWIND) }
        t.button(c, at(490f, 220f), s(if (playing) R.string.quest_pause else R.string.quest_play), hot = true, size = 32f) { activity.key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
        t.button(c, at(720f, 134f), s(R.string.quest_skip_forward)) { activity.key(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) }
        t.button(c, at(864f, 134f), s(R.string.quest_volume_up)) { volume(1) }
        t.button(c, at(1022f, 150f), s(R.string.quest_hide)) { open = false }
        if (film != null) wind(c, film, t, 874f)
    }

    /** Where in the film the viewer is dragging to; the film goes there when the trigger is let go. */
    private val wind = QuestWind()

    private fun wind(c: Canvas, film: QuestVr.Film, t: Tablet, y: Float) {
        val at = if (wind.to >= 0) (wind.to * film.long).toLong() else film.at
        val end = android.text.format.DateFormat.getTimeFormat(activity).format(java.util.Date(System.currentTimeMillis() + film.long - at))
        fun time(ms: Long) = android.text.format.DateUtils.formatElapsedTime(ms / 1000)
        text(c, time(at), 28f, y, 24f, if (wind.to >= 0) AMBER else WHITE, true)
        text(c, s(R.string.quest_film_ends, time(film.long - at), end), 1172f, y, 22f, GREY, false, Paint.Align.RIGHT)
        val r = RectF(150f, y - 22, 800f, y + 22)
        val over = t.spot(r, drag = { f -> QuestVr.film?.invoke()?.let { wind.pull(it, f) } })
        val x = r.left + r.width() * (at / film.long.toFloat()).coerceIn(0f, 1f)
        fill(c, RectF(r.left, y - 6, r.right, y + 6), 6f, TRACK)
        fill(c, RectF(r.left, y - 6, x.coerceAtLeast(r.left + 12), y + 6), 6f, AMBER)
        paint.color = if (over || wind.to >= 0) AMBER_LIT else AMBER
        c.drawCircle(x, y, if (over || wind.to >= 0) 17f else 12f, paint)
    }

    /** Nobody else is watching along. */
    val alone get() = party.party == null

    private fun volume(d: Int) = audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (d > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)

    private fun places(c: Canvas) {
        val list = room.places
        // Five across, so that every place is in view at once.
        val cw = 216f
        val ch = 152f
        val clip = RectF()
        val pins = room.setups.pins
        val order = pins.mapNotNull { k -> list.indexOfFirst { it.key == k }.takeIf { it >= 0 } }.let { first -> first + (list.indices - first.toSet()) }
        order.forEachIndexed { spot, i ->
            val p = list[i]
            val r = RectF(28f + (spot % 5) * (cw + 16), 108f + (spot / 5) * (ch + 10), 0f, 0f).apply { this.right = left + cw; bottom = top + ch }
            val over = main.spot(r) { room.go(i) }
            fill(c, r, 22f, if (over) LIFTED else CARD)
            clip.set(r.left + 8, r.top + 8, r.right - 8, r.top + 114)
            val b = p.thumb
            if (b != null) {
                val side = ((b.width - b.height * clip.width() / clip.height()) / 2).toInt().coerceAtLeast(0)
                c.save()
                c.clipPath(Path().apply { addRoundRect(clip, 16f, 16f, Path.Direction.CW) })
                c.drawBitmap(b, Rect(side, 0, b.width - side, b.height), clip, paint.apply { color = WHITE })
                c.restore()
            } else fill(c, clip, 16f, PANEL)
            val pinned = p.key in pins
            val star = RectF(r.right - 58, r.top + 6, r.right - 6, r.top + 58)
            val onStar = main.spot(star) { pin(p) }
            if (pinned || over || onStar) {
                paint.style = Paint.Style.FILL; paint.color = if (onStar) LIFTED else PANEL
                c.drawCircle(star.centerX(), star.centerY(), 22f, paint)
                icon(c, Icons.Default.Star, star.centerX(), star.centerY(), 32f, if (pinned) AMBER else GREY)
            }
            text(c, if (onStar) s(if (pinned) R.string.quest_unpin else R.string.quest_pin) else p.name, r.left + 14, r.top + 133, 23f, if (onStar) AMBER else WHITE, true, width = cw - 24)
            if (i == room.index) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 5f; paint.color = AMBER
                c.drawRoundRect(RectF(r).apply { inset(2.5f, 2.5f) }, 20f, 20f, paint)
            }
        }
    }

    private fun seats(c: Canvas) {
        val p = room.place
        val q = p.seats
        val big = q.size > 10
        val x0 = q.minOf { it.x }; val x1 = q.maxOf { it.x }; val z0 = q.minOf { it.z }; val z1 = q.maxOf { it.z }
        fun px(s: QuestRoom.Seat) = if (x1 > x0) 120f + (s.x - x0) / (x1 - x0) * 960f else 600f
        fun pz(s: QuestRoom.Seat) = 246f + (if (z1 > z0) (s.z - z0) / (z1 - z0) else 0.5f) * 350f
        val firstSpot = main.spots.size
        val over = q.getOrNull(main.hover - firstSpot)
        text(c, p.name, 40f, 124f, 32f, WHITE, true)
        val saved = room.setups.saved(p.key)
        text(c, if (saved == null) s(R.string.quest_setup_none) else s(R.string.quest_setup_saved, brief(saved.seat), setupWords(saved)), 40f, 162f, 22f, GREY, width = 780f)
        val told = if (over != null) main.hover - firstSpot else room.seat
        text(c, over?.name ?: s(R.string.quest_seat_now, q[room.seat].name), 1160f, 124f, 28f, if (over != null) AMBER else WHITE, false, Paint.Align.RIGHT)
        text(c, describe(told), 1160f, 160f, 23f, GREY, false, Paint.Align.RIGHT)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 8f; paint.strokeCap = Paint.Cap.ROUND; paint.color = 0xFFDFF1FF.toInt()
        c.drawPath(Path().apply { moveTo(240f, 208f); quadTo(600f, 184f, 960f, 208f) }, paint)
        q.forEachIndexed { i, seat ->
            val cx = px(seat); val cy = pz(seat)
            val r = if (big) RectF(cx - 17, cy - 19, cx + 17, cy + 19) else RectF(cx - 140, cy - 32, cx + 140, cy + 32)
            val on = i == room.seat
            val fit = p.view(i, room.size).fit
            val lit = main.spot(r) { if (fit.good) room.sit(i) }
            val rest = when { on -> AMBER; !fit.good -> 0xFF2E2937.toInt(); lit -> WHITE; fit == QuestRoom.Fit.GREAT -> 0xFF9A90B4.toInt(); else -> 0xFF5A5368.toInt() }
            if (big) fill(c, RectF(cx - 12, cy - 11, cx + 12, cy + 11), 7f, rest)
            else { fill(c, r, 18f, if (on) AMBER else if (lit) LIFTED else KEY); text(c, seat.name, cx, cy, 25f, if (on) INK else WHITE, true, Paint.Align.CENTER) }
        }
        val b = buildList {
            add(R.string.quest_best_seat to p.best)
            if (big) { add(R.string.quest_front_row to room.row(false)); add(R.string.quest_back_row to room.row(true)) }
        }
        if (big) text(c, s(R.string.quest_seat_legend), 600f, 640f, 23f, GREY, false, Paint.Align.CENTER, 1130f)
        val same = saved == room.setup()
        val from = 600f - ((b.size + if (saved == null) 1 else 2) * 230f - 14) / 2
        fun low(i: Int) = RectF(from + i * 230, 672f, from + i * 230 + 216, 748f)
        b.forEachIndexed { i, (label, to) -> main.button(c, low(i), s(label), size = 25f) { room.sit(to) } }
        main.button(c, low(b.size), s(if (same) R.string.quest_setup_kept else R.string.quest_setup_save), size = 25f) { room.saveSetup() }
        if (saved != null) main.button(c, low(b.size + 1), s(R.string.quest_setup_reset), size = 25f) {
            val to = room.setups.usual ?: QuestRoom.NORMAL
            ask = Ask(s(R.string.quest_setup_reset_title, p.name), listOf(s(R.string.quest_setup_reset_now, brief(q[room.seat].name), setupWords(room.setup())), s(R.string.quest_setup_reset_then, brief(q[p.best].name), setupWords(to)), s(R.string.quest_setup_reset_rest)),
                listOf(s(R.string.quest_setup_reset) to { room.resetSetup() }, s(R.string.quest_cancel) to {}))
        }
    }

    /** What a setup holds beside the seat, in a few words. */
    private fun setupWords(x: QuestSetups.Setup) = s(
        R.string.quest_setup_words, pick(R.string.quest_crowd_none, R.string.quest_crowd_few, R.string.quest_crowd_many, at = x.crowd), x.glow * 10,
        pick(R.string.quest_setup_lights_on, R.string.quest_setup_lights_auto, at = x.lights), pick(R.string.quest_small, R.string.quest_medium, R.string.quest_large, at = x.size),
    )

    /** What matters while a film is on. */
    private fun moviePage(c: Canvas) {
        val t = main
        fun at(i: Int) = cell(i % 3, i / 3, 3, 176f, 122f)
        text(c, s(R.string.quest_movie), 40f, 134f, 32f, WHITE, true)
        t.button(c, at(0), pick(R.string.quest_film_panel_small, R.string.quest_film_panel_whole, at = room.filmPanel), note = s(R.string.quest_film_panel)) { room.filmPanel = 1 - room.filmPanel }
        t.button(c, at(1), pick(R.string.quest_stay_hide, R.string.quest_stay_stay, at = room.stay), note = s(R.string.quest_stay)) { room.stay = 1 - room.stay }
        t.button(c, at(2), pick(R.string.quest_off, R.string.quest_on, at = room.seatLock), note = s(R.string.quest_seat_lock)) { room.seatLock = 1 - room.seatLock }
        t.button(c, at(3), if (room.replay == 0) s(R.string.quest_off) else s(R.string.quest_seconds, room.replay), note = s(R.string.quest_replay)) { room.replay = REPLAYS[(REPLAYS.indexOf(room.replay) + 1) % REPLAYS.size] }
        t.button(c, at(4), pick(R.string.quest_off, R.string.quest_on, at = room.ticks), note = s(R.string.quest_ticks)) { room.ticks = 1 - room.ticks }
        t.button(c, at(5), s(R.string.quest_tablets_home), note = s(R.string.quest_tablets_home_note)) { QuestNative.tabletsHome() }
        val cc = QuestVr.captions?.now()
        t.button(c, at(6), if (cc == null) s(R.string.quest_captions_none) else if (cc.on) cc.name.ifEmpty { s(R.string.quest_on) } else s(R.string.quest_off), note = s(R.string.quest_captions_title)) { cc?.let { openCaptions(it) } }
        t.button(c, at(7), sleepWord(), hot = sleepAt != 0L || QuestVr.stopsAtEnd, note = s(R.string.quest_sleep)) { askSleep() }
        t.button(c, at(8), friendsWord(), note = s(R.string.quest_party_names), size = 25f) { nextFriends() }
        t.button(c, RectF(330f, 634f, 870f, 744f), s(R.string.quest_tab_comfort), note = s(R.string.quest_check_back)) { page = Page.COMFORT }
    }

    private fun friendsWord() = pick(R.string.quest_party_full, R.string.quest_party_quiet, R.string.quest_party_hidden, at = room.names)
    private fun nextFriends() { room.names = (room.names + 1) % 3; party.showingChanged() }

    // ---- subtitles ----

    /** What the viewer is trying, and what was kept when the page opened. */
    private var look = QuestVr.Look(100, 5)
    private var kept = QuestVr.Look(100, 5)

    private var keeping: QuestVr.Look? = null
    private var keepingUntil = 0L

    private fun openCaptions(now: QuestVr.Captions) {
        kept = QuestVr.Look(now.size, now.height)
        look = kept
        page = Page.CAPTIONS
        main.stale = true
    }

    private fun captionsPage(c: Canvas) {
        val t = main
        val player = QuestVr.captions ?: run { page = Page.COMFORT; main.stale = true; return }
        val now = player.now()
        text(c, s(R.string.quest_captions_title), 40f, 134f, 32f, WHITE, true)
        text(c, s(if (now.pictures) R.string.quest_captions_pictures else if (room.format != 0) R.string.quest_captions_3d else R.string.quest_captions_note), 1160f, 134f, 23f, GREY, false, Paint.Align.RIGHT, 860f)
        t.button(c, cell(0, 0, 3, 172f, 108f), if (now.on) now.name.ifEmpty { s(R.string.quest_on) } else s(R.string.quest_off), hot = now.on, note = s(R.string.quest_captions_title)) { player.toggle() }
        t.button(c, cell(1, 0, 3, 172f, 108f), s(R.string.quest_captions_list), note = s(R.string.quest_captions_list_note)) { page = Page.MOVIE; open = false; player.list() }
        t.button(c, cell(2, 0, 3, 172f, 108f), s(R.string.quest_captions_timing), note = s(R.string.quest_captions_timing_note)) { page = Page.MOVIE; open = false; player.timing() }
        text(c, s(R.string.quest_captions_size), 40f, 318f, 25f, GREY)
        listOf(R.string.quest_captions_normal to 100, R.string.quest_captions_large to 125, R.string.quest_captions_larger to 150).forEachIndexed { i, (name, size) ->
            t.button(c, cell(i, 0, 3, 342f, 88f), s(name), hot = look.size == size) { look = look.copy(size = size) }
        }
        text(c, s(R.string.quest_captions_height), 40f, 466f, 25f, GREY)
        t.button(c, cell(0, 0, 3, 490f, 88f), s(R.string.quest_captions_lower)) { look = look.copy(height = (look.height - 5).coerceAtLeast(-20)) }
        cell(1, 0, 3, 490f, 88f).let { r -> text(c, if (look.height == 5) s(R.string.quest_timing_normal) else look.height.toString(), r.centerX(), r.centerY(), 30f, WHITE, true, Paint.Align.CENTER) }
        t.button(c, cell(2, 0, 3, 490f, 88f), s(R.string.quest_captions_higher)) { look = look.copy(height = (look.height + 5).coerceAtMost(50)) }
        val changed = look != kept
        t.button(c, cell(0, 0, 2, 634f, 110f), s(R.string.quest_captions_keep), hot = changed, note = s(R.string.quest_captions_keep_note)) { player.keep(look); kept = look; keeping = look; keepingUntil = now() + 3_000; page = Page.MOVIE }
        t.button(c, cell(1, 0, 2, 634f, 110f), s(R.string.quest_cancel), note = s(R.string.quest_captions_cancel_note)) { look = kept; page = Page.MOVIE }
    }

    private fun cell(col: Int, row: Int, cols: Int = 3, top: Float = 120f, h: Float = 112f): RectF {
        val w = (1144f - (cols - 1) * 16) / cols
        return RectF(28f + col * (w + 16), top + row * (h + 16), 28f + col * (w + 16) + w, top + row * (h + 16) + h)
    }

    private fun pick(vararg a: Int, at: Int) = s(a[at.coerceIn(a.indices)])

    private fun picture(c: Canvas) {
        val t = main
        fun at(col: Int, row: Int) = cell(col, row, 3, 106f, 90f)
        t.button(c, at(0, 0), pick(R.string.quest_small, R.string.quest_medium, R.string.quest_large, at = room.size), note = s(R.string.quest_screen_size)) { room.size = (room.size + 1) % 3 }
        t.button(c, at(1, 0), pick(R.string.quest_flat, R.string.quest_side_by_side, R.string.quest_top_bottom, R.string.quest_triple, at = room.format), note = s(R.string.quest_format)) { room.format = (room.format + 1) % 4 }
        if (room.place.wings) t.button(c, at(2, 0), pick(R.string.quest_sides_always, R.string.quest_sides_action, R.string.quest_off, at = room.sides), note = s(R.string.quest_side_screens)) { room.sides = (room.sides + 1) % 3 }
        else t.button(c, at(2, 0), pick(R.string.quest_curve_room, R.string.quest_curve_flat, R.string.quest_curve_gentle, R.string.quest_curve_deep, at = room.curve), note = s(R.string.quest_curve)) { room.curve = (room.curve + 1) % 4 }
        t.button(c, at(0, 1), pick(R.string.quest_off, R.string.quest_on, at = room.sharp), note = s(R.string.quest_sharpen)) { room.sharp = 1 - room.sharp }
        t.button(c, at(1, 1), pick(R.string.quest_rumble_4d, R.string.quest_rumble_all, R.string.quest_off, at = room.rumble), note = s(R.string.quest_rumble)) { room.rumble = (room.rumble + 1) % 3 }
        t.button(c, at(2, 1), if (room.timing == 0) s(R.string.quest_timing_normal) else s(R.string.quest_timing_ms, room.timing * 40), note = s(R.string.quest_timing)) { room.timing = if (room.timing >= 6) -6 else room.timing + 1 }
        fun line(col: Int, row: Int) = RectF(44f + col * 580f, 338f + row * 102f, 576f + col * 580f, 338f + row * 102f + 90f)
        fun nth(v: Float, n: Int) = (v * n + 0.5f).toInt()
        t.slider(c, line(0, 0), s(R.string.quest_brightness), s(R.string.quest_percent, 25 + (room.dim * 7.5f).toInt()), room.dim / 10f) { room.dim = nth(it, 10) }
        t.slider(c, line(1, 0), s(R.string.quest_room_light), if (room.glow == 0) s(R.string.quest_theater_dark) else s(R.string.quest_percent, room.glow * 10), room.glow / 20f) { room.glow = nth(it, 20) }
        t.slider(c, line(0, 1), s(R.string.quest_contrast), s(R.string.quest_percent, 60 + room.contrast * 4), room.contrast / 20f) { room.contrast = nth(it, 20) }
        t.slider(c, line(1, 1), s(R.string.quest_colour), s(R.string.quest_percent, room.colour * 10), room.colour / 20f) { room.colour = nth(it, 20) }
        t.slider(c, line(0, 2), s(R.string.quest_night), if (room.warm == 0) s(R.string.quest_off) else s(R.string.quest_percent, room.warm * 10), room.warm / 10f) { room.warm = nth(it, 10) }
        if (room.place.free) t.slider(c, line(1, 2), s(R.string.quest_lift), s(R.string.quest_lift_cm, room.lift * 25), (room.lift + 12) / 24f) { room.lift = nth(it, 24) - 12 }
        // Whole looks at once: screen brightness, theater brightness, contrast, colour, night warmth
        fun look(dim: Int, glow: Int, contrast: Int, colour: Int, warm: Int) { room.dim = dim; room.glow = glow; room.contrast = contrast; room.colour = colour; room.warm = warm }
        fun low(i: Int) = RectF(28f + i * 290f, 660f, 28f + i * 290f + 274, 740f)
        t.button(c, low(0), s(R.string.quest_look_cinema), size = 25f) { look(9, 6, 11, 10, 1) }
        t.button(c, low(1), s(R.string.quest_look_vivid), size = 25f) { look(10, 10, 13, 13, 0) }
        t.button(c, low(2), s(R.string.quest_look_night), size = 25f) { look(4, 3, 9, 9, 5) }
        t.button(c, low(3), s(R.string.quest_picture_reset), size = 25f) { look(10, 10, 10, 10, 0); room.curve = 0; room.lift = 0 }
    }

    // ---- the watch party ----

    private var code = ""

    private fun party(c: Canvas) {
        val t = main
        val p = party.party
        when {
            p != null || party.friends.isNotEmpty() -> together(c)
            !party.canUse -> {
                text(c, s(R.string.quest_party_title), 600f, 330f, 44f, WHITE, true, Paint.Align.CENTER)
                text(c, s(R.string.quest_party_sign_in), 600f, 400f, 28f, GREY, false, Paint.Align.CENTER, 1100f)
            }
            else -> {
                text(c, s(R.string.quest_party_join), 40f, 140f, 32f, WHITE, true)
                text(c, party.note ?: s(R.string.quest_party_join_note), 40f, 186f, 25f, if (party.note != null) RED else GREY, width = 640f)
                for (i in 0 until PARTY_CODE_LENGTH) {
                    val r = RectF(720f + i * 74 + if (i > 2) 12 else 0, 112f, 720f + i * 74 + 64 + if (i > 2) 12 else 0, 202f)
                    fill(c, r, 16f, if (i == code.length) LIFTED else CARD)
                    code.getOrNull(i)?.let { text(c, it.toString(), r.centerX(), r.centerY(), 42f, WHITE, true, Paint.Align.CENTER) }
                }
                val w = (1144f - 7 * 10) / 8
                PARTY_CODE_ALPHABET.forEachIndexed { i, ch ->
                    val x = 28f + (i % 8) * (w + 10)
                    val y = 226f + (i / 8) * 84
                    t.button(c, RectF(x, y, x + w, y + 74), ch.toString(), size = 32f) { if (code.length < PARTY_CODE_LENGTH) { code += ch; party.note = null } }
                }
                t.button(c, RectF(28f, 576f, 398f, 656f), s(R.string.quest_key_delete)) { code = code.dropLast(1) }
                val ready = code.length == PARTY_CODE_LENGTH && !party.busy
                t.button(c, RectF(414f, 576f, 1172f, 656f), s(if (party.busy) R.string.quest_party_joining else R.string.quest_party_join_now), hot = ready) { if (ready) { party.join(code); code = "" } }
                val start = QuestVr.startParty
                if (start != null) t.button(c, RectF(28f, 672f, 1172f, 744f), s(R.string.quest_party_start), hot = true) { if (!party.busy) start() }
                else text(c, s(R.string.quest_party_start_note), 600f, 708f, 25f, GREY, false, Paint.Align.CENTER, 1130f)
            }
        }
    }

    private fun together(c: Canvas) {
        val t = main
        val p = party.party
        text(c, s(R.string.quest_party_code), 40f, 136f, 25f, GREY)
        text(c, p?.let { formatPartyCode(it.code) } ?: "ABC 234", 40f, 186f, 56f, WHITE, true)
        text(c, s(R.string.quest_party_code_note), 40f, 232f, 23f, GREY, width = 560f)
        text(c, s(R.string.quest_party_code_note_2), 40f, 262f, 23f, GREY, width = 560f)
        // Everybody is in the list, also who found no seat in a small room; many get smaller lines
        val shown = party.friends.take(13)
        val step = ((if (party.lines.isEmpty()) 448f else 330f) / shown.size.coerceAtLeast(1)).coerceIn(34f, 72f)
        shown.forEachIndexed { i, f ->
            val r = RectF(620f, 112f + i * step, 1172f, 112f + i * step + step - 6)
            val big = minOf(28f, step * 0.56f)
            fill(c, r, r.height() / 2, CARD)
            party.drawFace(c, f, r.left + r.height() / 2, r.centerY(), r.height() * 0.4f)
            val status = if (f.me) s(R.string.quest_party_you) else party.statusOf(f) ?: if (party.standing(f)) s(R.string.quest_party_no_seat) else null
            text(c, f.name, r.left + r.height() + 10, r.centerY(), big, WHITE, true, width = if (status == null) 440f else 250f)
            if (status != null) text(c, status, r.right - 24, r.centerY(), minOf(23f, big), if (f.me) GREY else AMBER, false, Paint.Align.RIGHT, 220f)
        }
        text(c, s(R.string.quest_party_react), 40f, 306f, 25f, GREY)
        party.lines.toList().takeLast(((448 - shown.size * step) / 36).toInt().coerceIn(1, 6)).forEachIndexed { i, (who, what) ->
            text(c, "$who:  ${what.replace('\n', ' ')}", 632f, 112f + shown.size * step + 22 + i * 36, 24f, WHITE, width = 540f)
        }
        QuestParty.EMOJI.forEachIndexed { i, emoji ->
            val r = RectF(28f + i * 114, 330f, 28f + i * 114 + 104, 434f)
            val over = t.spot(r) { party.say(emoji) }
            fill(c, r, 24f, if (over) LIFTED else KEY)
            text(c, emoji, r.centerX(), r.centerY(), 54f, WHITE, false, Paint.Align.CENTER)
        }
        t.button(c, RectF(28f, 450f, 588f, 526f), s(R.string.quest_party_say), size = 28f) { startSaying() }
        text(c, party.note ?: s(R.string.quest_party_react_note), 40f, 554f, 22f, if (party.note != null) RED else GREY, width = 560f)
        val y = 584f
        t.button(c, RectF(28f, y, 398f, y + 150), friendsWord(), note = s(R.string.quest_party_names), size = 25f) { nextFriends() }
        val go = p != null && !p.isWatchingHere
        t.button(c, RectF(414f, y, 786f, y + 150), s(if (go) R.string.quest_party_watch else R.string.quest_party_in_sync), hot = go, note = p?.media?.title?.ifEmpty { null }, size = 28f) { if (go) p?.let { QuestVr.watchParty?.invoke(it) } }
        t.button(c, RectF(802f, y, 1172f, y + 150), s(R.string.quest_party_leave), size = 28f) { askLeave() }
    }

    /** Going alone and ending it for everybody are two things; only the host can do the second. */
    private fun askLeave() {
        val p = party.party ?: return
        val end = if (p.isHost && p.members.size > 1) listOf(s(R.string.quest_party_end) to { party.end() }) else emptyList()
        val cancel: Pair<String, () -> Unit> = s(R.string.quest_cancel) to {}
        ask = Ask(s(R.string.quest_party_leave_title), listOf(s(R.string.quest_party_leave_what)) + (if (end.isEmpty()) emptyList() else listOf(s(R.string.quest_party_end_what))), listOf(s(R.string.quest_party_leave_quietly) to { party.leave() }) + end + cancel)
    }

    private fun sleepWord() = if (QuestVr.stopsAtEnd) s(R.string.quest_sleep_end) else sleepAt.let { if (it == 0L) s(R.string.quest_off) else s(R.string.quest_minutes, ((it - now()) / 60_000 + 1).coerceAtLeast(1).toInt()) }

    private fun askSleep() {
        val times = SleepTimer.OPTIONS.map { m -> s(R.string.quest_minutes, m) to { QuestVr.stopAtEnd(false); SleepTimer.set(activity, m) } }
        // Only where the player says when a film is over: not on a live channel, nor in a clip, which it takes for a mistake
        val end = if ((QuestVr.film?.invoke()?.long ?: 0) > SHORT) listOf(s(R.string.quest_sleep_end) to { SleepTimer.set(activity, null); QuestVr.stopAtEnd(true) }) else emptyList()
        val off = if (sleepAt != 0L || QuestVr.stopsAtEnd) listOf(s(R.string.quest_sleep_off) to { SleepTimer.set(activity, null); QuestVr.stopAtEnd(false) }) else emptyList()
        val cancel: Pair<String, () -> Unit> = s(R.string.quest_cancel) to {}
        ask = Ask(s(R.string.quest_sleep), listOf(s(if (party.party == null) R.string.quest_sleep_what else R.string.quest_sleep_what_party)), times + end + off + cancel)
    }

    private fun comfort(c: Canvas) {
        val t = main
        fun at(col: Int, row: Int) = cell(col, row, 3, 108f, 122f)
        t.button(c, at(0, 0), pick(R.string.quest_posture_up, R.string.quest_posture_relaxed, R.string.quest_posture_back, at = room.posture), note = s(R.string.quest_posture)) { room.posture = (room.posture + 1) % 3 }
        t.button(c, at(1, 0), s(if (room.lying) R.string.quest_sit_up else R.string.quest_lie_down), hot = room.lying, note = s(if (room.lying) R.string.quest_lying_note else R.string.quest_lie_note)) { if (room.lying) room.recenter(false) else lieDownSoon() }
        t.button(c, at(2, 0), s(R.string.quest_recenter), note = s(R.string.quest_recenter_note)) { room.recenter(room.lying) }
        t.button(c, at(0, 1), pick(R.string.quest_crowd_none, R.string.quest_crowd_few, R.string.quest_crowd_many, at = room.crowd), note = s(R.string.quest_crowd)) { room.crowd = (room.crowd + 1) % 3 }
        t.button(c, at(1, 1), pick(R.string.quest_lights_on, R.string.quest_lights_auto, at = room.lights), note = s(R.string.quest_lights)) { room.lights = 1 - room.lights }
        t.button(c, at(2, 1), pick(R.string.quest_off, R.string.quest_on, at = room.sound), note = s(R.string.quest_room_sound)) { room.sound = 1 - room.sound; room.soundChanged() }
        t.button(c, cell(0, 0, 2, 384f, 122f), sleepWord(), hot = sleepAt != 0L || QuestVr.stopsAtEnd, note = s(R.string.quest_sleep)) { askSleep() }
        t.button(c, cell(1, 0, 2, 384f, 122f), s(R.string.quest_surprise), note = s(R.string.quest_surprise_note)) { room.surprise() }
        t.slider(c, RectF(44f, 526f, 1156f, 616f), s(R.string.quest_eyes), if (room.eyes == 0) s(R.string.quest_timing_normal) else s(R.string.quest_lift_cm, room.eyes * 2), (room.eyes + 15) / 30f) { room.eyes = (it * 30 + 0.5f).toInt() - 15 }
        t.button(c, cell(0, 0, 3, 634f, 110f), s(R.string.quest_movie), note = s(R.string.quest_movie_note)) { page = Page.MOVIE }
        t.button(c, cell(1, 0, 3, 634f, 110f), s(R.string.quest_tab_controls), note = s(R.string.quest_controls_note)) { page = Page.CONTROLS }
        t.button(c, cell(2, 0, 3, 634f, 110f), s(R.string.quest_check), note = s(R.string.quest_check_note)) { page = Page.CHECK }
        if (counting > 0) { fill(c, RectF(300f, 250f, 900f, 420f), 30f, AMBER); text(c, s(R.string.quest_lie_count, counting), 600f, 335f, 38f, INK, true, Paint.Align.CENTER, 560f) }
    }

    /** What the headset last told about keeping up. */
    var check: QuestCheck? = null
        set(value) {
            field = value
            if (page == Page.CHECK) main.stale = true
        }

    private val runs = QuestRuns(activity.getSharedPreferences("quest_vr", Context.MODE_PRIVATE)) { id, on -> QuestNative.trial(id, on) }

    /** News of the 60-second check. */
    fun trialNews(text: String) {
        val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date())
        if (runs.news(text, check?.headset.orEmpty(), com.nuvio.tv.BuildConfig.VERSION_NAME, date)) { showing = 0; say(s(R.string.quest_run_done), s(R.string.quest_run_done_more), 6_000) }
        if (page == Page.CHECK) main.stale = true
    }

    /** A preview's made-up friend says something. */
    fun heard(who: Int) = party.pretendSaid(who)

    /** Somebody else's pins and setups: a question about the last one's is off. */
    fun newProfile() { ask = null; main.stale = true }

    /** Which saved check the page shows; -1: how it is going now. */
    private var showing = -1

    private fun where() = QuestRuns.Where(room.place.name, brief(room.place.seats[room.seat].name), room.crowd, room.steady)
    private fun crowdWord(n: Int) = pick(R.string.quest_crowd_none, R.string.quest_crowd_few, R.string.quest_crowd_many, at = n)
    private fun size(w: Int, h: Int) = if (w == 0) s(R.string.quest_unavailable) else s(R.string.quest_check_size, w, h)

    private fun verdict(c: Canvas, v: QuestCheck.Verdict, here: String) {
        val word = when (v) {
            QuestCheck.Verdict.COUNTING -> R.string.quest_check_counting
            QuestCheck.Verdict.SMOOTH -> R.string.quest_check_smooth
            QuestCheck.Verdict.UNEVEN -> R.string.quest_check_uneven
            QuestCheck.Verdict.HEAVY -> R.string.quest_check_heavy
            QuestCheck.Verdict.FROZE -> R.string.quest_check_froze
        }
        text(c, s(word), 44f, 128f, 36f, if (v == QuestCheck.Verdict.HEAVY || v == QuestCheck.Verdict.FROZE) RED else AMBER, true, width = 1112f)
        text(c, here, 44f, 170f, 24f, WHITE, width = 1112f)
    }

    private fun rows(c: Canvas, rows: List<Pair<Int, String>>) = rows.forEachIndexed { i, (name, value) ->
        val y = 212f + i * 38
        text(c, s(name), 44f, y, 24f, GREY, width = 400f)
        text(c, value, 450f, y, 24f, WHITE, true, width = 710f)
    }

    private fun ms(t: Float?) = if (t == null) s(R.string.quest_unavailable) else s(R.string.quest_check_ms, t)
    private fun times(drawing: Float?, thinking: Float?) = s(R.string.quest_two, ms(drawing), ms(thinking))
    private fun faults(n: Int, problem: String) = if (n == 0) "0" else s(R.string.quest_check_failed_value, n, problem)

    /** How well this headset keeps up, in words that fit in one picture of the tablet: now, or in a finished check. */
    private fun checkPage(c: Canvas) {
        val t = main
        val q = check
        val run = runs.done.getOrNull(showing)
        if (run != null) {
            verdict(c, run.verdict, s(R.string.quest_run_here, run.text("place"), run.text("seat"), crowdWord(run.int("crowd")), run.text("date")))
            rows(c, listOf(
                R.string.quest_run_length to if (run.old) s(R.string.quest_run_length_old) else s(R.string.quest_run_length_value, run.int("seconds"), run.int("elapsed"), run.int("frames")),
                R.string.quest_run_freezes to if (run.old) s(R.string.quest_unavailable) else s(R.string.quest_run_freezes_value, run.int("freezes"), run.number("frozen")),
                R.string.quest_check_late to s(R.string.quest_check_late_value, run.int("late"), run.int("frames"), run.share),
                R.string.quest_check_sharp to s(R.string.quest_run_sharp, run.int("from"), run.int("to"), run.int("lowest"), run.int("changes")),
                R.string.quest_steady_short to s(if (run.int("steady") == 1) R.string.quest_on else R.string.quest_off),
                R.string.quest_check_size_name to size(run.int("width"), run.int("height")),
                R.string.quest_check_both to times(run.time("drawing"), run.time("thinking")),
                R.string.quest_check_place to s(R.string.quest_check_turn_value, run.int("placeLost"), run.int("placeSeconds")),
                R.string.quest_check_turn to s(R.string.quest_check_turn_value, run.int("turnLost"), run.int("turnSeconds")),
                R.string.quest_check_failed to faults(run.int("failed"), run.text("problem")),
                R.string.quest_check_headset to s(R.string.quest_two, run.text("headset"), run.text("build")),
            ))
        } else if (q == null) text(c, s(R.string.quest_check_wait), 600f, 400f, 30f, GREY, false, Paint.Align.CENTER, 1100f)
        else {
            verdict(c, q.verdict, s(R.string.quest_check_here, room.place.name, brief(room.place.seats[room.seat].name), crowdWord(room.crowd)))
            rows(c, listOf(
                R.string.quest_check_late to s(R.string.quest_check_late_value, q.late, q.frames, q.lateShare),
                R.string.quest_check_sharp to s(R.string.quest_percent, q.sharp),
                R.string.quest_check_size_name to size(q.width, q.height),
                R.string.quest_check_detail to pick(R.string.quest_check_low, R.string.quest_check_normal, R.string.quest_check_high, at = q.detail),
                R.string.quest_check_both to times(q.drawing, q.thinking),
                R.string.quest_check_place to s(R.string.quest_check_place_value, q.placeLost, q.placeSeconds, q.guessedSeconds),
                R.string.quest_check_turn to s(R.string.quest_check_turn_value, q.turnLost, q.turnSeconds),
                R.string.quest_check_failed to faults(q.failed, q.problem),
                R.string.quest_check_headset to s(R.string.quest_two, q.headset, com.nuvio.tv.BuildConfig.VERSION_NAME),
            ))
            if (room.stopped.isNotEmpty()) text(c, s(R.string.quest_check_stopped, room.stopped), 44f, 596f, 21f, RED, width = 1112f)
        }
        fun low(i: Int) = cell(i, 0, 4, 634f, 110f)
        if (run != null) t.button(c, low(0), s(R.string.quest_run_clear), size = 25f, note = s(R.string.quest_run_clear_note)) { runs.clear(); showing = -1 }
        else t.button(c, low(0), if (q?.first == false) s(R.string.quest_steady_only) else pick(R.string.quest_off, R.string.quest_on, at = room.steady), size = 25f, note = s(R.string.quest_steady)) { if (q?.first != false) room.steady = 1 - room.steady }
        val left = runs.left
        t.button(c, low(1), if (left == null) s(R.string.quest_run_start) else s(R.string.quest_run_left, left), hot = left != null, size = 25f, note = s(if (left == null) R.string.quest_run_start_note else if (playing) R.string.quest_run_stop else R.string.quest_run_waits)) {
            if (left != null) runs.cancel() else if (q != null) { runs.start(where()); showing = -1 }
        }
        t.button(c, low(2), if (runs.done.isEmpty()) s(R.string.quest_run_none) else if (run == null) s(R.string.quest_run_show) else s(R.string.quest_run_which, showing + 1, runs.done.size), size = 25f, note = s(R.string.quest_run_saved)) {
            showing = if (showing + 1 < runs.done.size) showing + 1 else -1
        }
        t.button(c, low(3), s(R.string.quest_tab_comfort), size = 25f, note = s(R.string.quest_check_back)) { page = Page.COMFORT }
    }

    /** Both controllers, with what every button does; whatever is pressed lights up. */
    private fun controlsPage(c: Canvas) {
        for (hand in 0..1) {
            val m = if (hand == 0) -1f else 1f
            val x0 = if (hand == 0) 28f else 742f
            controls.lines(hand).forEachIndexed { i, line ->
                val r = RectF(x0, 104f + i * 82, x0 + 430f, 104f + i * 82 + 76)
                val lit = line.part >= 0 && controls.pressed(hand, line.part)
                fill(c, r, 18f, if (lit) AMBER else CARD)
                text(c, s(line.name), r.left + 18, r.top + 23, 22f, if (lit) INK else AMBER, true, width = 400f)
                text(c, line.does, r.left + 18, r.top + 53, 22f, if (lit) INK else WHITE, width = 400f)
            }
            val cx = 600f + m * 66f
            val cy = 270f
            fill(c, RectF(cx - 27, cy + 30, cx + 27, cy + 190), 27f, KEY)
            fill(c, RectF(cx - 60, cy - 80, cx + 60, cy + 56), 58f, LIFTED)
            QuestControls.SHAPES.forEach { (part, at) ->
                val r = if (hand == 0) RectF(cx - at.right, cy + at.top, cx - at.left, cy + at.bottom) else RectF(cx + at.left, cy + at.top, cx + at.right, cy + at.bottom)
                fill(c, r, minOf(r.width(), r.height()) / 2, if (controls.pressed(hand, part)) AMBER else GREY)
                val letter = when (part) { QuestControls.UPPER -> if (hand == 0) "Y" else "B"; QuestControls.LOWER -> if (hand == 0) "X" else "A"; else -> null }
                if (letter != null) text(c, letter, r.centerX(), r.centerY(), 21f, INK, true, Paint.Align.CENTER)
            }
            if (hand == 0) fill(c, RectF(cx + 4, cy + 26, cx + 24, cy + 40), 7f, if (controls.pressed(0, QuestControls.MENU_PART)) AMBER else GREY)
        }
        text(c, s(R.string.quest_controls_try_1), 600f, 520f, 21f, GREY, false, Paint.Align.CENTER, 270f)
        text(c, s(R.string.quest_controls_try_2), 600f, 548f, 21f, GREY, false, Paint.Align.CENTER, 270f)
        text(c, s(R.string.quest_controls_both), 820f, 620f, 21f, GREY, width = 350f)
        text(c, s(R.string.quest_controls_both_2), 820f, 648f, 21f, GREY, width = 350f)
        val last = controls.lastPressed()
        if (last == null) text(c, s(R.string.quest_controls_hand), 600f, 716f, 22f, GREY, false, Paint.Align.CENTER, 1120f)
        else text(c, s(R.string.quest_controls_last, s(last.name), last.does), 600f, 716f, 32f, AMBER, true, Paint.Align.CENTER, 1140f)
    }

    private var counting = 0

    /** A few seconds to lie back and look at the ceiling; then that is where the screen goes. */
    private fun lieDownSoon() {
        if (counting > 0) return
        counting = 5
        main.stale = true
        handler.post(object : Runnable {
            override fun run() {
                if (counting <= 0) return
                counting--
                main.stale = true
                if (counting == 0) { room.recenter(true); QuestNative.tick(1) } else handler.postDelayed(this, 1000)
            }
        })
    }

    // ---- typing ----

    private var line: InputConnection? = null
    private var lineFor: android.view.View? = null
    private var shift = false
    private var symbols = false
    private var closedFor: android.view.View? = null

    /** Writing a message for the party, on the keyboard's own top line. */
    private var saying: String? = null

    private fun startSaying() {
        saying = ""
        typing = true
        shift = true
        symbols = false
        keys.stale = true
    }

    fun checkTyping() {
        if (saying != null) return
        val box = runCatching { activity.editor() }.getOrNull()
        if (box == null) closedFor = null
        if (box != null && box === closedFor) return
        val on = box != null
        if (on == typing && box === lineFor) return
        typing = on
        lineFor = box
        line = null
        shift = false
        symbols = false
        keys.stale = true
        lastTouch = now()
    }

    private fun closeKeys() {
        closedFor = lineFor
        saying = null
        typing = false
        line = null
        lineFor = null
        open = true
    }

    private fun connection(): InputConnection? = line ?: lineFor?.let { v -> runCatching { v.onCreateInputConnection(EditorInfo()) }.getOrNull()?.also { line = it } }

    private fun type(t: String) {
        saying?.let { if (it.length < 200) saying = it + t; shift = false; return }
        if (connection()?.commitText(t, 1) != true) { line = null; connection()?.commitText(t, 1) }
        if (shift) shift = false
    }

    private fun erase() {
        saying?.let { saying = it.dropLast(1); return }
        val c = connection() ?: return
        val chosen = runCatching { c.getSelectedText(0) }.getOrNull()
        if (!chosen.isNullOrEmpty()) c.commitText("", 1) else if (!c.deleteSurroundingText(1, 0)) line = null
    }

    private fun enter() {
        saying?.let { party.say(it); closeKeys(); return }
        val info = EditorInfo()
        val c = lineFor?.let { v -> runCatching { v.onCreateInputConnection(info) }.getOrNull() } ?: return
        line = c
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        c.performEditorAction(if (action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) EditorInfo.IME_ACTION_DONE else action)
        closeKeys()
    }

    private fun paintKeys(c: Canvas) {
        val rows = if (symbols) SYMBOLS else LETTERS
        val gap = 10f
        val kw = (1400f - 56 - 10 * gap) / 11
        val kh = 94f
        val message = saying
        if (message != null && !symbols) { // The message takes the place of the numbers
            fill(c, RectF(28f, 24f, 1372f, 24f + kh), 20f, CARD)
            paint.typeface = medium; paint.textSize = 36f
            var end: String = message
            while (paint.measureText(end) > 1270f) end = end.drop(1)
            text(c, message.ifEmpty { s(R.string.quest_party_say_hint) }.let { if (message.isEmpty()) it else "$end|" }, 60f, 24f + kh / 2, 36f, if (message.isEmpty()) GREY else WHITE, true)
        }
        rows.forEachIndexed { row, chars ->
            if (row == 0 && message != null && !symbols) return@forEachIndexed
            val from = 28f + (11 - chars.length) * (kw + gap) / 2 * (if (row == 0) 0f else 1f)
            chars.forEachIndexed { i, ch ->
                val t = if (shift) ch.uppercase() else ch.toString()
                keys.button(c, RectF(from + i * (kw + gap), 24f + row * (kh + gap), from + i * (kw + gap) + kw, 24f + row * (kh + gap) + kh), t, size = 38f) { type(t) }
            }
        }
        val y = 24f + 4 * (kh + gap)
        var x = 28f
        fun key(wide: Float, label: String, hot: Boolean = false, press: () -> Unit) { keys.button(c, RectF(x, y, x + wide, y + kh), label, hot, size = 28f, press = press); x += wide + gap }
        key(150f, s(R.string.quest_key_shift), shift) { shift = !shift }
        key(150f, s(if (symbols) R.string.quest_key_letters else R.string.quest_key_symbols)) { symbols = !symbols }
        key(430f, s(R.string.quest_key_space)) { type(" ") }
        key(180f, s(R.string.quest_key_delete)) { erase() }
        key(160f, s(R.string.quest_key_close)) { closeKeys() }
        key(1400f - 28 - x, s(if (saying != null) R.string.quest_party_send else R.string.quest_key_done), true) { enter() }
    }

    private companion object {
        const val MAIN = 0
        const val MENU = 1
        const val KEYS = 2
        const val HINT = 3
        const val NOTE = 4
        const val SHORT = 121_000L
        val REPLAYS = listOf(0, 5, 8, 15)
        const val PANEL = 0xF217141D.toInt()
        const val CARD = 0xFF26222E.toInt()
        const val KEY = 0xFF2B2733.toInt()
        const val LIFTED = 0xFF4A4359.toInt()
        const val TRACK = 0xFF3A3545.toInt()
        const val AMBER = 0xFFF0B45A.toInt()
        const val AMBER_LIT = 0xFFFFCB7D.toInt()
        const val INK = 0xFF1B1206.toInt()
        const val WHITE = 0xFFF3EDE2.toInt()
        const val GREY = 0xFFBDB3C8.toInt()
        const val RED = 0xFFFF7A66.toInt()
        val LETTERS = listOf("1234567890-", "qwertyuiop", "asdfghjkl@", "zxcvbnm._")
        val SYMBOLS = listOf("1234567890+", "!?#$%&*()=", "/\\:;'\",~<>", "[]{}|^`-_")
    }
}
