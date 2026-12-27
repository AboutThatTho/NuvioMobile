package com.nuvio.tv.music

import android.content.Context
import android.util.Log
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.TrackMatcher
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.livetv.ui.plainError
import com.nuvio.tv.music.spotifyweb.SPOTIFY_LIKED
import com.nuvio.tv.music.spotifyweb.SpotifyLibrary
import com.nuvio.tv.music.spotifyweb.SpotifyPlaylist
import com.nuvio.tv.music.spotifyweb.SpotifyToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** [playlists] of the linked account, Liked Songs first; empty when none is linked. */
data class MusicSpotifyState(
    val playlists: List<SpotifyPlaylist> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    /** How many Liked Songs Spotify has, once they were read, and how many of them are done. */
    val liked: Int? = null,
    val likedDone: Int = 0
)

/** Under a playlist's name: that it is Spotify's, and whose. */
internal val SpotifyPlaylist.line: String get() = listOfNotNull("Spotify", owner?.takeIf { it.isNotBlank() }).joinToString(" · ")

/**
 * The linked Spotify account in Music. Its playlists are read live, so what you change in Spotify shows here; each opens as
 * an ordinary playlist page ([MusicSpotifyPage]) and plays from YouTube Music. Its Liked Songs are kept the same as the
 * ones here ([MusicSpotifyLikes]). Main thread.
 */
class MusicSpotifyStore internal constructor(private val library: MusicRuntime) {
    private val scope = CoroutineScope(SupervisorJob(library.job) + Dispatchers.Main.immediate)
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(MusicSpotifyState())
    val state: StateFlow<MusicSpotifyState> = _state.asStateFlow()

    private var spotify: SpotifyLibrary? = null
    private var matcher: MusicSpotifyMatcher? = null
    private var reading: Job? = null
    private var readAt = 0L
    private var likes: MusicSpotifyLikes? = null
    private val openingLikes = Mutex()
    /** Counts sign-ins, so that nothing of an earlier one is written after it ended. */
    @Volatile private var session = 0
    /** Set when Music opens: a song can be liked without its page. */
    internal var app: Context? = null

    private fun spotify(app: Context) = spotify
        ?: SpotifyLibrary(SpotifyToken(app) { library.musicSpotifyWebSession.cookie(app) }).also { spotify = it }

    @Synchronized
    internal fun matcher(app: Context) = matcher ?: MusicSpotifyMatcher(library, app).also { matcher = it }

