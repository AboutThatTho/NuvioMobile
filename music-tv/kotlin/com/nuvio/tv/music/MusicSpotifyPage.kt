package com.nuvio.tv.music

import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.spotifyweb.SpotifyTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A Spotify playlist's page: this and the playlist's id. */
internal const val SPOTIFY_PAGE_PREFIX = "spotify:playlist:"

private const val PENDING = "sp:"

/** The video id of the Spotify track [id] until its YouTube Music song is found. */
internal fun pendingId(id: String) = PENDING + id

/** The Spotify id of a song that has no YouTube Music one yet. */
internal val Song.pendingSpotifyId: String? get() = videoId.takeIf { it.startsWith(PENDING) }?.removePrefix(PENDING)

/** A Spotify song without its YouTube Music one: queue it, like it and save it as any other, but call [MusicSpotifyStore.matched] before asking YouTube about it. */
internal val Song.isUnmatchedSpotify: Boolean get() = videoId.startsWith(PENDING)

internal fun SpotifyTrack.toPendingSong() = Song(
    videoId = pendingId(id),
    title = title,
    artist = artist,
    thumbnailUrl = imageUrl,
    durationText = durationMs.takeIf { it > 0 }?.let { "%d:%02d".format(java.util.Locale.ROOT, it / 60_000, it / 1000 % 60) },
    albumName = album
)

internal data class MusicSpotifyPageState(val songs: List<Song> = emptyList(), val loading: Boolean = true, val error: Throwable? = null)

/**
 * One open Spotify playlist, or Liked Songs. Its rows are what Spotify lists, and play as they are: the player finds each
 * one's YouTube Music song when its turn comes. Runs on the main thread, as the player does.
 */
internal class MusicSpotifyPage(
    private val scope: CoroutineScope,
    /** The YouTube Music songs found so far, by Spotify id. */
    private val found: StateFlow<Map<String, Song>>,
    private val queue: Queue,
    /** Reads every track, passing on those so far. */
    private val read: suspend (suspend (List<SpotifyTrack>) -> Unit) -> List<SpotifyTrack>
) {
    /** Music's player, as far as a page needs it. */
    interface Queue {
        val songs: List<Song>
        fun play(songs: List<Song>, index: Int)
        fun add(songs: List<Song>)
    }

    private val _state = MutableStateFlow(MusicSpotifyPageState())
    val state: StateFlow<MusicSpotifyPageState> = _state.asStateFlow()

    /** The last songs given to the queue: while they are in it, it is still this page's. */
    private var queued: List<String>? = null
    private var reading: Job? = null
    private var following: Job? = null

    fun load() {
        following = scope.launch {
            found.collect { known -> _state.update { page -> page.copy(songs = page.songs.map { known[it.pendingSpotifyId] ?: it }) } }
        }
        reading = scope.launch {
            try {
                read(::show)
                _state.update { it.copy(loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // With songs on the page already, those stay; the rest is missing.
                _state.update { it.copy(loading = false, error = e.takeIf { _ -> it.songs.isEmpty() }) }
            }
        }
    }

    /** The page is left: stop reading unless its queue is playing. */
    fun close() {
        following?.cancel()
        if (!feeds()) reading?.cancel()
    }

    private fun show(soFar: List<SpotifyTrack>) {
        val new = soFar.drop(state.value.songs.size).map { found.value[it.id] ?: it.toPendingSong() }
        val feeds = feeds()
        _state.update { it.copy(songs = it.songs + new, loading = soFar.isEmpty()) }
        if (feeds && new.isNotEmpty()) {
            queue.add(new)
            mark(new)
        }
    }

    /** Whether the queue is still the one started from this page. */
    private fun feeds(): Boolean = queued?.let { last -> queue.songs.let { songs -> last.all { id -> songs.any { it.videoId == id } } } } == true

    private fun mark(songs: List<Song>) { queued = songs.takeLast(QUEUE_MARKS).map { it.videoId } }

    /** Starts at [row]. False when there is nothing to play. */
    fun play(row: Int): Boolean = start(state.value.songs, row)

    /** Plays from the top once the songs are listed. */
    suspend fun playAll(): Boolean {
        state.first { it.songs.isNotEmpty() || !it.loading }
        return play(0)
    }

    fun shuffle(): Boolean = start(state.value.songs.shuffled(), 0)

    private fun start(songs: List<Song>, index: Int): Boolean {
        if (index !in songs.indices) return false
        queue.play(songs, index)
        mark(songs)
        return true
    }

    private companion object {
        const val QUEUE_MARKS = 3
    }
}
