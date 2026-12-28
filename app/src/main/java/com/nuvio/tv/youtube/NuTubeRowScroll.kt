package com.nuvio.tv.youtube

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.nuvio.tv.ui.components.distanceToEnd
import com.nuvio.tv.ui.screens.home.rememberRowEndEase
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlin.math.abs

/**
 * Home's sideways scrolling for nuTube's rows (ModernHomeRows.kt): the highlighted card stays at the row's
 * start and the row slides under it, easing into the row's end, instead of the highlight walking across the
 * screen and the row only moving at the edge. [default] is the app's own spec (the page's vertical one is in scope here).
 */
@Composable
internal fun rememberNuTubeRowScroll(default: BringIntoViewSpec, state: LazyListState, start: Dp): BringIntoViewSpec {
    val startPx = with(LocalDensity.current) { start.roundToPx() }.toFloat()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pinned = remember(default, startPx, rtl) {
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        object : BringIntoViewSpec {
            override val scrollAnimationSpec: AnimationSpec<Float> = default.scrollAnimationSpec

            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val child = abs(size)
                val distance = if (rtl) {
                    val target = (containerSize - startPx).let { if (child <= containerSize && it < child) child else it }
                    (offset + size) - target
                } else {
                    val target = if (child <= containerSize && containerSize - startPx < child) containerSize - child else startPx
                    offset - target
                }
                return if (abs(distance) < 1f) 0f else distance
            }
        }
    }
    return rememberRowEndEase(pinned, state)
}
