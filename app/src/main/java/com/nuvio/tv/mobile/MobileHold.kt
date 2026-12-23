package com.nuvio.tv.mobile

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import com.nuvio.tv.ui.util.spokenMore

/**
 * A finger pressed and held on a card whose menu only answered the remote's OK key: the same menu, with the phone's
 * short buzz. It looks at the touch before the card does, so letting go afterwards doesn't also open the card; a
 * swipe or a quick tap goes on to the card as before. Both ways up; nothing without an [action]. TalkBack gets the
 * menu as a named action, on a TV too.
 */
@Composable
fun Modifier.mobileHold(action: (() -> Unit)?): Modifier {
    if (action == null) return this
    if (!rememberIsPhoneDevice()) return spokenMore(action)
    val latest by rememberUpdatedState(action)
    val haptics = LocalHapticFeedback.current
    return spokenMore(action).pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val let = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                }
            }
            if (let != null) return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            latest()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}
