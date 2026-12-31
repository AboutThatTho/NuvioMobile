package com.nuvio.tv.thor

import android.app.Activity
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.max

/**
 * L2 and R2 however the Thor reports them: as buttons (KEYCODE_BUTTON_L2 / R2), as analog trigger axes
 * (AXIS_LTRIGGER / RTRIGGER, or BRAKE / GAS), or both. A trigger pulled past 60% presses (released under 30%, so a
 * half-held trigger doesn't flutter) and goes through the same path as the button; when a device sends both for one
 * pull, the first one to arrive wins and the other is swallowed for [SAME_PULL_MS].
 */
object ThorTriggers {
    private const val PRESS = 0.6f
    private const val RELEASE = 0.3f
    private const val SAME_PULL_MS = 300L
    private val held = BooleanArray(2)
    private val sentDown = BooleanArray(2)
    private val lastAnalog = LongArray(2)
    private val lastDigital = LongArray(2)
    private val swallowing = BooleanArray(2)
    @Volatile private var synthesizing = false

    /** A joystick's axes moved (either window). Never consumes the event: the sticks still need it. */
    fun motion(event: MotionEvent, activity: Activity?) {
        if (event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return
        if (event.action != MotionEvent.ACTION_MOVE) return
        edge(0, max(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)), activity)
        edge(1, max(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS)), activity)
    }

    private fun edge(i: Int, value: Float, activity: Activity?) {
        val pressed = if (held[i]) value > RELEASE else value > PRESS
        if (pressed == held[i]) return
        held[i] = pressed
        val now = SystemClock.uptimeMillis()
        if (pressed) {
            lastAnalog[i] = now
            if (now - lastDigital[i] < SAME_PULL_MS) return // the button already pressed it
            sentDown[i] = true
            send(i, KeyEvent.ACTION_DOWN, activity)
        } else if (sentDown[i]) {
            sentDown[i] = false
            send(i, KeyEvent.ACTION_UP, activity)
        }
    }

    private fun send(i: Int, action: Int, activity: Activity?) {
        val host = activity ?: return
        val now = SystemClock.uptimeMillis()
        val code = if (i == 0) KeyEvent.KEYCODE_BUTTON_L2 else KeyEvent.KEYCODE_BUTTON_R2
        val event = KeyEvent(now, now, action, code, 0, 0, KeyCharacterMap_VIRTUAL, 0, 0, InputDevice.SOURCE_GAMEPAD)
        synthesizing = true
        try { host.dispatchKeyEvent(event) } finally { synthesizing = false }
    }

    /** An L2 / R2 button event: false when it's the same pull the trigger's axis already pressed (swallow it). */
    fun digital(event: KeyEvent): Boolean {
        if (synthesizing) return true
        val i = when (event.keyCode) { KeyEvent.KEYCODE_BUTTON_L2 -> 0; KeyEvent.KEYCODE_BUTTON_R2 -> 1; else -> return true }
        val now = SystemClock.uptimeMillis()
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0) {
                swallowing[i] = now - lastAnalog[i] < SAME_PULL_MS || sentDown[i]
                if (!swallowing[i]) lastDigital[i] = now
            }
            return !swallowing[i]
        }
        val pass = !swallowing[i]
        swallowing[i] = false
        return pass
    }

    private const val KeyCharacterMap_VIRTUAL = -1
}
