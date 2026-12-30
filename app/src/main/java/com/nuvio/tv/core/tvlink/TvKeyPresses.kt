package com.nuvio.tv.core.tvlink

import android.annotation.SuppressLint
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inspector.WindowInspector

/** Hands the phone's button presses to whichever of Nuvio's own windows has the highlight, its pop-ups included. Main thread. */
internal class TvKeyPresses(private val onHome: () -> Unit) {
    private class Press(val phone: String, val key: TvKey, val view: View, val since: Long, var repeats: Int = 0)

    private val main = Handler(Looper.getMainLooper())
    private var held: Press? = null
    /** A phone that went quiet mid-press must not leave a button held down. */
    private val letGo = Runnable { finish(cancelled = true) }

    fun press(phone: String, key: TvKey, phase: KeyPhase) {
        if (key == TvKey.HOME) { if (phase == KeyPhase.UP) onHome(); return }
        val window = focusedWindow()
        if (held != null && held?.view !== window) finish(cancelled = true)
        when (phase) {
            KeyPhase.DOWN -> {
                finish(cancelled = true)
                held = Press(phone, key, window ?: return, SystemClock.uptimeMillis()).also { send(it, KeyEvent.ACTION_DOWN) }
            }
            KeyPhase.REPEAT -> held?.takeIf { it.phone == phone && it.key == key }?.let { it.repeats++; send(it, KeyEvent.ACTION_DOWN) }
            KeyPhase.UP, KeyPhase.CANCEL -> if (held?.phone == phone && held?.key == key) finish(cancelled = phase == KeyPhase.CANCEL)
        }
        main.removeCallbacks(letGo)
        if (held != null) main.postDelayed(letGo, HELD_MS)
    }

    fun left(phone: String) { if (held?.phone == phone) finish(cancelled = true) }

    private fun finish(cancelled: Boolean) {
        main.removeCallbacks(letGo)
        val press = held ?: return
        held = null
        send(press, KeyEvent.ACTION_UP, cancelled)
    }

    private fun send(press: Press, action: Int, cancelled: Boolean = false) {
        val code = when (press.key) {
            TvKey.UP -> KeyEvent.KEYCODE_DPAD_UP
            TvKey.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
            TvKey.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
            TvKey.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            TvKey.SELECT -> KeyEvent.KEYCODE_DPAD_CENTER
            TvKey.BACK -> KeyEvent.KEYCODE_BACK
            TvKey.HOME -> return
        }
        val down = action == KeyEvent.ACTION_DOWN
        val flags = if (cancelled) KeyEvent.FLAG_CANCELED else if (down && press.repeats == 1) KeyEvent.FLAG_LONG_PRESS else 0
        press.view.dispatchKeyEvent(
            KeyEvent(press.since, SystemClock.uptimeMillis(), action, code, if (down) press.repeats else 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags, InputDevice.SOURCE_DPAD)
        )
    }

    companion object {
        private const val HELD_MS = 2_000L

        /** Nuvio's window the TV's own remote would reach now, or null while another app is in front. */
        fun focusedWindow(): View? = windows().lastOrNull { it.hasWindowFocus() }

        @Suppress("UNCHECKED_CAST")
        @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
        private fun windows(): List<View> = runCatching {
            if (Build.VERSION.SDK_INT >= 29) return WindowInspector.getGlobalWindowViews()
            // Before Android 10 there is no public way; Android's own test tools read the same list.
            val global = Class.forName("android.view.WindowManagerGlobal")
            val views = global.getDeclaredField("mViews").apply { isAccessible = true }.get(global.getMethod("getInstance").invoke(null))
            (views as List<View>).toList()
        }.getOrDefault(emptyList())
    }
}
