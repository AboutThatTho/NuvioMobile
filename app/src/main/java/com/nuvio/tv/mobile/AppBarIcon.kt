package com.nuvio.tv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import com.nuvio.tv.ui.theme.NuvioPrimitives

/** What sets nuTube's or Music's bar apart from Nuvio's: its [mark] on Home and Search, and a little of its [color] in the bar itself. */
internal data class AppBarLook(val mark: ImageVector, val color: Color)

/** Where an icon carries its app's mark: in a circle at the house's lower right, or in the magnifying glass. */
internal enum class AppMark { CORNER, LENS }

/** [page]'s icon with the app's mark on it. Drawn in one colour: the button tints it. */
@Composable
internal fun rememberAppBarIcon(page: AppPage, look: AppBarLook): Painter {
    val icon = rememberVectorPainter(page.icon)
    val mark = rememberVectorPainter(look.mark)
    return if (page.mark == null) icon else remember(icon, mark, page.mark) { MarkedIcon(icon, mark, page.mark) }
}

private class MarkedIcon(private val icon: Painter, private val mark: Painter, private val place: AppMark) : Painter() {
    override val intrinsicSize: Size get() = icon.intrinsicSize

    override fun DrawScope.onDraw() {
        with(icon) { draw(size) }
        val side = size.minDimension
        when (place) {
            AppMark.LENS -> drawMark(Offset(side * LENS, side * LENS), side * LENS_MARK)
            AppMark.CORNER -> {
                val at = Offset(side * CORNER_X, side * CORNER_Y)
                // A gap round the circle and the mark in it are cut out, so the bar shows through on every theme.
                drawCircle(NuvioPrimitives.black, side * (CIRCLE + CIRCLE_GAP), at, blendMode = BlendMode.DstOut)
                drawCircle(NuvioPrimitives.black, side * CIRCLE, at)
                drawIntoCanvas { canvas ->
                    canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { blendMode = BlendMode.DstOut })
                    drawMark(at, side * CORNER_MARK)
                    canvas.restore()
                }
            }
        }
    }

    private fun DrawScope.drawMark(at: Offset, side: Float) = translate(at.x - side / 2, at.y - side / 2) { with(mark) { draw(Size(side, side)) } }
}

// Parts of the icon's side.
private const val LENS = 9.5f / 24
private const val LENS_MARK = 0.42f
// Far enough out that the roof, the left wall and the door still make a house.
private const val CORNER_X = 18.7f / 24
private const val CORNER_Y = 17.7f / 24
private const val CIRCLE = 5f / 24
private const val CIRCLE_GAP = 1f / 24
private const val CORNER_MARK = 8.5f / 24
