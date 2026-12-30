package com.nuvio.tv.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.LayoutDirection

/**
 * Shades a picture sideways for the words on it: 0 is the page's start, 1 its end. A plain horizontalGradient is not
 * mirrored in Arabic and Hebrew, so it would darken the side without the words.
 */
fun Modifier.startScrim(vararg stops: Pair<Float, Color>): Modifier = drawWithCache {
    val rtl = layoutDirection == LayoutDirection.Rtl
    val brush = Brush.horizontalGradient(*stops, startX = if (rtl) size.width else 0f, endX = if (rtl) 0f else size.width)
    onDrawBehind { drawRect(brush) }
}

/** Fades what is drawn away over [length] pixels at the page's start or [end]; the caller draws on its own layer. */
internal fun DrawScope.fadeSide(length: Float, end: Boolean, 
    inner: Color = Color.Black, // theme-check: ok: a mask, not a colour that is seen
    outer: Color = Color.Transparent, blend: BlendMode = BlendMode.DstIn) {
    if (length <= 0f) return
    val right = end == (layoutDirection == LayoutDirection.Ltr)
    val left = if (right) size.width - length else 0f
    drawRect(
        Brush.horizontalGradient(if (right) listOf(inner, outer) else listOf(outer, inner), startX = left, endX = left + length),
        topLeft = Offset(left, 0f), size = Size(length, size.height), blendMode = blend,
    )
}
