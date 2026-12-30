/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicLibrary.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** One track as it is kept in the local Music library. */
@Serializable
data class StoredSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String? = null,
    val durationText: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
    val albumName: String? = null,
    val isVideo: Boolean = false,
    val localUri: String? = null,
    val localPath: String? = null
) {
    fun toSong(): Song = Song(
        videoId = videoId,
        title = title,
        artist = artist,
        thumbnailUrl = thumbnailUrl,
        durationText = durationText,
        artistId = artistId,
        albumId = albumId,
        albumName = albumName,
        isVideo = isVideo,
        localUri = localUri,
        localPath = localPath
    )
}

@Serializable
data class StoredPlaylist(
    val id: String,
    val name: String,
    val songs: List<StoredSong> = emptyList(),
    val createdAt: Long = 0L
)

/**
 * The Music section's local library: liked songs, playlists and recently played.
 *
 * Kept on the device rather than on a YouTube Music account for this wave, so it works signed
 * out and does not touch the YouTube account. Account sync can be added over this later.
 */
class MusicLibraryStore internal constructor(private val library: MusicRuntime) {
    private val KEY_RECENTS = "recent_songs"
    private val KEY_SEARCHES = "recent_searches"
    private val MAX_SEARCHES = 8
    /**
     * Recently played is kept effectively unlimited for a TV listener: one entry per track and
     * old rows age out only once this many distinct songs have been played. Stored as a single
     * JSON string, so it stays bounded rather than growing with every play.
     */
    private val MAX_RECENTS = 500

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile private var prefs: SharedPreferences? = null
    /** Its lists were read. */
    internal val isOpen: Boolean get() = prefs != null

    private val _liked = MutableStateFlow<List<StoredSong>>(emptyList())
    val liked: StateFlow<List<StoredSong>> = _liked.asStateFlow()

    private val _recents = MutableStateFlow<List<StoredSong>>(emptyList())
    val recents: StateFlow<List<StoredSong>> = _recents.asStateFlow()

    private val _playlists = MutableStateFlow<List<StoredPlaylist>>(emptyList())
    val playlists: StateFlow<List<StoredPlaylist>> = _playlists.asStateFlow()

