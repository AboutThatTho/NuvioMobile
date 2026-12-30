package com.nuvio.tv.livetv.mui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.nuvio.tv.ui.components.LocalPageUnderMenu
import com.nuvio.tv.mobile.pageBackground
import com.nuvio.tv.ui.components.pageBackground
import kotlin.math.roundToInt

/**
 * A Modern screen's background. With a background colour picked (Live TV display › Background): near-black with a soft
 * glow of that colour in the top-left and bottom-right corners; Onyx is plain black. Otherwise the flat Modern grey.
 */
@Composable
internal fun Modifier.muiScreenBackground(): Modifier {
    if (!Mui.backdropOn) return pageBackground(Mui.page ?: SolidColor(Mui.Bg))
    val t = Mui.tint ?: return pageBackground(SolidColor(Color.Black)) // theme-check: ok: Onyx is plain black
    // One modifier per colour, kept across redraws (the picture is painted once per size, not on every frame).
    val under = LocalPageUnderMenu.current // Glass, Material: it runs on under the side menu
    val painter = remember(t, under) {
        Modifier.drawWithCache {
            val area = Size(size.width + under.toPx(), size.height)
            val left = if (layoutDirection == LayoutDirection.Ltr) -under.toPx() else 0f
            val big = maxOf(area.width, area.height)
            val base = lerp(t, Color.Black, 0.95f) // theme-check: ok: near-black under the glow
            val topLeft = Brush.radialGradient(
                listOf(t.copy(alpha = 0.30f), t.copy(alpha = 0.12f), Color.Transparent),
                center = Offset.Zero, radius = (big * 0.62f).coerceAtLeast(1f),
            )
            val bottomRight = Brush.radialGradient(
                listOf(t.copy(alpha = 0.24f), t.copy(alpha = 0.09f), Color.Transparent),
                center = Offset(area.width, area.height), radius = (big * 0.56f).coerceAtLeast(1f),
            )
            // Kept as a finished picture: a resting graphics chip feels every extra coat over the whole screen.
            val picture = obtainGraphicsLayer().apply {
                record(Density(density, fontScale), LayoutDirection.Ltr, IntSize(area.width.roundToInt(), area.height.roundToInt())) {
                    drawRect(base)
                    drawRect(topLeft)
                    drawRect(bottomRight)
                }
                compositingStrategy = CompositingStrategy.Offscreen
            }
            onDrawBehind { translate(left = left) { drawLayer(picture) } }
        }
    }
    return pageBackground(painter)
}
