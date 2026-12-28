package com.nuvio.tv.ui.screens.home

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** How dark the corner is behind the clock and weather: white words read on a white picture (4.5:1). */
internal const val TOP_BAR_SHADE = 0.58f

private val Shade = Color.Black // theme-check: ok: a shadow over any picture, as the bar's text has
private val SHADE_WIDTH = 400.dp
private val SHADE_HEIGHT = 160.dp
/** From the bar's end and top to the corner of the page, about. */
private val TO_CORNER = 28.dp

/**
 * A soft dark corner behind Home's top bar, which is drawn over any picture: the clock and weather, which have no button
 * around them, were lost on a white one. It can't be seen on a dark picture. [ink]: the bar's text colour, as a theme with
 * dark words needs none; [shown]: 0 to 1, as the bar itself fades.
 */
internal fun Modifier.topBarShade(ink: Color, shown: () -> Float): Modifier = if (ink.luminance() < 0.5f) this else drawBehind {
    val dark = TOP_BAR_SHADE * shown()
    if (dark <= 0f) return@drawBehind
    val radius = SHADE_WIDTH.toPx()
    val ltr = layoutDirection == LayoutDirection.Ltr
    val corner = Offset(if (ltr) size.width + TO_CORNER.toPx() else -TO_CORNER.toPx(), -TO_CORNER.toPx())
    val brush = Brush.radialGradient(
        0f to Shade.copy(alpha = dark),
        0.62f to Shade.copy(alpha = dark),
        0.82f to Shade.copy(alpha = dark * 0.4f),
        1f to Color.Transparent,
        center = corner, radius = radius,
    )
    scale(1f, SHADE_HEIGHT / SHADE_WIDTH, pivot = corner) { drawCircle(brush, radius, corner) }
}
