package com.nuvio.app.features.player.dualscreen

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.max

/**
 * Controller input for the whole app (not just the player):
 *  - Keys pressed while the bottom screen has focus are sent on to the main screen, so the
 *    D-pad always moves through the app on top.
 *  - A selects, like the centre of a D-pad, wherever the app has focus.
 *  - The left stick moves a pointer on the main screen and A taps where it points; the right
 *    stick scrolls. This reaches every button, even ones the D-pad can't.
 */
internal object DualScreenInput {
    private const val POINTER_ACTIVE_MS = 3_500L
    private const val FRAME_MS = 16L

    private val handler = Handler(Looper.getMainLooper())
    private var cursor: TouchpadCursor? = null
    private var pixelsPerFrame = 24f
    private var leftX = 0f
    private var leftY = 0f
    private var rightX = 0f
    private var rightY = 0f
    private var scrolling = false
    private var ticking = false
    private var lastPointerMove = 0L

    fun attach(activity: Activity, touchCursor: TouchpadCursor) {
        cursor = touchCursor
        pixelsPerFrame = activity.resources.displayMetrics.density * 9f
    }

    fun detach(touchCursor: TouchpadCursor) {
        if (cursor !== touchCursor) return
        stopScroll()
        cursor = null
        leftX = 0f
        leftY = 0f
        rightX = 0f
        rightY = 0f
    }

    /** The stick pointer was moved a moment ago, so A taps where it points. */
    fun pointerActive(): Boolean =
        cursor != null && SystemClock.uptimeMillis() - lastPointerMove < POINTER_ACTIVE_MS

    fun clickAtPointer() {
        lastPointerMove = SystemClock.uptimeMillis()
        cursor?.click()
    }

    /** A is "select": the app's own focus handling only knows the D-pad centre and Enter. */
    fun translateForApp(event: KeyEvent): KeyEvent? {
        if (event.keyCode != KeyEvent.KEYCODE_BUTTON_A) return null
        return KeyEvent(
            event.downTime,
            event.eventTime,
            event.action,
            KeyEvent.KEYCODE_DPAD_CENTER,
            event.repeatCount,
            event.metaState,
            event.deviceId,
            event.scanCode,
            event.flags,
            event.source,
        )
    }

    /** Keys that move through or act on the main screen's app. */
    fun isNavigationKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_TAB,
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_BUTTON_X,
        KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_BUTTON_L1,
        KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_PAGE_UP,
        KeyEvent.KEYCODE_PAGE_DOWN,
        KeyEvent.KEYCODE_MOVE_HOME,
        KeyEvent.KEYCODE_MOVE_END,
        -> true
        else -> false
    }

    /** Analog sticks: returns true when the event was used for the pointer or scrolling. */
    fun onGenericMotion(event: MotionEvent): Boolean {
        if (cursor == null) return false
        if (event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return false
        if (event.action != MotionEvent.ACTION_MOVE) return false
        leftX = axis(event, MotionEvent.AXIS_X)
        leftY = axis(event, MotionEvent.AXIS_Y)
        rightX = axis(event, MotionEvent.AXIS_Z)
        rightY = axis(event, MotionEvent.AXIS_RZ)
        val moving = leftX != 0f || leftY != 0f || rightX != 0f || rightY != 0f
        if (!moving) stopScroll()
        if (moving && !ticking) {
            ticking = true
            handler.post(frame)
        }
        // Report the D-pad's hat axes as unused, so Android still turns them into D-pad presses.
        return moving || event.getAxisValue(MotionEvent.AXIS_HAT_X) == 0f && event.getAxisValue(MotionEvent.AXIS_HAT_Y) == 0f
    }

    private val frame = object : Runnable {
        override fun run() {
            val touchCursor = cursor
            if (touchCursor == null) {
                ticking = false
                return
            }
            if (leftX != 0f || leftY != 0f) {
                touchCursor.moveBy(curve(leftX) * pixelsPerFrame, curve(leftY) * pixelsPerFrame)
                lastPointerMove = SystemClock.uptimeMillis()
            }
            if (rightX != 0f || rightY != 0f) {
                if (!scrolling) {
                    touchCursor.beginScroll()
                    scrolling = true
                }
                // Pushing the stick down moves the page down, like dragging it up with a finger.
                touchCursor.scrollBy(-curve(rightX) * pixelsPerFrame, -curve(rightY) * pixelsPerFrame)
                lastPointerMove = SystemClock.uptimeMillis()
            } else {
                stopScroll()
            }
            if (leftX != 0f || leftY != 0f || rightX != 0f || rightY != 0f) {
                handler.postDelayed(this, FRAME_MS)
            } else {
                ticking = false
            }
        }
    }

    private fun stopScroll() {
        if (scrolling) {
            cursor?.endScroll()
            scrolling = false
        }
    }

    private fun axis(event: MotionEvent, axis: Int): Float {
        val value = event.getAxisValue(axis)
        val flat = event.device?.getMotionRange(axis, event.source)?.flat ?: 0f
        val deadZone = max(flat, 0.2f)
        return if (abs(value) < deadZone) 0f else value
    }

    /** Gentle near the centre for small adjustments, fast at full tilt. */
    private fun curve(value: Float): Float = value * abs(value)
}
