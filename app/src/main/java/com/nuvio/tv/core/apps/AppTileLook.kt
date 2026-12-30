package com.nuvio.tv.core.apps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.nuvio.tv.ui.theme.pastelOf

/**
 * What a theme puts behind the logos of Nuvio Launcher Icons. Every picture of that pack is a logo on a tile of one
 * colour, as two layers, so the tile can be drawn another way. Pictures from elsewhere stay as they are.
 */
enum class AppTileLook {
    /** The pack's own tile: a very dark version of the app's colour. */
    DARK,
    /** Dark see-through glass, lit from the top left. */
    GLASS,
    /** A soft pastel of the app's colour. */
    PASTEL;

    /** [picture] of [w] by [h] with this tile behind its logo; null when it isn't a logo on a tile, or keeps its own. */
    fun draw(picture: Drawable, w: Int, h: Int): Bitmap? {
        if (this == DARK || picture !is LayerDrawable || picture.numberOfLayers != 2) return null
        val tile = (picture.getDrawable(0) as? ColorDrawable)?.color ?: return null
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (this == PASTEL) {
            canvas.drawColor(Color(tile).pastelOf(chroma = 35f, tone = 28f).toArgb())
        } else {
            val glass = LinearGradient(0f, 0f, 0f, h.toFloat(), 0x9917181B.toInt(), 0xB30C0D0F.toInt(), Shader.TileMode.CLAMP)
            val light = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), intArrayOf(0x29FFFFFF, 0x0AFFFFFF, 0x00FFFFFF, 0x0DFFFFFF), floatArrayOf(0f, 0.3f, 0.45f, 1f), Shader.TileMode.CLAMP)
            listOf(glass, light).forEach { canvas.drawPaint(Paint().apply { shader = it }) }
        }
        picture.getDrawable(1).apply { setBounds(0, 0, w, h) }.draw(canvas)
        return out
    }

    /** How solid the corners of a tile that already fills its shape are, at least (0 to 255). */
    val cornerAlpha: Int get() = if (this == GLASS) 140 else 230
}
