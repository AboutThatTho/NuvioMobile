package com.nuvio.tv.thor.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/** A station from the Radio Browser directory (radio-browser.info), the same directory the Thor's Radio uses. */
data class Station(
    val id: String,
    val name: String,
    val url: String,
    val favicon: String,
    val tags: List<String>,
    val country: String,
    val countryCode: String,
    val bitrate: Int,
    val codec: String,
    /** The state or region, when the directory has it ("New York"). */
    val region: String = "",
) {
    /**
     * The station's style, from the directory's free-text tags: the first that reads like a genre (letters, a
     * sensible length), skipping years and decades ("1930") and long sentences. Null when none does.
     */
    val genre: String? get() = tags.firstOrNull { t ->
        t.any(Char::isLetter) && t.length in 3..22 && !Regex("^\\d{2,4}s?$").matches(t)
    }?.replaceFirstChar(Char::uppercase)

    /** Where the station is, for the "ON AIR · NEW YORK" line: region, else country. */
    val place: String get() = region.ifBlank { country }
    val title: String get() = name.trim().ifBlank { "Radio station" }
    val subtitle: String get() = listOfNotNull(tags.take(2).joinToString(" · ") { it.replaceFirstChar(Char::uppercase) }.ifBlank { null }, country.ifBlank { null }).joinToString(" · ")

    fun toJson(): JSONObject = JSONObject().put("stationuuid", id).put("name", name).put("url_resolved", url).put("favicon", favicon)
        .put("tags", tags.joinToString(",")).put("country", country).put("countrycode", countryCode).put("bitrate", bitrate).put("codec", codec).put("state", region)

    companion object {
        fun from(j: JSONObject): Station? {
            val url = j.optString("url_resolved").ifBlank { j.optString("url") }
            if (url.isBlank()) return null
            return Station(
                id = j.optString("stationuuid"), name = j.optString("name"), url = url, favicon = j.optString("favicon"),
                tags = j.optString("tags").split(',').map { it.trim() }.filter { it.isNotBlank() },
                country = j.optString("country"), countryCode = j.optString("countrycode"),
                bitrate = j.optInt("bitrate"), codec = j.optString("codec"),
                region = j.optString("state").trim(),
            )
        }
    }
}

enum class RadioShelf(val label: String) { Top("Top"), Trending("Trending"), Local("Near you"), Favourites("Favourites"), Recent("Recent"), Genres("Genres"), Search("Search") }

data class RadioNow(val station: Station, val playing: Boolean = false, val buffering: Boolean = true, val song: String? = null, val error: String? = null)

/**
 * Radio on the TV: browse thousands of live stations, favourites and recents, and keep listening while you move
 * around the app. Stops when a video starts.
 */
object RadioTv {
    private const val TAG = "RadioTv"
    private val servers = listOf("https://de1.api.radio-browser.info", "https://fi1.api.radio-browser.info", "https://de2.api.radio-browser.info", "https://nl1.api.radio-browser.info")
    private var serverIndex = 0
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var player: ExoPlayer? = null

    /** The Radio screen is showing (the "on air" pill hides there). */
    val onScreen = MutableStateFlow(false)
    private val mutableNow = MutableStateFlow<RadioNow?>(null)
    val now: StateFlow<RadioNow?> = mutableNow.asStateFlow()
    private val mutableFavourites = MutableStateFlow<List<Station>>(emptyList())
    val favourites: StateFlow<List<Station>> = mutableFavourites.asStateFlow()
    private val mutableRecent = MutableStateFlow<List<Station>>(emptyList())
    val recent: StateFlow<List<Station>> = mutableRecent.asStateFlow()

    /** Screenshot tests: a fixed station on air, presets and rows, and no network or player. */
    @Volatile internal var previewRows: Map<String, List<Station>>? = null
    internal fun previewWith(now: RadioNow?, favourites: List<Station>, recent: List<Station>, rows: Map<String, List<Station>>) {
        previewRows = rows
        mutableNow.value = now
        mutableFavourites.value = favourites
        mutableRecent.value = recent
    }

    fun init(context: Context) {
        if (app != null || previewRows != null) return
        app = context.applicationContext
        mutableFavourites.value = load("favourites")
        mutableRecent.value = load("recent")
    }

