package com.nuvio.tv.mobile

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.sign

/** The picture-in-picture window's width on a phone: a TV's share of an upright phone left no room for its buttons. */
@Composable
internal fun mobilePipFraction(tv: Float): Float = when {
    rememberIsMobileView() -> (tv + 0.2f).coerceAtMost(0.7f)
    rememberIsPhoneDevice() -> tv.coerceAtLeast(0.34f)
    else -> tv
}

/** A finger drags the window to another of its places: a short way moves it one over, further moves it right across. */
@Composable
internal fun Modifier.mobilePipDrag(move: (dx: Int, dy: Int) -> Unit): Modifier {
    if (!rememberIsPhoneDevice()) return this
    val latest = rememberUpdatedState(move)
    return pointerInput(Unit) {
        var total = Offset.Zero
        fun steps(far: Float, window: Int): Int = if (abs(far) < window * 0.2f) 0 else sign(far).toInt() * if (abs(far) > window * 0.8f) 2 else 1
        detectDragGestures(
            onDragStart = { total = Offset.Zero },
            onDragEnd = {
                val dx = steps(total.x, size.width)
                val dy = steps(total.y, size.height)
                repeat(maxOf(abs(dx), abs(dy))) { latest.value(if (it < abs(dx)) dx.sign else 0, if (it < abs(dy)) dy.sign else 0) }
            },
        ) { change, amount ->
            change.consume()
            total += amount
        }
    }
}
