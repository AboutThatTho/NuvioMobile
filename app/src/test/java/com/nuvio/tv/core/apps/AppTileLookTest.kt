package com.nuvio.tv.core.apps

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppTileLookTest {
    // A red logo of 20 by 20 in the middle of a dark red tile.
    private fun picture(tile: String = "#300302"): LayerDrawable {
        val logo = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        for (x in 40 until 60) for (y in 40 until 60) logo.setPixel(x, y, Color.RED)
        val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        return LayerDrawable(arrayOf(ColorDrawable(Color.parseColor(tile)), BitmapDrawable(resources, logo)))
    }

    @Test
    fun `Classic keeps the pack's own tile`() = assertNull(AppTileLook.DARK.draw(picture(), 100, 100))

    @Test
    fun `a picture without a tile stays as it is`() =
        AppTileLook.entries.forEach { assertNull(it.draw(ColorDrawable(Color.RED), 100, 100)) }

    @Test
    fun `glass is see-through and dark, with the logo at full strength`() {
        val art = AppTileLook.GLASS.draw(picture(), 100, 100)!!
        assertTrue(Color.alpha(art.getPixel(5, 95)) in 150..200)
        assertTrue(Color.red(art.getPixel(5, 95)) < 40)
        assertEquals(Color.RED, art.getPixel(50, 50))
        // It fills the shape already: not fitted on another backdrop.
        assertTrue(Color.alpha(AppTileArt.prepare(art, round = true, look = AppTileLook.GLASS).getPixel(10, 180)) in 150..200)
    }

    @Test
    fun `a pastel tile has the app's own hue, and grey stays grey`() {
        val red = AppTileLook.PASTEL.draw(picture(), 100, 100)!!
        assertEquals(255, Color.alpha(red.getPixel(5, 5)))
        assertTrue(Color.red(red.getPixel(5, 5)) > Color.blue(red.getPixel(5, 5)) + 30)
        assertEquals(Color.RED, red.getPixel(50, 50))
        val grey = AppTileLook.PASTEL.draw(picture("#1a1a1a"), 100, 100)!!.getPixel(5, 5)
        assertTrue(kotlin.math.abs(Color.red(grey) - Color.blue(grey)) < 6)
    }
}
