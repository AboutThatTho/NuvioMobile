package com.nuvio.tv.thor

import android.view.InputDevice
import android.view.KeyEvent

/**
 * The AYN Thor's buttons as the TV app understands them: the app is built for a remote, so the gamepad's buttons
 * are turned into the remote's keys before anything else sees them (MainActivity.dispatchKeyEvent calls [translate]).
 *
 * A: OK · B: Back · X: the menu (what a long press of OK opens) · Y: Search
 * L1 / R1: back / forward in the player · Start: play / pause · Select: the menu.
 * The sticks and the D-pad already arrive as the remote's arrows.
 */
object ThorKeys {
    private val map = mapOf(
        KeyEvent.KEYCODE_BUTTON_A to KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_BUTTON_B to KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_BUTTON_X to KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_BUTTON_Y to KeyEvent.KEYCODE_SEARCH,
        KeyEvent.KEYCODE_BUTTON_L1 to KeyEvent.KEYCODE_MEDIA_REWIND,
        KeyEvent.KEYCODE_BUTTON_R1 to KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_BUTTON_START to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_BUTTON_SELECT to KeyEvent.KEYCODE_MENU,
    )

    /** The remote's key for a gamepad button, or null to leave [event] as it is. */
    fun translate(event: KeyEvent): KeyEvent? {
        val code = map[event.keyCode] ?: return null
        return KeyEvent(
            event.downTime, event.eventTime, event.action, code, event.repeatCount,
            event.metaState, event.deviceId, event.scanCode, event.flags, InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD,
        )
    }
}
