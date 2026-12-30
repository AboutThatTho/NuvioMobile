package com.nuvio.tv.music

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.data.sources.TrackMatcher
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.livetv.ui.plainError
import com.nuvio.tv.music.MusicFilters.isYouTubeTrack
import com.nuvio.tv.music.spotifyweb.SPOTIFY_LIKED
import com.nuvio.tv.music.spotifyweb.SpotifyLibrary
import com.nuvio.tv.music.spotifyweb.SpotifyPlaylist
import com.nuvio.tv.music.spotifyweb.SpotifyToken
import com.nuvio.tv.music.spotifyweb.SpotifyTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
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
    /** How many Liked Songs Spotify has, once they were read. */
    val liked: Int? = null
)

/** Under a playlist's name: that it is Spotify's, and whose. */
internal val SpotifyPlaylist.line: String get() = listOfNotNull("Spotify", owner?.takeIf { it.isNotBlank() }).joinToString(" · ")

/**
 * The linked Spotify account in Music. Its playlists are read live, so what you change in Spotify shows here; each opens as
 * an ordinary playlist page ([MusicSpotifyPage]). Its Liked Songs are kept the same as the ones here ([MusicSpotifyLikes]).
 * All of it shows as Spotify has it, without asking YouTube; a song's YouTube Music one is found when it is needed
 * ([matched]) and remembered. Main thread.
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
    /** Not ended by signing out: Spotify's songs stay in the library, and still have to play. */
    private val finding = CoroutineScope(SupervisorJob(library.job) + Dispatchers.Main.immediate)
    private val looking = HashMap<String, Deferred<Song?>>()
    private var ahead: Job? = null
    private var aheadFrom = 0L
    private val _found = MutableStateFlow<Map<String, Song>>(emptyMap())
    /** The YouTube Music songs found so far, by Spotify id. */
    internal val found: StateFlow<Map<String, Song>> = _found.asStateFlow()
    private val _missing = MutableStateFlow<Set<String>>(emptySet())
    /** Spotify songs YouTube Music turned out not to have, by Spotify id. */
    internal val missing: StateFlow<Set<String>> = _missing.asStateFlow()
    /** Counts sign-ins, so that nothing of an earlier one is written after it ended. */
    @Volatile private var session = 0
    /** Set when Music opens: a song can be liked without its page. */
    internal var app: Context? = null

    private fun spotify(app: Context) = spotify
        ?: SpotifyLibrary(SpotifyToken(app) { library.musicSpotifyWebSession.cookie(app) }).also { spotify = it }

    @Synchronized
    internal fun matcher(app: Context) = matcher ?: MusicSpotifyMatcher(library, app).also { matcher = it }

    /** Shows the playlists saved last time, then reads the account again when that was [olderThanMs] ago or [force]d. */
    fun refresh(context: Context, force: Boolean = false, olderThanMs: Long = FRESH_MS) {
        val app = context.applicationContext
        if (reading?.isActive == true) return
        reading = scope.launch {
            matcher(app).all().let { known -> _found.update { known + it } }
            withContext(Dispatchers.IO) { library.musicSpotifyWebSession.init(app) }
            if (!library.musicSpotifyWebSession.state.value.connected) return@launch
            if (_state.value.playlists.isEmpty()) withContext(Dispatchers.IO) { saved(app) }?.let { saved ->
                readAt = if (saved.liked == null) 0L else saved.at
                _state.update { it.copy(playlists = saved.playlists, liked = saved.liked) }
            }
            if (!force && System.currentTimeMillis() - readAt in 0 until olderThanMs) return@launch
            _state.update { it.copy(loading = true, error = null) }
            // On its own, so that neither waits for the other.
            val syncing = async { runCatching { likes(app).sync() } }
            try {
                val liked = SpotifyPlaylist(SPOTIFY_LIKED, app.withAppLocale().getString(R.string.music_p2_liked_songs), imageUrl = LIKED_COVER)
                val playlists = listOf(liked) + spotify(app).playlists()
                _state.update { it.copy(playlists = playlists) }
                // Not finished until the Liked Songs are in: closed before that, the next time reads them.
                save(app, Saved(0L, playlists, _state.value.liked))
                if (library.musicSpotifyWebSession.state.value.accountName == null) {
                    runCatching { spotify(app).accountName() }.getOrNull()?.let(library.musicSpotifyWebSession::setName)
                }
                val count = syncing.await().getOrThrow()
                readAt = System.currentTimeMillis()
                _state.update { it.copy(loading = false, liked = count) }
                save(app, Saved(readAt, playlists, count))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncing.join() // Its songs are in all the same.
                _state.update { it.copy(loading = false, error = errorText(app, e)) }
            }
        }
    }

    /** [song] itself, or the YouTube Music one of a Spotify song when it was found already. */
    internal fun known(song: Song): Song = _found.value[song.pendingSpotifyId] ?: song

    /**
     * The YouTube Music song of a Spotify song; any other song is itself. It is looked for the first time only, then takes
     * the Spotify song's place in the library and the queue. Null when YouTube Music has none, [SearchFailed] when it can't
     * be asked. One song at a time, as they are needed: see [MusicSpotifyMatcher].
     */
    internal suspend fun matched(song: Song): Song? = withContext(Dispatchers.Main.immediate) {
        val id = song.pendingSpotifyId ?: return@withContext song
        val app = app ?: return@withContext null
        _found.value[id] ?: looking.getOrPut(id) {
            // On its own: the player asks again when a skip took away the first one's turn.
            finding.async(start = CoroutineStart.LAZY) { try { look(app, id, song) } finally { looking.remove(id) } }
        }.await()
    }

    /**
     * Finds the first few of [songs] before they are played, so that they start at once; the last call counts. One at a time
     * and after whatever is about to play, and not for a while after YouTube Music refused. [withLink]: the first one's link too.
     */
    internal fun lookAhead(songs: List<Song>, withLink: Boolean = false) {
        ahead?.cancel()
        val first = songs.take(AHEAD)
        if (!withLink && first.none { known(it).isUnmatchedSpotify } || SystemClock.elapsedRealtime() < aheadFrom) return
        ahead = finding.launch {
            delay(AHEAD_WAIT_MS)
            try {
                for ((index, song) in first.withIndex()) {
                    if (known(song).isUnmatchedSpotify) {
                        while (looking.isNotEmpty()) delay(AHEAD_WAIT_MS)
                        matched(song)
                        delay(AHEAD_WAIT_MS)
                    }
                    val match = known(song)
                    if (withLink && index == 0 && match.isYouTubeTrack() && !match.isUnmatchedSpotify) {
                        withContext(Dispatchers.IO) { runCatching { library.musicStreamResolver.resolve(match.videoId) } }
                    }
                }
            } catch (_: SearchFailed) {
                aheadFrom = SystemClock.elapsedRealtime() + AHEAD_REST_MS
            }
        }
    }

    private suspend fun look(app: Context, id: String, song: Song): Song? {
        val track = SpotifyTrack(id, song.title, song.artist, song.albumName, song.durationMillis().toInt(), song.thumbnailUrl)
        val match = matcher(app).run { remembered(listOf(track))[id] ?: look(track) }
        if (match == null) {
            _missing.update { it + id }
            return null
        }
        withContext(Dispatchers.IO) { library.musicSpotifyWebSession.init(app) }
        val likes = if (library.musicSpotifyWebSession.state.value.connected) likes(app) else null
        _missing.update { it - id }
        _found.update { it + (id to match) }
        library.musicLibrary.replace(song.videoId, match)
        library.musicPlayer.replaceQueued(song.videoId, match)
        likes?.found(id, match)
        return match
    }

    /** [song] was liked or unliked here: Spotify is told a moment later, or at the next sync when that fails. */
    fun likeChanged(song: Song, liked: Boolean) {
        val app = app ?: return
        if (song.videoId.isBlank() || ':' in song.videoId && !song.isUnmatchedSpotify) return // From another source.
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

    /**
     * Until 1.3.0-beta.3 a song YouTube Music's search didn't really find became whatever it listed first, and that one
     * played under the picked song's name. Every song found then is Spotify's own again, to be found anew when it is needed.
     * Blocking; before Music opens.
     */
    internal fun forgetGuesses(app: Context) {
        val done = MusicSpotifyMatcher.file(app, library)
        if (done.exists()) return
        val file = File(app.filesDir, library.name(GUESSES))
        val guesses = runCatching { json.decodeFromString<Map<String, StoredSong>>(file.readText()) }.getOrDefault(emptyMap())
        val byVideo = guesses.entries.groupBy { it.value.videoId }
        fun own(song: StoredSong): StoredSong {
            val id = byVideo[song.videoId]?.firstOrNull { it.value.title == song.title && it.value.artist == song.artist }?.key ?: return song
            // Its length was the other song's.
            return StoredSong(pendingId(id), song.title, song.artist, song.thumbnailUrl, albumName = song.albumName)
        }
        library.musicLibrary.init(app)
        // With Spotify's cover and none of ours: a phone found it and sent it here, and may have guessed.
        library.musicLibrary.changeAll(::own) { it.toSong().isUnmatchedSpotify || "scdn.co" !in it.thumbnailUrl.orEmpty() }
        library.musicQueueStore.restore(app)?.let { queue ->
            val songs = queue.songs.map { song -> own(song.toStored()).takeIf { it.videoId != song.videoId }?.toSong() ?: song }
            library.musicQueueStore.save(app, MusicPlayerStore.State(queue = songs, index = queue.index, positionMs = queue.positionMs,
                durationMs = queue.durationMs, repeatMode = queue.repeatMode, shuffle = queue.shuffle))
        }
        if (likesFile(app).exists()) {
            val record = savedLikes(app)
            val here = library.musicLibrary.liked.value.mapTo(HashSet()) { it.videoId }
            // Two songs could become the same one, and then only one was kept: the next sync brings the other back.
            val links = record.links.mapNotNull { (id, video) ->
                val now = if (guesses[id]?.videoId == video) pendingId(id).takeIf { it in here } else video
                now?.let { id to it }
            }.toMap()
            likesFile(app).writeText(json.encodeToString(record.copy(links = links, waiting = record.waiting.map { it.copy(song = own(it.song)) })))
        }
        MusicSaver.finish()
        done.writeText("{}")
        file.delete()
        MusicLibrarySync.changed() // It waited for this.
    }

    private fun savedLikes(app: Context): SpotifyLikesRecord =
        runCatching { json.decodeFromString<SpotifyLikesRecord>(likesFile(app).readText()) }.getOrDefault(SpotifyLikesRecord())

    private suspend fun likes(app: Context): MusicSpotifyLikes = openingLikes.withLock {
        likes ?: withContext(Dispatchers.IO) {
            library.musicLibrary.init(app)
            savedLikes(app)
        }.let { record ->
            MusicSpotifyLikes(Account(app), matcher(app), library.musicLibrary::changeLiked, record) { write(likesFile(app)) { json.encodeToString(it) } }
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
        end(context)
        library.musicSpotifyWebSession.save(context, cookie)
        refresh(context, force = true)
    }

    /** The sign-in changed on another device. [same]: still the same account, so what is known of it stays. */
    internal fun signInSynced(app: Context, same: Boolean) {
        // Not in the scope, which ending the earlier sign-in empties.
        finding.launch {
            if (same) spotify = null else end(app)
            withContext(Dispatchers.IO) { library.musicSpotifyWebSession.reload(app) }
            if (library.musicSpotifyWebSession.state.value.connected) refresh(app, force = true)
        }
    }

    fun disconnect(context: Context) {
        end(context)
        library.musicSpotifyWebSession.clear(context)
    }

    private fun end(context: Context) {
        scope.coroutineContext.cancelChildren()
        spotify = null
        likes = null
        readAt = 0L
        _state.value = MusicSpotifyState()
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
        return MusicSpotifyPage(scope, found, PlayerQueue(app)) { onPage -> spotify.tracks(browseId.removePrefix(SPOTIFY_PAGE_PREFIX), onPage) }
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

    private fun file(context: Context) = File(context.filesDir, library.name(FILES[0]))
    private fun likesFile(context: Context) = File(context.filesDir, library.name(FILES[1]))
    private fun saved(app: Context): Saved? = runCatching { json.decodeFromString<Saved>(file(app).readText()) }.getOrNull()
    private suspend fun save(app: Context, saved: Saved) = write(file(app)) { json.encodeToString(saved) }
    private suspend fun write(file: File, text: () -> String) {
        val from = session
        withContext(Dispatchers.IO) {
            synchronized(this@MusicSpotifyStore) {
                if (!library.removed && from == session) runCatching { file.writeText(text()) }
            }
        }
    }

    internal companion object {
        /** What is kept of the account, for each profile. */
        val FILES = listOf("music_spotify.json", "music_spotify_likes.json")
        /** The songs found until 1.3.0-beta.3, some of them wrongly. */
        const val GUESSES = "music_spotify_songs.json"
        private const val TAG = "MusicSpotify"
        /** A like taken back at once isn't passed on. */
        private const val LIKE_WAIT_MS = 3_000L
        /** How many songs are found ahead of time, how far apart, and how long not after YouTube Music refused. */
        private const val AHEAD = 3
        private const val AHEAD_WAIT_MS = 700L
        private const val AHEAD_REST_MS = 10 * 60_000L
        private const val FRESH_MS = 30 * 60_000L
        /** Opening Library, where a change made in Spotify is looked for. */
        const val LIBRARY_FRESH_MS = 5 * 60_000L
        /** Spotify's own picture for Liked Songs. */
        private const val LIKED_COVER = "https://misc.scdn.co/liked-songs/liked-songs-640.png"
    }
}
