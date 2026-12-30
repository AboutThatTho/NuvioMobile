package com.nuvio.tv.ui.components

import android.graphics.Bitmap
import android.util.LruCache
import coil3.BitmapImage
import coil3.Image

/**
 * Title logos that are nearly black (or navy). They can't be read on the app's dark pictures and pages, so the title is
 * written out instead, as for one that failed to load.
 */
internal object DarkLogos {
    private val seen = LruCache<String, Boolean>(256)
    private const val SIDE = 64

    /** [url] was found too dark before, so the words are there from the first frame. */
    fun known(url: String?): Boolean = url != null && seen.get(url) == true

    /** Looks at [image], just loaded from [url]: true when it is too dark. */
    fun check(url: String?, image: Image): Boolean {
        if (url == null) return false
        seen.get(url)?.let { return it }
        val bitmap = (image as? BitmapImage)?.bitmap?.takeUnless { it.isRecycled } ?: return false
        return runCatching {
            // Hardware bitmaps can't be read. Every so many pixels as they are: scaled down, thin letters would turn see-through.
            val read = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
            val pixels = IntArray(SIDE * SIDE) { read.getPixel(it % SIDE * read.width / SIDE, it / SIDE * read.height / SIDE) }
            tooDark(pixels)
        }.getOrDefault(false).also { seen.put(url, it) }
    }

    /** Hardly any of the logo's own [pixels] are light enough to be made out on a dark page. */
    fun tooDark(pixels: IntArray): Boolean {
        var drawn = 0
        var light = 0
        for (c in pixels) {
            if (c ushr 24 < 128) continue
            drawn++
            if (0.2126f * linear(c shr 16) + 0.7152f * linear(c shr 8) + 0.0722f * linear(c) > LIGHT) light++
        }
        return drawn > 0 && light < drawn * FEW
    }

    private fun linear(c: Int): Float = ((c and 0xFF) / 255f).let { it * it }

    /** Below this a colour is nearly black or navy, under 2:1 on the page. A strong red or blue is above it. */
    private const val LIGHT = 0.05f
    private const val FEW = 0.08f
}
