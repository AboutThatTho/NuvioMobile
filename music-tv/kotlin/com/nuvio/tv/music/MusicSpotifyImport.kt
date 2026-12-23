package com.nuvio.tv.music

import android.content.Context
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.TrackMatcher
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.livetv.ui.plainError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** What an import is doing or did: the text to show, in the app's language. */
data class SpotifyImportState(
    val busy: Boolean = false,
    val progress: String? = null,
    val result: String? = null,
    val error: String? = null
)

/**
 * Copies a public Spotify playlist into a playlist of yours. The track list is read from the playlist's embed page, so
 * no Spotify account or key is needed; each track is matched to a YouTube Music song.
 */
class MusicSpotifyImportStore internal constructor(private val library: MusicRuntime) {
    private val scope = CoroutineScope(SupervisorJob(library.job) + Dispatchers.Main)
    private val _state = MutableStateFlow(SpotifyImportState())
    val state: StateFlow<SpotifyImportState> = _state.asStateFlow()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val idPattern = Regex("""(?:playlist/|playlist:)([A-Za-z0-9]+)""")

    /** Starts copying [playlistUrl]; the phone page and the TV both follow [state]. Main or any thread. */
    @Synchronized
    fun start(context: Context, playlistUrl: String) {
        if (_state.value.busy) return
        val texts = context.applicationContext.withAppLocale()
        if (idPattern.find(playlistUrl) == null) {
            _state.value = SpotifyImportState(error = texts.getString(R.string.music_integrations_paste_spotify_link))
            return
        }
        _state.value = SpotifyImportState(busy = true, progress = texts.getString(R.string.music_integrations_reading_playlist))
        scope.launch {
            _state.value = copyPlaylist(context.applicationContext, playlistUrl).fold(
                onSuccess = { SpotifyImportState(result = it) },
                onFailure = {
                    if (it is CancellationException) throw it
                    SpotifyImportState(error = plainError(texts, it, texts.getString(R.string.music_integrations_import_failed)))
                }
            )
        }
    }

    private suspend fun copyPlaylist(app: Context, playlistUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val concurrency = 2
            val paceMs = 300L
            val id = idPattern.find(playlistUrl.trim())?.groupValues?.getOrNull(1).orEmpty()
            val texts = app.withAppLocale()
            library.musicLibrary.init(app)
            val html = fetch("https://open.spotify.com/embed/playlist/$id")
            val entity = parseEntity(html)
            val name = entity.optString("name").ifBlank { texts.getString(R.string.music_screen_playlist) }
            val tracks = entity.optJSONArray("trackList") ?: error(texts.getString(R.string.music_lib_none_found))
            val total = tracks.length().coerceAtMost(100)
            val matchedSongs = ArrayList<Song>()
            for (range in (0 until total).chunked(concurrency)) {
                val chunk = coroutineScope {
                    range.map { i ->
                        async {
                            val track = tracks.optJSONObject(i)
                            val title = track?.optString("title")?.takeIf { it.isNotBlank() }
                            val artist = track?.optString("subtitle").orEmpty()
                            if (title == null) return@async i to null
                            val target = TrackMatcher.targetOf(
                                Song(
                                    videoId = "",
                                    title = title,
                                    artist = artist,
                                    thumbnailUrl = null,
                                )
                            )
                            val query = TrackMatcher.queries(target).firstOrNull()
                                ?.takeIf { it.isNotBlank() }
                                ?: listOf(title, artist)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" ")
                            val found = runCatching {
                                withTimeoutOrNull(12_000L) {
                                    YtMusicRepository.search(query, SearchFilter.SONGS)
                                }
                            }.getOrNull()?.getOrNull()
                            val candidates = found.orEmpty()
                                .asSequence()
                                .mapNotNull { result ->
                                    when (result) {
                                        is SearchResult.TopTrack -> result.song
                                        is SearchResult.Track -> result.song
                                        else -> null
                                    }
                                }
                                .filter { it.videoId.isNotBlank() }
                                .toList()
                            val song = TrackMatcher.best(candidates, target)
                                ?: candidates.firstOrNull { !it.isVideo }
                                ?: candidates.firstOrNull()
                            i to song
                        }
                    }.awaitAll()
                }
                chunk.sortedBy { it.first }.forEach { (_, song) ->
                    if (song != null) matchedSongs += song
                }
                _state.value = SpotifyImportState(busy = true, progress = texts.getString(R.string.music_integrations_matched_tracks, range.last() + 1, total))
                if (range.last() + 1 < total) delay(paceMs)
            }
            if (matchedSongs.isEmpty()) {
                error(texts.getString(R.string.music_lib_none_found))
            }
            withContext(Dispatchers.Main) {
                val playlist = library.musicLibrary.createPlaylist(name)
                val added = matchedSongs.count { library.musicLibrary.addToPlaylist(playlist.id, it) }
                texts.getString(R.string.music_integrations_imported_tracks, added, total, playlist.name)
            }
        }
    }

    private fun fetch(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
            )
            .build()
        client.newCall(request).execute().use { response ->
            require(response.isSuccessful) { "Spotify returned HTTP ${response.code}." }
            return response.body?.string().orEmpty()
        }
    }

    private fun parseEntity(html: String): JSONObject {
        val match = Regex(
            """<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL)
        ).find(html) ?: error("Spotify didn't return playlist details.")
        val root = JSONObject(match.groupValues[1])
        return root.getJSONObject("props")
            .getJSONObject("pageProps")
            .getJSONObject("state")
            .getJSONObject("data")
            .getJSONObject("entity")
    }
}
