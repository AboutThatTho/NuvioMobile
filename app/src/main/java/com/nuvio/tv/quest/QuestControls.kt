package com.nuvio.tv.quest

import android.graphics.RectF
import android.view.KeyEvent
import com.nuvio.tv.R
import kotlin.math.abs

/**
 * What the buttons and thumbsticks of the two controllers do. The trigger, grabbing a tablet and A on something that can
 * be picked are the pointer's business ([QuestTablets.pointer]); how presses are told apart is in cpp/vr/control.h.
 */
class QuestControls(private val activity: QuestVrActivity, private val room: QuestRoom, private val host: Host) {
    interface Host {
        val typing: Boolean
        /** The page that explains the buttons is open: there they only light up. */
        val trying: Boolean
        val overMenu: Boolean
        fun touched()
        fun wakeOnly(): Boolean
        fun closeKeys()
        fun toggle()
        fun scrollMenu(by: Int)
        fun changeVolume(by: Int): Int
        fun note(text: String)
        fun lit()
        /** The thumbstick may not change the seat now; says so, once. */
        fun seatLocked(): Boolean
        /** Closes the question on the tablet, if there is one. */
        fun cancel(): Boolean
    }

    /** The parts of each controller that are pressed right now. */
    private val down = Array(2) { BooleanArray(PARTS) }
    fun pressed(hand: Int, part: Int) = down[hand][part]

    private var last = 0 to -1
    private var lastAt = -9_000L

    /** What was pressed last, for a few seconds: its name and what it does, to say it in large letters. */
    fun lastPressed(): Line? = if (now() - lastAt > 4_000) null else lines(last.first).firstOrNull { it.part == last.second }

    private fun s(id: Int, vararg a: Any): String = activity.getString(id, *a)
    private fun now() = android.os.SystemClock.uptimeMillis()

    fun button(hand: Int, button: Int, on: Boolean) {
        if (button >= RAW) { // Only for the picture of the controllers
            down[hand and 1][(button - RAW).coerceIn(0, PARTS - 1)] = on
            if (on) { last = hand and 1 to button - RAW; lastAt = now() }
            if (host.trying) host.lit()
            return
        }
        if (button == HAND) { room.hand = hand; return }
        if (!on) return
        host.touched()
        if (host.wakeOnly()) return
        if (host.trying && button != MENU) return
        when (button) {
            A -> if (QuestVr.watching) activity.key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            B -> if (host.typing) host.closeKeys() else if (!host.cancel()) activity.key(KeyEvent.KEYCODE_BACK)
            HOME -> if (!QuestVr.watching && QuestVr.dialogs.isEmpty()) QuestVr.goHome()
            RECENTER -> { room.recenter(room.lying); host.note(s(R.string.quest_note_centered)) }
            TAP, MENU -> if (host.typing) host.closeKeys() else host.toggle()
        }
    }

    private val flicked = IntArray(5)

    /** One step per push of the stick. */
    private fun flick(slot: Int, v: Float): Int? {
        val d = if (v > 0.6f) 1 else if (v < -0.6f) -1 else if (abs(v) < 0.35f) 0 else return null
        if (flicked[slot] == d) return null
        flicked[slot] = d
        return d.takeIf { it != 0 }
    }

    /** [hand] 0 or 1; 2 or 3 while the side button is held. Only one of [x] and [y] is ever more than nothing. */
    fun stick(hand: Int, x: Float, y: Float) {
        if (x != 0f || y != 0f) host.touched() else pushes = 0
        if (host.trying) return
        if (hand >= 2) {
            flick(0, y)?.let {
                room.size = (room.size + it).coerceIn(0, 2)
                host.note(s(R.string.quest_note_screen, s(SIZES[room.size])))
            }
            flick(1, x)?.let { wind(it * 60_000L) }
            return
        }
        if (hand != room.hand) { // The hand that doesn't point: change seat
            flick(2, x)?.let { if (!host.seatLocked()) room.step(it, 0) }
            flick(3, y)?.let { if (!host.seatLocked()) room.step(0, -it) }
            return
        }
        val list = QuestVr.panelOpen?.invoke() == true
        val channel = QuestVr.channel
        when {
            host.overMenu -> flick(4, y)?.let { host.scrollMenu(-it * 3) }
            !QuestVr.watching || list -> scroll(x, y)
            channel != null -> { flick(4, y)?.let(channel); volume(x) }
            QuestVr.playerKeys != null -> { skip(x); volume(y) }
            else -> scroll(x, y)
        }
    }

