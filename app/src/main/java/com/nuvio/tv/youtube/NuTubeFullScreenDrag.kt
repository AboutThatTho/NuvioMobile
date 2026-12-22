package com.nuvio.tv.youtube

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Phone, as in the YouTube app: drag up on an upright nuTube video for full screen, and down on a full-screen one to
 * leave it. The video follows the finger a little, and springs back if it's let go too soon. Works with the finger
 * resting on the video first. Goes after the player's tap handling, so a drag is seen before a press and hold.
 */
@Composable
fun Modifier.nuTubeFullScreenDrag(enabled: Boolean, upright: Boolean): Modifier {
    if (!enabled) return this
    val uprightNow = rememberUpdatedState(upright)
    val scope = rememberCoroutineScope()
    val shift = remember { Animatable(0f) } // 0 at rest, 1 when letting go switches
    return this
        .graphicsLayer {
            val grow = if (uprightNow.value) SCALE_BY else -SCALE_BY
            scaleX = 1f + grow * shift.value
            scaleY = 1f + grow * shift.value
        }
        .pointerInput(Unit) {
            val needed = NEEDED.toPx()
            val edge = SCREEN_EDGE.toPx()
            var total = 0f
            var fromEdge = false
            fun progress() = ((if (uprightNow.value) -total else total) / needed).coerceIn(0f, 1f)
            fun rest() { total = 0f; scope.launch { shift.animateTo(0f) } }
            detectVerticalDragGestures(
                // Sideways, a drag from the top or bottom edge is Android's own (it brings back the status bar).
                onDragStart = { at -> total = 0f; fromEdge = !uprightNow.value && (at.y < edge || at.y > size.height - edge) },
                onDragEnd = {
                    if (!fromEdge && progress() >= 1f) NuTubeUpright.toggleFullScreen(uprightNow.value)
                    rest()
                },
                onDragCancel = { rest() },
                onVerticalDrag = { change, delta ->
                    if (!fromEdge) {
                        change.consume()
                        total += delta
                        scope.launch { shift.snapTo(progress()) }
                    }
                }
            )
        }
}

private const val SCALE_BY = 0.08f
private val NEEDED = 72.dp
private val SCREEN_EDGE = 32.dp
