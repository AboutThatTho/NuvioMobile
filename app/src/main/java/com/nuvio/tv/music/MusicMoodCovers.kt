package com.nuvio.tv.music

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.artworkAt
import com.nuvio.tv.ui.screens.settings.MemoryBudget
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Mood/genre tile covers. A cover is the first playlist cover on the mood's own page, so each one costs a request;
 * they are fetched ahead in the background ([prefetch], started when Music opens), a few at a time, first tile
 * first, and remembered across restarts. Tiles only read [covers], so none waits on the network when it appears.
 * A cover older than a week is still shown until its replacement arrives.
 */
internal object MusicMoodCovers {
    private const val PREFS_NAME = "nuvio_music_mood_covers"
    private const val TTL_MS = 7L * 24L * 60L * 60L * 1000L
    /** Tiles draw their cover this big ([MusicMoodTile]); the prefetch warms the image cache at the same size. */
    const val COVER_PX = 160

    private val _covers = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Cover URL by [key], as far as known. */
    val covers: StateFlow<Map<String, String>> = _covers

    private var loaded = false

    fun key(mood: MoodGenre): String = "${mood.browseId}|${mood.params.orEmpty()}"

    /** Reads what is saved into [covers] (once), so the first frame already has the covers. */
    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = HashMap<String, String>()
        runCatching {
            prefs(context).all.forEach { (key, raw) ->
                val separator = (raw as? String)?.indexOf('|') ?: -1
                if (separator > 0) saved[key] = raw.substring(separator + 1)
            }
        }
        if (saved.isNotEmpty()) _covers.update { saved + it }
    }

    /** Fetches the covers that are missing or older than a week: 3 at a time (2 on a low-memory TV), in list order. */
    suspend fun prefetch(context: Context, moods: List<MoodGenre>) {
        load(context)
        val store = prefs(context)
        val now = System.currentTimeMillis()
        val todo = moods.filter { mood ->
            mood.thumbnailUrl == null &&
                (store.getString(key(mood), null)?.substringBefore('|')?.toLongOrNull()
                    ?.let { now - it > TTL_MS } ?: true)
        }
        if (todo.isEmpty()) return
        val gate = Semaphore(if (MemoryBudget.isLowRamTier) 2 else 3)
        val loader = SingletonImageLoader.get(context)
        coroutineScope {
            todo.forEach { mood ->
                launch {
                    gate.withPermit {
                        val url = runCatching {
                            YtMusicRepository.moodGenreArtwork(mood.browseId, mood.params).getOrNull()
                        }.getOrNull()
                        if (!url.isNullOrBlank()) {
                            store.edit().putString(key(mood), "${System.currentTimeMillis()}|$url").apply()
                            _covers.update { it + (key(mood) to url) }
                            // Into the disk cache now (not memory: 70 tiles would sit in it), so showing the tile
                            // later decodes a local file instead of downloading.
                            loader.enqueue(
                                ImageRequest.Builder(context)
                                    .data(url.artworkAt(COVER_PX))
                                    .memoryCachePolicy(CachePolicy.DISABLED)
                                    .build()
                            )
                        }
                    }
                }
            }
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
