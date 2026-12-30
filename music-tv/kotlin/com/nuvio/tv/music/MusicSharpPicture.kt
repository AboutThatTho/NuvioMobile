package com.nuvio.tv.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.music.bitchord.data.model.artworkAt
import com.nuvio.tv.core.image.pictureIsMissing
import com.nuvio.tv.ui.screens.settings.MemoryBudget
import java.util.concurrent.ConcurrentHashMap

/**
 * The addresses to try for a picture drawn across the screen, sharpest first, [url] itself last. A YouTube video's card
 * comes with a small still (480 or 400 px wide): YouTube also keeps 1280 px ones, but not for every video. A cover's
 * address says its size, so there the larger one is just asked for.
 */
internal fun sharpestPictures(url: String, coverPx: Int): List<String> {
    val video = VIDEO_STILL.find(url)?.groupValues?.get(1) ?: return listOfNotNull(url.artworkAt(coverPx))
    return VIDEO_SIZES.map { "https://i.ytimg.com/vi/$video/$it.jpg" } + url
}

/** A video's still by its usual names. A live stream's (hqdefault_live) changes as it goes on, so it is left as it is. */
private val VIDEO_STILL = Regex("""^https?://(?:i\d*\.ytimg\.com|img\.youtube\.com)/vi(?:_webp)?/([\w-]{6,})/[a-z0-9]+\.(?:jpg|webp)""")
private val VIDEO_SIZES = listOf("maxresdefault", "hq720", "sddefault")

/** Stills YouTube said it doesn't have, so going back to a pick doesn't ask again. */
private val missing: MutableSet<String> = ConcurrentHashMap.newKeySet()

/** The sharpest picture there is of [url] ([model]); tell [failed] when it doesn't load, and the next one is tried. */
internal class SharpPicture(url: String?) {
    private val all = url?.let { sharpestPictures(it, if (MemoryBudget.isLowRamTier) 1080 else 1440) }.orEmpty()
    private var at by mutableIntStateOf(next(0))
    val model: String? get() = all.getOrNull(at)

    /** True when there was no other to try. */
    fun failed(why: Throwable): Boolean {
        if (at >= all.lastIndex) return true
        if (pictureIsMissing(why)) missing += all[at]
        at = next(at + 1)
        return false
    }

    private fun next(from: Int): Int = (from until all.size).firstOrNull { it == all.lastIndex || all[it] !in missing } ?: from
}

@Composable
internal fun rememberSharpPicture(url: String?): SharpPicture = remember(url) { SharpPicture(url) }
