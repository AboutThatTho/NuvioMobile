package com.nuvio.tv.launcher

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nuvio.tv.R

/** Where the picture-in-picture window sits: anywhere along the screen's edge ([column] and [row] 0 to 2), never the middle. */
enum class PipSpot(val column: Int, val row: Int) {
    TOP_LEFT(0, 0), TOP(1, 0), TOP_RIGHT(2, 0),
    LEFT(0, 1), RIGHT(2, 1),
    BOTTOM_LEFT(0, 2), BOTTOM(1, 2), BOTTOM_RIGHT(2, 2);

    /** One press of an arrow: the next spot that way, stepping over the middle; the same spot at the edge. */
    fun moved(dx: Int, dy: Int): PipSpot = at(column + dx, row + dy) ?: at(column + 2 * dx, row + 2 * dy) ?: this

    private fun at(column: Int, row: Int) = entries.firstOrNull { it.column == column && it.row == row }
}

/** The window's width, as a part of the screen's. */
enum class PipSize(val fraction: Float, @StringRes val label: Int) {
    SMALL(0.3f, R.string.pip_size_small),
    MEDIUM(0.4f, R.string.pip_size_medium),
    LARGE(0.5f, R.string.pip_size_large)
}

/**
 * The picture-in-picture window's state, shared by nuTube and Live TV ([PipWindowHost] draws it). The window takes no
 * focus, so the remote keeps working the page underneath; holding Back goes to it ([onKey]) and opens its menu.
 *
 * Everything here runs on the main thread.
 */
object PipWindow {
    private const val PREFS = "launcher_pip"
    private const val KEY_SPOT = "spot"
    private const val KEY_SIZE = "size"
    /** Back held this long goes to the window. */
    private const val HOLD_MS = 500L

    var spot by mutableStateOf(PipSpot.BOTTOM_RIGHT)
        private set
    var size by mutableStateOf(PipSize.MEDIUM)
        private set

    /** The window is on screen. */
    var showing by mutableStateOf(false)
        private set
    /** Back is being held: the window lights up, and its menu opens when Back is let go. */
    var held by mutableStateOf(false)
        private set
    var menuOpen by mutableStateOf(false)
        private set
    /** The arrows move the window. */
    var moving by mutableStateOf(false)
        private set

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val hold = Runnable { if (showing && backDown) held = true }
    private var backDown = false
    /** OK or Back went down while moving: letting it go ends the move (not the OK that picked Move Window). */
    private var finishing = false
    /** The OK that pressed a Picture-in-Picture button is still down: its release isn't a click on the next page. */
    private var swallowOk = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Reads the saved size and place. */
    fun load(context: Context) {
        val p = prefs(context)
        spot = PipSpot.entries.firstOrNull { it.name == p.getString(KEY_SPOT, null) } ?: PipSpot.BOTTOM_RIGHT
        size = PipSize.entries.firstOrNull { it.name == p.getString(KEY_SIZE, null) } ?: PipSize.MEDIUM
    }

    fun saveSize(context: Context, value: PipSize) {
        size = value
        prefs(context).edit().putString(KEY_SIZE, value.name).apply()
    }

    fun saveSpot(context: Context) {
        prefs(context).edit().putString(KEY_SPOT, spot.name).apply()
    }

    fun onShowing(on: Boolean) {
        showing = on
        main.removeCallbacks(hold)
        backDown = false
        finishing = false
        held = false
        menuOpen = false
        moving = false
    }

    /** A Picture-in-Picture button that acts while OK is still down was pressed (Live TV's play bar). */
    fun swallowHeldOk() { swallowOk = true }

    fun openMenu() { menuOpen = true }

    fun closeMenu() { menuOpen = false }

    fun startMoving() {
        menuOpen = false
        finishing = false
        moving = true
    }

    /**
     * First look at the remote's keys while the window shows (LauncherHost). Returns true when the key was the
     * window's: the rest of a held Back, or anything that moves the window. The start of a Back press goes on to the
     * page as usual, so a short press is still the page's Back.
     */
    fun onKey(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        if (swallowOk && isOk(event.keyCode)) {
            val newPress = down && event.repeatCount == 0
            if (newPress || !down) swallowOk = false
            if (!newPress) return true
        }
        if (!showing || menuOpen) return false
        if (moving) return onMoveKey(event.keyCode, down, event.repeatCount)
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return false
        if (down && event.repeatCount == 0) {
            held = false
            backDown = true
            main.removeCallbacks(hold)
            main.postDelayed(hold, HOLD_MS)
            return false
        }
        // A press that began before the window was there isn't its own.
        if (!backDown) return false
        if (down) return true
        backDown = false
        main.removeCallbacks(hold)
        // Judged by the clock too: a busy page can be late to mark the hold.
        val wasHeld = held || event.eventTime - event.downTime >= HOLD_MS
        held = false
        if (wasHeld) menuOpen = true
        return wasHeld
    }

    private fun isOk(keyCode: Int) = keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER

    private fun onMoveKey(keyCode: Int, down: Boolean, repeat: Int): Boolean {
        val step = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0
            KeyEvent.KEYCODE_DPAD_UP -> 0 to -1
            KeyEvent.KEYCODE_DPAD_DOWN -> 0 to 1
            else -> null
        }
        if (step != null) {
            if (down) spot = spot.moved(step.first, step.second)
            return true
        }
        if (!isOk(keyCode) && keyCode != KeyEvent.KEYCODE_BACK) return false
        if (down) {
            if (repeat == 0) finishing = true
        } else if (finishing) {
            finishing = false
            moving = false
        }
        return true
    }
}
