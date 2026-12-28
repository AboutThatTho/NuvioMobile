package com.nuvio.tv.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush

/**
 * A picture runs out into whatever is behind it where [away] is opaque; its colour doesn't matter. Painting the page's colour
 * over the picture instead leaves an edge on a page with a gradient. On a layer of its own only (`CompositingStrategy.Offscreen`).
 */
internal fun Modifier.fadeIntoPage(away: Brush): Modifier = drawWithContent {
    drawContent()
    drawRect(away, blendMode = BlendMode.DstOut)
}