    private fun scroll(x: Float, y: Float) {
        // Gently pushed it creeps, pushed over it flies
        fun speed(v: Float) = v * (0.08f + 0.42f * abs(v))
        if (activity.pointsAtScreen && (x != 0f || y != 0f)) activity.scroll(-speed(x), speed(y))
    }

    private var pushes = 0
    private var pushedAt = 0L

    /** True for the first moment of a push and then again and again while it is held. */
    private fun again(v: Float, every: Long): Boolean {
        if (abs(v) < 0.5f || pushes > 0 && now() - pushedAt < (if (pushes == 1) 380L else every)) return false
        pushes++
        pushedAt = now()
        return true
    }

    private fun volume(v: Float) {
        if (again(v, 130)) host.note(s(R.string.quest_note_volume, host.changeVolume(if (v > 0) 1 else -1)))
    }

    /** Ten seconds at a time; the longer it is held, the bigger the steps. */
    private fun skip(v: Float) {
        if (!again(v, 300)) return
        activity.key(if (v > 0) KeyEvent.KEYCODE_MEDIA_FAST_FORWARD else KeyEvent.KEYCODE_MEDIA_REWIND, pushes - 1)
        QuestVr.film?.invoke()?.let { host.note(place(it.at, it)) }
    }

    private fun wind(by: Long) {
        val film = QuestVr.film?.invoke() ?: return
        val to = (film.at + by).coerceIn(0L, (film.long - 5_000L).coerceAtLeast(0L))
        QuestVr.seekTo?.invoke(to)
        host.note(place(to, film))
    }

    private fun place(at: Long, film: QuestVr.Film): String {
        fun time(ms: Long) = android.text.format.DateUtils.formatElapsedTime(ms / 1000)
        return s(R.string.quest_note_place, time(at), time(film.long))
    }

    // ---- the page that explains them ----

    class Line(val part: Int, val name: Int, val does: String)

    /** Every button of a controller, from the top down, with what it does for that hand right now. */
    fun lines(hand: Int): List<Line> {
        val points = hand == room.hand
        return listOfNotNull(
            Line(TRIGGER, R.string.quest_part_trigger, s(R.string.quest_does_trigger)),
            Line(SIDE, R.string.quest_part_side, s(R.string.quest_does_side)),
            Line(STICK, R.string.quest_part_stick, s(if (points) R.string.quest_does_stick else R.string.quest_does_stick_seat)),
            Line(CLICK, R.string.quest_part_click, s(R.string.quest_does_click)),
            Line(UPPER, if (hand == 0) R.string.quest_part_y else R.string.quest_part_b, s(R.string.quest_does_b)),
            Line(LOWER, if (hand == 0) R.string.quest_part_x else R.string.quest_part_a, s(R.string.quest_does_a)),
            Line(MENU_PART, R.string.quest_part_menu, s(R.string.quest_does_menu)).takeIf { hand == 0 },
        )
    }

    companion object {
        // What control.h says
        const val A = 0
        const val B = 1
        const val RECENTER = 2
        const val TAP = 3
        const val MENU = 4
        const val HOME = 5
        const val HAND = 6
        const val RAW = 10

        const val TRIGGER = 0
        const val SIDE = 1
        const val LOWER = 2
        const val UPPER = 3
        const val CLICK = 4
        const val MENU_PART = 5
        const val PARTS = 6
        /** Not a button: its line lights up with nothing. */
        const val STICK = -1

        val SIZES = intArrayOf(R.string.quest_small, R.string.quest_medium, R.string.quest_large)

        /** Where the parts are on the drawing of a right-hand controller, from its middle; the left one is its mirror image. */
        val SHAPES: List<Pair<Int, RectF>> = listOf(
            TRIGGER to RectF(-34f, -118f, 30f, -72f),
            SIDE to RectF(-58f, 74f, -30f, 142f),
            CLICK to RectF(-46f, -50f, 6f, 2f),
            UPPER to RectF(14f, -44f, 46f, -12f),
            LOWER to RectF(12f, -4f, 44f, 28f),
        )
    }
}