    private fun prefs() = app?.getSharedPreferences("thor_radio", Context.MODE_PRIVATE)
    private fun load(key: String): List<Station> = runCatching {
        val a = JSONArray(prefs()?.getString(key, null) ?: "[]")
        (0 until a.length()).mapNotNull { Station.from(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())
    private fun save(key: String, list: List<Station>) {
        prefs()?.edit()?.putString(key, JSONArray(list.map { it.toJson() }).toString())?.apply()
    }

    fun isFavourite(s: Station) = favourites.value.any { it.id == s.id }

    fun toggleFavourite(s: Station) {
        val list = favourites.value
        mutableFavourites.value = if (list.any { it.id == s.id }) list.filterNot { it.id == s.id } else listOf(s) + list
        save("favourites", mutableFavourites.value)
    }

    // ------------------------------------------------------------------ playing

    fun play(s: Station) {
        val context = app ?: return
        mutableRecent.value = (listOf(s) + recent.value.filterNot { it.id == s.id }).take(30)
        save("recent", mutableRecent.value)
        mutableNow.value = RadioNow(s)
        val p = player ?: ExoPlayer.Builder(context).build().also { created ->
            player = created
            created.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    mutableNow.value = mutableNow.value?.copy(playing = isPlaying, buffering = false, error = null)
                }
                override fun onPlaybackStateChanged(state: Int) {
                    mutableNow.value = mutableNow.value?.copy(buffering = state == Player.STATE_BUFFERING)
                }
                override fun onMediaMetadataChanged(metadata: MediaMetadata) {
                    // Stations send "Artist - Song" as ICY metadata.
                    val song = metadata.title?.toString()?.trim()?.takeIf { it.isNotBlank() && it != "-" }
                    if (song != null) mutableNow.value = mutableNow.value?.copy(song = song)
                }
                override fun onPlayerError(error: PlaybackException) {
                    Log.w(TAG, "Station failed", error)
                    mutableNow.value = mutableNow.value?.copy(playing = false, buffering = false, error = "This station isn't playing right now.")
                }
            })
        }
        p.setMediaItem(MediaItem.fromUri(s.url))
        p.prepare()
        p.playWhenReady = true
        countClick(s)
    }

    /** Pause, only if it's actually playing (a stale or repeated press does nothing). */
    fun pause() {
        val p = player ?: return
        if (p.isPlaying || p.playWhenReady) p.pause()
    }

    /** Resume the station that was paused; after an error, tune it again. */
    fun resume() {
        val n = now.value ?: return
        val p = player
        if (p == null || n.error != null || p.playbackState == Player.STATE_IDLE) { play(n.station); return }
        if (!p.isPlaying) p.play()
    }

    fun toggle() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else { if (p.playbackState == Player.STATE_IDLE) p.prepare(); p.play() }
    }

    fun stop() {
        player?.stop()
        player?.release()
        player = null
        mutableNow.value = null
    }

    /** A video is starting: the radio steps aside. */
    fun onVideoStarted() {
        if (player?.isPlaying == true) main.post { stop() }
    }

    // ------------------------------------------------------------------ the directory

    suspend fun stations(shelf: RadioShelf, genre: String? = null, query: String? = null): List<Station> = when (shelf) {
        RadioShelf.Favourites -> favourites.value
        RadioShelf.Recent -> recent.value
        RadioShelf.Top -> fetch("/json/stations/topclick/80")
        RadioShelf.Trending -> fetch("/json/stations/topvote/80")
        RadioShelf.Local -> search(country = Locale.getDefault().country)
        RadioShelf.Genres -> search(tag = genre.orEmpty())
        RadioShelf.Search -> if (query.isNullOrBlank()) emptyList() else search(name = query)
    }.distinctBy { it.name.lowercase().trim() to it.url }

    private val rowCache = HashMap<String, Pair<Long, List<Station>>>()

    /** A row for the Radio screen ("top", "trending", "local" or a genre tag), kept for 30 minutes. */
    suspend fun row(id: String): List<Station> {
        previewRows?.let { return it[id].orEmpty() }
        rowCache[id]?.let { (at, list) -> if (System.currentTimeMillis() - at < 30 * 60_000L && list.isNotEmpty()) return list }
        val list = when (id) {
            "top" -> stations(RadioShelf.Top)
            "trending" -> stations(RadioShelf.Trending)
            "local" -> stations(RadioShelf.Local)
            else -> search(tag = id).distinctBy { it.name.lowercase().trim() }
        }.take(40)
        rowCache[id] = System.currentTimeMillis() to list
        return list
    }

    /** Search by name: the stations found, or a failure (so "no matches" and "the directory didn't answer" differ). */
    suspend fun find(name: String): Result<List<Station>> = try {
        Result.success(stations(RadioShelf.Search, query = name))
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    /** A row for the Radio screen, or a failure with its own Retry. */
    suspend fun rowResult(id: String): Result<List<Station>> = try {
        Result.success(row(id))
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    private suspend fun search(name: String? = null, tag: String? = null, country: String? = null): List<Station> =
        fetch("/json/stations/search", buildMap {
            name?.takeIf { it.isNotBlank() }?.let { put("name", it) }
            tag?.takeIf { it.isNotBlank() }?.let { put("tag", it); put("tagExact", "false") }
            country?.takeIf { it.isNotBlank() }?.let { put("countrycode", it) }
            put("order", "clickcount"); put("reverse", "true"); put("hidebroken", "true"); put("limit", "80")
        })

    suspend fun genres(): List<Pair<String, Int>> = runCatching {
        val a = JSONArray(request("/json/tags", mapOf("order" to "stationcount", "reverse" to "true", "limit" to "60", "hidebroken" to "true")))
        (0 until a.length()).map { a.getJSONObject(it) }.map { it.optString("name") to it.optInt("stationcount") }
            .filter { it.first.length in 2..18 && it.second >= 40 }
    }.getOrDefault(emptyList())

    private suspend fun fetch(path: String, params: Map<String, String> = emptyMap()): List<Station> {
        val a = JSONArray(request(path, params))
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            .filter { it.optInt("lastcheckok", 1) == 1 }
            .mapNotNull { Station.from(it) }
    }

    private suspend fun request(path: String, params: Map<String, String>): String = withContext(Dispatchers.IO) {
        var last: Throwable? = null
        repeat(servers.size) {
            val server = servers[serverIndex % servers.size]
            try {
                val url = (server + path).toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
                http.newCall(Request.Builder().url(url).header("User-Agent", "NuvioTVThor/1.0").build()).execute().use { r ->
                    if (r.isSuccessful) return@withContext r.body?.string().orEmpty()
                    last = IllegalStateException("HTTP ${r.code}")
                }
            } catch (e: Throwable) {
                last = e
            }
            serverIndex++
        }
        throw last ?: IllegalStateException("Radio directory unavailable")
    }

    private fun countClick(s: Station) {
        scope.launch { runCatching { request("/json/url/${s.id}", emptyMap()) } }
    }
}