    private val _searches = MutableStateFlow<List<String>>(emptyList())
    /** What was searched for, newest first. */
    val searches: StateFlow<List<String>> = _searches.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        MusicSaver.finish() // Of this profile's last time open.
        val store = library.musicSecurePreferences.open(context, PREFS_NAME)
        _liked.value = decode(store.getString(KEY_LIKED, null), emptyList<StoredSong>())
        _recents.value = decode(store.getString(KEY_RECENTS, null), emptyList<StoredSong>())
        _playlists.value = decode(store.getString(KEY_PLAYLISTS, null), emptyList<StoredPlaylist>())
        _searches.value = decode(store.getString(KEY_SEARCHES, null), emptyList<String>())
        prefs = store
    }

    fun addSearch(words: String) {
        _searches.value = (listOf(words) + _searches.value.filterNot { it.equals(words, ignoreCase = true) }).take(MAX_SEARCHES)
        persist(KEY_SEARCHES, _searches.value)
    }

    fun clearSearches() {
        _searches.value = emptyList()
        persist(KEY_SEARCHES, _searches.value)
    }

    fun isLiked(videoId: String): Boolean = _liked.value.any { it.videoId == videoId }

    /** Returns true when the song is liked after the toggle. */
    @Synchronized
    fun toggleLike(song: Song): Boolean {
        if (song.videoId.isBlank()) return false
        val current = _liked.value
        val existing = current.firstOrNull { it.videoId == song.videoId }
        val next = if (existing != null) {
            current.filterNot { it.videoId == song.videoId }
        } else {
            listOf(song.toStored()) + current
        }
        _liked.value = next
        persist(KEY_LIKED, next)
        return existing == null
    }

    /** Changes Liked Songs in one go, for a sync. */
    @Synchronized
    fun changeLiked(change: (List<StoredSong>) -> List<StoredSong>) {
        val next = change(_liked.value)
        if (next == _liked.value) return
        _liked.value = next
        persist(KEY_LIKED, next)
    }

    /** Changes the playlists in one go, for a sync. */
    @Synchronized
    internal fun changePlaylists(change: (List<StoredPlaylist>) -> List<StoredPlaylist>) {
        val next = change(_playlists.value)
        if (next == _playlists.value) return
        _playlists.value = next
        persist(KEY_PLAYLISTS, next)
    }

    /** Puts [song] wherever a Spotify song stands under [pendingId]: its YouTube Music song was found. */
    @Synchronized
    internal fun replace(pendingId: String, song: Song) {
        val stored = song.toStored()
        fun List<StoredSong>.changed() = when {
            none { it.videoId == pendingId } -> this
            any { it.videoId == stored.videoId } -> filterNot { it.videoId == pendingId }
            else -> map { if (it.videoId == pendingId) stored else it }
        }
        changeLiked { it.changed() }
        changePlaylists { lists -> lists.map { it.copy(songs = it.songs.changed()) } }
    }

    /** Passes every song kept here through [change], and drops those from Recently Played that aren't [known] after it. */
    internal fun changeAll(change: (StoredSong) -> StoredSong, known: (StoredSong) -> Boolean) {
        fun List<StoredSong>.changed() = map(change).distinctBy { it.videoId }
        changeLiked { it.changed() }
        _recents.value = _recents.value.changed().filter(known)
        persist(KEY_RECENTS, _recents.value)
        _playlists.value = _playlists.value.map { list -> list.copy(songs = list.songs.changed()) }
        persist(KEY_PLAYLISTS, _playlists.value)
    }

    /** Moves [song] to the front of Recently Played, keeping one entry per video. */
    fun recordPlayed(song: Song) {
        if (song.videoId.isBlank()) return
        val next = (listOf(song.toStored()) + _recents.value.filterNot { it.videoId == song.videoId })
            .take(MAX_RECENTS)
        _recents.value = next
        persist(KEY_RECENTS, next)
    }

    @Synchronized
    fun createPlaylist(name: String? = null): StoredPlaylist {
        val title = name?.trim()?.takeIf { it.isNotBlank() }
            ?: "My Playlist ${_playlists.value.size + 1}"
        val playlist = StoredPlaylist(
            id = UUID.randomUUID().toString(),
            name = title,
            createdAt = System.currentTimeMillis()
        )
        _playlists.value = listOf(playlist) + _playlists.value
        persist(KEY_PLAYLISTS, _playlists.value)
        return playlist
    }

    @Synchronized
    fun addToPlaylist(playlistId: String, song: Song): Boolean {
        val current = _playlists.value
        val playlist = current.firstOrNull { it.id == playlistId } ?: return false
        if (playlist.songs.any { it.videoId == song.videoId }) return false
        val updated = playlist.copy(songs = playlist.songs + song.toStored())
        _playlists.value = current.map { if (it.id == playlistId) updated else it }
        persist(KEY_PLAYLISTS, _playlists.value)
        return true
    }

    /** Creates or replaces a local playlist by name; used by server imports. */
    @Synchronized
    fun importPlaylist(name: String, songs: List<Song>): StoredPlaylist {
        val title = name.trim().takeIf { it.isNotBlank() } ?: "Imported playlist"
        val existing = _playlists.value.firstOrNull { it.name.equals(title, ignoreCase = true) }
        val id = existing?.id ?: UUID.randomUUID().toString()
        val playlist = StoredPlaylist(
            id = id,
            name = title,
            songs = songs.distinctBy { it.videoId }.map { it.toStored() },
            createdAt = existing?.createdAt ?: System.currentTimeMillis()
        )
        _playlists.value = listOf(playlist) + _playlists.value.filterNot { it.id == id }
        persist(KEY_PLAYLISTS, _playlists.value)
        return playlist
    }

    @Synchronized
    fun removeFromPlaylist(playlistId: String, videoId: String) {
        val current = _playlists.value
        val playlist = current.firstOrNull { it.id == playlistId } ?: return
        val updated = playlist.copy(songs = playlist.songs.filterNot { it.videoId == videoId })
        _playlists.value = current.map { if (it.id == playlistId) updated else it }
        persist(KEY_PLAYLISTS, _playlists.value)
    }

    @Synchronized
    fun deletePlaylist(playlistId: String) {
        _playlists.value = _playlists.value.filterNot { it.id == playlistId }
        persist(KEY_PLAYLISTS, _playlists.value)
    }

    @Synchronized
    fun renamePlaylist(playlistId: String, name: String) {
        val title = name.trim().takeIf { it.isNotBlank() } ?: return
        _playlists.value = _playlists.value.map {
            if (it.id == playlistId) it.copy(name = title) else it
        }
        persist(KEY_PLAYLISTS, _playlists.value)
    }

    private inline fun <reified T> persist(key: String, value: T) {
        val prefs = prefs ?: return
        if (key == KEY_LIKED || key == KEY_PLAYLISTS) MusicLibrarySync.changed()
        MusicSaver.save("${library.name(PREFS_NAME)}/$key") {
            if (!library.removed) prefs.edit().putString(key, json.encodeToString(value)).apply()
        }
    }

    private inline fun <reified T> decode(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { json.decodeFromString<T>(raw) }.getOrDefault(fallback)
    }

    internal companion object {
        const val PREFS_NAME = "nuvio_music_library"
        const val KEY_LIKED = "liked_songs"
        const val KEY_PLAYLISTS = "playlists"
    }
}

internal fun Song.toStored(): StoredSong = StoredSong(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnailUrl,
    durationText = durationText,
    artistId = artistId,
    albumId = albumId,
    albumName = albumName,
    isVideo = isVideo,
    localUri = localUri,
    localPath = localPath
)
