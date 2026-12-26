@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)

package com.nuvio.tv.mobile

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

/**
 * On a Quest, a ring around the button the controller points at. It only shows where a trigger pull would land: nothing
 * takes the focus, because on a TV page that slides the row along, and what is pointed at would run away from the
 * pointer. The taps are [mobileSemanticTap]'s, of which this is part. Nothing on any other device.
 */
@Composable
internal fun Modifier.questPointer(view: View): Modifier {
    if (!QuestDevice.isQuest) return this
    val color = NuvioTheme.extendedColors.focusRing
    val origin = remember { arrayOf(Offset.Zero) }
    val at = remember { arrayOf(Offset.Zero) }
    var target by remember { mutableStateOf<Rect?>(null) }
    // The page can change under a pointer that keeps still, or has moved on to a tablet: the ring goes with its button.
    LaunchedEffect(target != null) {
        while (target != null) {
            delay(LOOK_AGAIN_MS)
            if (target != null) target = tapTargetAt(view, at[0])
        }
    }
    return onGloballyPositioned { origin[0] = it.positionInRoot() }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                var lastLook = 0L
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull() ?: continue
                    when (event.type) {
                        PointerEventType.Exit -> target = null
                        // The page moves under a still pointer: look again on its next move.
                        PointerEventType.Scroll -> target = null
                        PointerEventType.Enter, PointerEventType.Move -> {
                            // The whole page is searched, so not on every one of the headset's 72 moves a second.
                            if (event.type == PointerEventType.Move && change.uptimeMillis - lastLook < LOOK_EVERY_MS) continue
                            lastLook = change.uptimeMillis
                            at[0] = change.position + origin[0]
                            target = if (change.pressed) null else tapTargetAt(view, at[0])
                        }
                    }
                }
            }
        }
        .drawWithContent {
            drawContent()
            val on = target?.translate(-origin[0]) ?: return@drawWithContent
            // A whole page that takes a tap (the player's picture) needs no ring.
            if (on.width > size.width * 0.9f && on.height > size.height * 0.9f) return@drawWithContent
            val line = 3.dp.toPx()
            val ring = on.inflate(line)
            val corner = CornerRadius(minOf(14.dp.toPx(), ring.height / 2))
            drawRoundRect(color.copy(alpha = 0.14f), ring.topLeft, ring.size, corner)
            drawRoundRect(color, ring.topLeft, ring.size, corner, style = Stroke(line))
        }
}

private const val LOOK_EVERY_MS = 40L
private const val LOOK_AGAIN_MS = 300L
