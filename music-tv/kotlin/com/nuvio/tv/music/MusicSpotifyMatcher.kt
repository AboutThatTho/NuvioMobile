package com.nuvio.tv.music

import android.content.Context
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.TrackMatcher
import com.nuvio.tv.music.spotifyweb.SpotifyTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** YouTube Music couldn't be asked, which is not the same as having no such song. [tooMuch]: it refuses, being asked too much. */
internal class SearchFailed(val tooMuch: Boolean) : IllegalStateException()

/**
 * Finds the YouTube Music song for one Spotify track, and remembers it, so it is looked for only once. Never go through a
 * whole list with it: YouTube Music refuses that many searches.
 */
internal class MusicSpotifyMatcher(private val library: MusicRuntime, private val context: Context) : MusicSpotifyLikes.Finder {
    private val json = Json { ignoreUnknownKeys = true }
    private val fileLock = Mutex()
    private var known: MutableMap<String, StoredSong>? = null

    override suspend fun remembered(tracks: List<SpotifyTrack>): Map<String, Song> = withContext(Dispatchers.IO) {
        fileLock.withLock { load().let { known -> tracks.mapNotNull { t -> known[t.id]?.let { t.id to it.toSong() } }.toMap() } }
    }

    /** The Spotify track [videoId] was found for, if any. */
    suspend fun trackOf(videoId: String): String? = withContext(Dispatchers.IO) {
        fileLock.withLock { load().entries.firstOrNull { it.value.videoId == videoId }?.key }
    }

    /** Every song found so far, by Spotify id. */
    suspend fun all(): Map<String, Song> = withContext(Dispatchers.IO) { fileLock.withLock { load().mapValues { it.value.toSong() } } }

    /** The song for [track], or null when YouTube Music has none; fails with [SearchFailed] when it couldn't be asked. */
    suspend fun look(track: SpotifyTrack): Song? {
        val target = TrackMatcher.Target(track.title, track.artist, track.durationMs.takeIf { it > 0 }?.div(1000), track.album)
        val query = TrackMatcher.queries(target).firstOrNull()?.takeIf { it.isNotBlank() } ?: "${track.title} ${track.artist}".trim()
        val found = search(query)
        val match = TrackMatcher.best(found, target) ?: found.firstOrNull { !it.isVideo } ?: found.firstOrNull() ?: return null
        // Spotify's names and cover stay, so a row doesn't change under you when its song is found.
        val song = match.copy(
            title = track.title,
            artist = track.artist.ifBlank { match.artist },
            thumbnailUrl = track.imageUrl ?: match.thumbnailUrl,
            albumName = track.album ?: match.albumName
        )
        if (track.id.isNotBlank()) withContext(Dispatchers.IO) {
            fileLock.withLock {
                val songs = load()
                songs[track.id] = song.toStored()
                if (!library.removed) runCatching { file().writeText(json.encodeToString<Map<String, StoredSong>>(songs)) }
            }
        }
        return song
    }

    private suspend fun search(query: String): List<Song> {
        repeat(2) { attempt ->
            val answer = withTimeoutOrNull(SEARCH_TIMEOUT_MS) { YtMusicRepository.search(query, SearchFilter.SONGS) } ?: throw SearchFailed(false)
            answer.getOrNull()?.let { rows ->
                return rows.mapNotNull { (it as? SearchResult.TopTrack)?.song ?: (it as? SearchResult.Track)?.song }.filter { it.videoId.isNotBlank() }
            }
            val tooMuch = isTooMuch(answer.exceptionOrNull())
            if (attempt > 0 || !tooMuch) throw SearchFailed(tooMuch)
            delay(TOO_MUCH_WAIT_MS)
        }
        throw SearchFailed(true)
    }

    private fun isTooMuch(error: Throwable?): Boolean {
        val message = error?.message.orEmpty().lowercase()
        return listOf("403", "429", "automated queries", "unusual traffic", "too many requests", "rate limit", "<html").any { it in message }
    }

    private fun load(): MutableMap<String, StoredSong> = known ?: (
        runCatching { json.decodeFromString<Map<String, StoredSong>>(file().readText()) }.getOrDefault(emptyMap()).toMutableMap()
    ).also { known = it }

    private fun file() = File(context.filesDir, library.name("music_spotify_songs.json"))

    private companion object {
        const val SEARCH_TIMEOUT_MS = 8_000L
        const val TOO_MUCH_WAIT_MS = 4_000L
    }
}
