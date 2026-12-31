package com.nuvio.tv.thor.ds

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/*
 * The Nuvio Thor v2 design's sizes and colours. Sizes are the design's pixels on the bottom screen (1080 wide) at the
 * default size, Large (2.7 px a dp); at Normal everything is a little smaller, at Extra large bigger, and rows of
 * equal parts share the width instead of keeping their pixel widths.
 */
internal object V2 {
    val INK = Color(0xFF050607)
    val SURFACE = Color(0xFF15181B)
    val RAISED = Color(0xFF22272C)
    val GOLD = Color(0xFFFFC94A)
    val PAPER = Color(0xFFF6F8FB)
    val MUTED = Color(0xFFA9B2BD)
}

/** [px] of the design, in dp. */
internal fun px(px: Float): Dp = (px / 2.7f).dp

/** [px] of the design as a text size. */
@Composable
internal fun pxSp(px: Float): TextUnit = with(LocalDensity.current) { px(px).toSp() }

/** The design's warm glow in the top left corner and the dark red under it. */
internal fun Modifier.v2Glow(): Modifier = drawBehind {
    val s = size.width / 1080f
    drawRect(Brush.radialGradient(listOf(Color(0xFF7A4A1E).copy(alpha = 0.5f), Color.Transparent), Offset(175f * s, 0f), 560f * s))
    drawRect(Brush.radialGradient(listOf(Color(0xFF5A1622).copy(alpha = 0.45f), Color.Transparent), Offset(400f * s, 120f * s), 520f * s))
}

/** A big button of the design: 132 high, 42 round, gold when it's the thing to do. */
@Composable
internal fun V2Button(
    label: String, modifier: Modifier = Modifier, filled: Boolean = false, focused: Boolean = false, height: Float = 132f,
    radius: Float = 42f, color: Color? = null, onClick: () -> Unit,
) {
    Box(
        modifier.height(px(height)).clip(RoundedCornerShape(px(radius))).background(color ?: if (filled) V2.GOLD else V2.SURFACE)
            .border(if (focused) px(5f) else 0.dp, if (focused) V2.GOLD else Color.Transparent, RoundedCornerShape(px(radius)))
            .clickable(onClick = onClick).padding(horizontal = px(24f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (filled) V2.INK else V2.PAPER, fontSize = pxSp(35f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
