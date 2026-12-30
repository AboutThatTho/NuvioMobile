package com.nuvio.tv.mobile

import android.view.KeyEvent
import androidx.activity.ComponentActivity

/**
 * Esc on a phone's or tablet's keyboard is Back wherever the page itself has no use for the key ([handled]). Only
 * some Android versions do this by themselves. True when the key is used up, so Android does not go back once more.
 */
internal fun ComponentActivity.escapeIsBack(event: KeyEvent, handled: Boolean): Boolean {
    if (handled || event.keyCode != KeyEvent.KEYCODE_ESCAPE || !MobileMode.phoneDevice || !event.hasNoModifiers()) return handled
    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBackPressedDispatcher.onBackPressed()
    return true
}
