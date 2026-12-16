package com.nuvio.tv.music

import android.util.LruCache
import androidx.compose.ui.graphics.Color
import coil3.Image
import com.nuvio.tv.ui.components.artworkColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Album-art colours by image URL (docs/MUSIC_REDESIGN.md, "Look"): sampled once from the cover already on screen,
 * off the main thread, then reused for tints, glows and the Now Playing background.
 */
internal object MusicArtColors {
    private val cache = LruCache<String, Color>(256)

    fun cached(url: String?): Color? = url?.let { cache.get(it) }

    suspend fun sample(url: String, image: Image): Color? =
        cache.get(url) ?: withContext(Dispatchers.Default) { artworkColor(image) }?.also { cache.put(url, it) }
}
