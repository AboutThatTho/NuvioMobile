package com.nuvio.tv.mobile

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** The picture-in-picture window's width on a phone: a TV's share of an upright phone left no room for its buttons. */
@Composable
internal fun mobilePipFraction(tv: Float): Float = when {
    rememberIsMobileView() -> (tv + 0.2f).coerceAtMost(0.7f)
    rememberIsCompact() -> tv.coerceAtLeast(0.34f)
    else -> tv
}

/**
 * A finger drags the window: it follows, and goes to the nearest of its places when let go. Thrown off the side or the
 * bottom it already sits at ([column] and [row] 0 to 2), it closes, as in the YouTube app.
 */
@Composable
internal fun Modifier.mobilePipDrag(column: Int, row: Int, close: () -> Unit, move: (dx: Int, dy: Int) -> Unit): Modifier {
    if (!rememberIsPhoneDevice()) return this
    val latest = rememberUpdatedState(move)
    val closing = rememberUpdatedState(close)
    val place = rememberUpdatedState(column to row)
    val scope = rememberCoroutineScope()
    val pulled = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    // How far off the screen it is being thrown, 0 to 1.
    fun off(at: Offset, size: IntSize): Float {
        if (size.width == 0) return 0f
        val (c, r) = place.value
        val side = if (c == 0) -at.x else if (c == 2) at.x else 0f
        return maxOf(side / size.width, if (r == 2) at.y / size.height else 0f).coerceIn(0f, 1f)
    }
    return pointerInput(Unit) {
        fun steps(far: Float, window: Int): Int = if (abs(far) < window * 0.2f) 0 else sign(far).toInt() * if (abs(far) > window * 0.8f) 2 else 1
        var total = Offset.Zero
        detectDragGestures(
            onDragStart = { total = Offset.Zero },
            onDragCancel = { scope.launch { pulled.animateTo(Offset.Zero) } },
            onDragEnd = {
                if (off(total, size) > 0.4f) closing.value() else {
                    val dx = steps(total.x, size.width)
                    val dy = steps(total.y, size.height)
                    repeat(maxOf(abs(dx), abs(dy))) { latest.value(if (it < abs(dx)) dx.sign else 0, if (it < abs(dy)) dy.sign else 0) }
                    scope.launch { pulled.animateTo(Offset.Zero) }
                }
            },
        ) { change, amount ->
            change.consume()
            total += amount
            scope.launch { pulled.snapTo(total) }
        }
    }.graphicsLayer {
        translationX = pulled.value.x
        translationY = pulled.value.y
        alpha = 1f - off(pulled.value, IntSize(size.width.toInt(), size.height.toInt())) * 0.8f
    }
}