    /** Shows the playlists saved last time, then reads the account again when that was a while ago or [force]d. */
    fun refresh(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        if (reading?.isActive == true) return
        reading = scope.launch {
            withContext(Dispatchers.IO) { library.musicSpotifyWebSession.init(app) }
            if (!library.musicSpotifyWebSession.state.value.connected) return@launch
            if (_state.value.playlists.isEmpty()) withContext(Dispatchers.IO) { saved(app) }?.let { saved ->
                readAt = if (saved.liked == null) 0L else saved.at
                _state.update { it.copy(playlists = saved.playlists, liked = saved.liked, likedDone = saved.liked ?: 0) }
            }
            if (!force && System.currentTimeMillis() - readAt in 0 until FRESH_MS) return@launch
            _state.update { it.copy(loading = true, error = null) }
            try {
                val liked = SpotifyPlaylist(SPOTIFY_LIKED, app.withAppLocale().getString(R.string.music_p2_liked_songs), imageUrl = LIKED_COVER)
                val playlists = listOf(liked) + spotify(app).playlists()
                _state.update { it.copy(playlists = playlists) }
                // Not finished until the Liked Songs are in: closed before that, the next time goes on with them.
                save(app, Saved(0L, playlists, _state.value.liked))
                if (library.musicSpotifyWebSession.state.value.accountName == null) {
                    runCatching { spotify(app).accountName() }.getOrNull()?.let(library.musicSpotifyWebSession::setName)
                }
                likes(app).sync(again = force) { done, total -> _state.update { it.copy(liked = total, likedDone = done) } }
                readAt = System.currentTimeMillis()
                _state.update { it.copy(loading = false) }
                save(app, Saved(readAt, playlists, _state.value.liked))
            } catch (e: CancellationException) {
                throw e
            } catch (_: SearchFailed) {
                _state.update { it.copy(loading = false, error = app.withAppLocale().getString(R.string.music_youtube_music_limited)) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = errorText(app, e)) }
            }
        }
    }

    /** [song] was liked or unliked here: Spotify is told a moment later, or at the next sync when that fails. */
    fun likeChanged(song: Song, liked: Boolean) {
        val app = app ?: return
        if (song.videoId.isBlank() || ':' in song.videoId) return // Not from YouTube Music.
        scope.launch {
            withContext(Dispatchers.IO) { library.musicSpotifyWebSession.init(app) }
            if (!library.musicSpotifyWebSession.state.value.connected) return@launch
            val likes = likes(app)
            likes.changed(song, liked)
            delay(LIKE_WAIT_MS)
            try {
                likes.send()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "a like wasn't passed on yet", e)
            }
        }
    }

    private suspend fun likes(app: Context): MusicSpotifyLikes = openingLikes.withLock {
        likes ?: withContext(Dispatchers.IO) {
            library.musicLibrary.init(app)
            runCatching { json.decodeFromString<SpotifyLikesRecord>(likesFile(app).readText()) }.getOrDefault(SpotifyLikesRecord())
        }.let { record ->
            MusicSpotifyLikes(Account(app), matcher(app), library.musicLibrary::changeLiked, record) { write(likesFile(app), json.encodeToString(it)) }
        }.also { likes = it }
    }

    private inner class Account(private val app: Context) : MusicSpotifyLikes.Remote {
        override suspend fun liked() = spotify(app).liked()
        override suspend fun setLiked(tracks: List<String>, liked: Boolean) = spotify(app).setLiked(tracks, liked)
        override suspend fun find(song: Song): String? {
            matcher(app).trackOf(song.videoId)?.let { return it }
            val target = TrackMatcher.targetOf(song)
            val words = TrackMatcher.queries(target).firstOrNull() ?: return null
            // The very song or none: a near miss would put another one in your Spotify.
            val found = spotify(app).search(words).associateBy { it.toPendingSong() }
            return TrackMatcher.best(found.keys.toList(), target)?.let { found[it]?.id }
        }
    }

    /** A new sign-in: keeps it and brings its library in. */
    fun signedIn(context: Context, cookie: String) {
        disconnect(context)
        library.musicSpotifyWebSession.save(context, cookie)
        refresh(context, force = true)
    }

    fun disconnect(context: Context) {
        scope.coroutineContext.cancelChildren()
        spotify = null
        likes = null
        readAt = 0L
        _state.value = MusicSpotifyState()
        library.musicSpotifyWebSession.clear(context)
        SpotifyToken.clearCookies()
        synchronized(this) {
            session++
            file(context).delete()
            likesFile(context).delete()
        }
    }

    /** Opens the page of [browseId] ([SPOTIFY_PAGE_PREFIX] and an id). Its caller closes it. */
    internal fun open(context: Context, browseId: String): MusicSpotifyPage {
        val app = context.applicationContext
        val spotify = spotify(app)
        return MusicSpotifyPage(scope, matcher(app), PlayerQueue(app)) { onPage -> spotify.tracks(browseId.removePrefix(SPOTIFY_PAGE_PREFIX), onPage) }
            .also { it.load() }
    }

    private inner class PlayerQueue(private val app: Context) : MusicSpotifyPage.Queue {
        private val player get() = library.musicPlayer
        override val songs get() = player.state.value.queue
        override fun play(songs: List<Song>, index: Int) {
            player.init(app)
            player.playQueue(songs, index)
        }
        override fun add(songs: List<Song>) = player.extendQueue(songs)
    }

    private fun errorText(app: Context, error: Throwable) = plainError(app, error, app.withAppLocale().getString(R.string.music_error_page))

    @Serializable
    private class Saved(val at: Long, val playlists: List<SpotifyPlaylist>, val liked: Int? = null)

    private fun file(context: Context) = File(context.filesDir, library.name("music_spotify.json"))
    private fun likesFile(context: Context) = File(context.filesDir, library.name("music_spotify_likes.json"))
    private fun saved(app: Context): Saved? = runCatching { json.decodeFromString<Saved>(file(app).readText()) }.getOrNull()
    private suspend fun save(app: Context, saved: Saved) = write(file(app), json.encodeToString(saved))
    private suspend fun write(file: File, text: String) {
        val from = session
        withContext(Dispatchers.IO) {
            synchronized(this@MusicSpotifyStore) {
                if (!library.removed && from == session) runCatching { file.writeText(text) }
            }
        }
    }

    private companion object {
        const val TAG = "MusicSpotify"
        /** A like taken back at once isn't passed on. */
        const val LIKE_WAIT_MS = 3_000L
        const val FRESH_MS = 30 * 60_000L
        /** Spotify's own picture for Liked Songs. */
        const val LIKED_COVER = "https://misc.scdn.co/liked-songs/liked-songs-640.png"
    }
}
