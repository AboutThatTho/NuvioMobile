package com.nuvio.app.features.radio

import com.nuvio.app.core.network.createApiHttpClient
import com.nuvio.app.features.thor.ThorStore
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A live radio station, as the Radio Browser directory (radio-browser.info) lists it. */
@Serializable
data class RadioStation(
    @SerialName("stationuuid") val id: String,
    val name: String = "",
    /** The stream itself, after the directory has followed playlists (.pls / .m3u). */
    @SerialName("url_resolved") val url: String = "",
    val favicon: String = "",
    val tags: String = "",
    val country: String = "",
    @SerialName("countrycode") val countryCode: String = "",
    val language: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val hls: Int = 0,
    val homepage: String = "",
    val votes: Int = 0,
    @SerialName("clickcount") val clicks: Int = 0,
    @SerialName("lastcheckok") val lastCheckOk: Int = 1,
) {
    val title: String get() = name.trim().ifBlank { "Radio station" }
    val tagList: List<String> get() = tags.split(',').map { it.trim() }.filter { it.isNotBlank() }
    val subtitle: String
        get() = listOfNotNull(
            tagList.take(2).joinToString(" · ") { it.replaceFirstChar(Char::uppercase) }.ifBlank { null },
            country.ifBlank { null },
        ).joinToString(" · ")
    val quality: String?
        get() = when {
            bitrate >= 256 -> "HQ"
            bitrate > 0 -> "${bitrate}k"
            else -> null
        }
}

/** A genre to browse, with how many stations it has. */
@Serializable
data class RadioTag(val name: String, @SerialName("stationcount") val count: Int = 0)

/** The animation on both screens while a station plays; the Ambilight follows it. */
enum class RadioVisual(val label: String, val blurb: String) {
    Pulse("Pulse", "Rings burst on the beat"),
    Spectrum("Spectrum", "Bass to treble across the lights"),
    Aurora("Aurora", "Slow drifting colour"),
    Orbit("Orbit", "Light chases around the rings"),
    Still("Still", "Calm colour, no motion"),
}

/** What the music is doing right now, measured from the audio about 30 times a second. */
data class RadioSpectrum(
    /** Log-spaced bands from about 40 Hz to 16 kHz, 0..1. */
    val bands: List<Float> = List(BANDS) { 0f },
    val bass: Float = 0f,
    val mid: Float = 0f,
    val treble: Float = 0f,
    /** Overall loudness, 0..1. */
    val level: Float = 0f,
    /** 1 right on a beat, falling to 0 before the next. */
    val beat: Float = 0f,
    /** Counts beats, so animations can start something new on each one. */
    val beats: Long = 0L,
) {
    companion object {
        const val BANDS = 32
    }
}

/** The station playing, and how it's going. */
data class RadioNowPlaying(
    val station: RadioStation,
    val playing: Boolean = false,
    val buffering: Boolean = true,
    /** "Artist - Song", when the station sends it. */
    val song: String? = null,
    val error: String? = null,
    /** Colours taken from the station's logo (ARGB), for the animations and the lights. */
    val palette: List<Int> = emptyList(),
)

/** The platform's radio player. */
interface RadioEngine {
    fun play(station: RadioStation)
    fun pause()
    fun resume()
    fun stop()
}

enum class RadioShelf(val label: String) {
    Top("Top"),
    Trending("Trending"),
    Local("Near you"),
    Favourites("Favourites"),
    Recent("Recent"),
    Genre("Genre"),
    Search("Search"),
}

/**
 * Live Radio: browsing the directory, favourites and recents, and what's playing.
 * The player itself is the platform's [RadioEngine]; it reports back through [report].
 */
object Radio {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private val client by lazy { createApiHttpClient() }
    private val servers = listOf(
        "https://de1.api.radio-browser.info",
        "https://fi1.api.radio-browser.info",
        "https://de2.api.radio-browser.info",
        "https://nl1.api.radio-browser.info",
    )
    private var serverIndex = 0

    private const val KEY_FAVOURITES = "radio_favourites"
    private const val KEY_RECENT = "radio_recent"
    private const val KEY_VISUAL = "radio_visual"
    private const val KEY_LIGHTS = "radio_lights"

    var engine: RadioEngine? = null
        private set
    /** The country to show under "Near you" (two letters), from the device. */
    var homeCountry: String = ""

    fun install(engine: RadioEngine) {
        this.engine = engine
        load()
        // A video starting takes over: the radio stops.
        scope.launch {
            com.nuvio.app.features.player.dualscreen.DualScreenBridge.state.collect { video ->
                if (video != null && mutableNow.value != null) stop()
            }
        }
    }

    private val mutableNow = MutableStateFlow<RadioNowPlaying?>(null)
    val now: StateFlow<RadioNowPlaying?> = mutableNow.asStateFlow()

    private val mutableSpectrum = MutableStateFlow(RadioSpectrum())
    val spectrum: StateFlow<RadioSpectrum> = mutableSpectrum.asStateFlow()

    private val mutableVisual = MutableStateFlow(RadioVisual.Pulse)
    val visual: StateFlow<RadioVisual> = mutableVisual.asStateFlow()

    /** The Ambilight (rings and bottom glow) follows the animation. */
    private val mutableLightsLinked = MutableStateFlow(true)
    val lightsLinked: StateFlow<Boolean> = mutableLightsLinked.asStateFlow()

    private val mutableFavourites = MutableStateFlow<List<RadioStation>>(emptyList())
    val favourites: StateFlow<List<RadioStation>> = mutableFavourites.asStateFlow()

    private val mutableRecent = MutableStateFlow<List<RadioStation>>(emptyList())
    val recent: StateFlow<List<RadioStation>> = mutableRecent.asStateFlow()

    /** The list the station was picked from, for next / previous. */
    private var queue: List<RadioStation> = emptyList()

    private var loaded = false

    internal fun load() {
        if (loaded || ThorStore.backend == null) return
        loaded = true
        val list = ListSerializer(RadioStation.serializer())
        ThorStore.get(KEY_FAVOURITES)?.let { saved -> runCatching { json.decodeFromString(list, saved) }.getOrNull()?.let { mutableFavourites.value = it } }
        ThorStore.get(KEY_RECENT)?.let { saved -> runCatching { json.decodeFromString(list, saved) }.getOrNull()?.let { mutableRecent.value = it } }
        ThorStore.get(KEY_VISUAL)?.let { name -> RadioVisual.entries.firstOrNull { it.name == name } }?.let { mutableVisual.value = it }
        ThorStore.get(KEY_LIGHTS)?.let { mutableLightsLinked.value = it != "0" }
    }

    // ------------------------------------------------------------------ playing

    fun play(station: RadioStation, from: List<RadioStation> = emptyList()) {
        if (station.url.isBlank()) return
        if (from.isNotEmpty()) queue = from
        mutableNow.value = RadioNowPlaying(station = station, playing = false, buffering = true)
        mutableSpectrum.value = RadioSpectrum()
        engine?.play(station)
        remember(station)
        countClick(station)
    }

    fun togglePause() {
        val current = mutableNow.value ?: return
        if (current.playing || current.buffering) engine?.pause() else engine?.resume()
    }

    fun stop() {
        engine?.stop()
        mutableNow.value = null
        mutableSpectrum.value = RadioSpectrum()
    }

    fun next() = step(1)
    fun previous() = step(-1)

    private fun step(by: Int) {
        val current = mutableNow.value?.station ?: return
        val list = queue.ifEmpty { favourites.value.ifEmpty { recent.value } }
        if (list.isEmpty()) return
        val index = list.indexOfFirst { it.id == current.id }
        val next = list[((if (index < 0) 0 else index + by) % list.size + list.size) % list.size]
        if (next.id != current.id) play(next)
    }

    fun setVisual(visual: RadioVisual) {
        mutableVisual.value = visual
        ThorStore.put(KEY_VISUAL, visual.name)
    }

    fun cycleVisual(by: Int = 1) {
        val all = RadioVisual.entries
        setVisual(all[((visual.value.ordinal + by) % all.size + all.size) % all.size])
    }

    fun setLightsLinked(on: Boolean) {
        mutableLightsLinked.value = on
        ThorStore.put(KEY_LIGHTS, if (on) "1" else "0")
    }

    /** From the platform player. */
    fun report(update: (RadioNowPlaying) -> RadioNowPlaying) {
        val current = mutableNow.value ?: return
        mutableNow.value = update(current)
    }

    fun reportSpectrum(spectrum: RadioSpectrum) {
        mutableSpectrum.value = spectrum
    }

    // ------------------------------------------------------------------ favourites and recents

    fun isFavourite(station: RadioStation): Boolean = favourites.value.any { it.id == station.id }

    fun toggleFavourite(station: RadioStation) {
        val list = favourites.value
        mutableFavourites.value = if (list.any { it.id == station.id }) list.filterNot { it.id == station.id } else listOf(station) + list
        save(KEY_FAVOURITES, mutableFavourites.value)
    }

    private fun remember(station: RadioStation) {
        mutableRecent.value = (listOf(station) + recent.value.filterNot { it.id == station.id }).take(30)
        save(KEY_RECENT, mutableRecent.value)
    }

    private fun save(key: String, list: List<RadioStation>) {
        ThorStore.put(key, json.encodeToString(ListSerializer(RadioStation.serializer()), list))
    }

    // ------------------------------------------------------------------ the directory

    suspend fun stations(shelf: RadioShelf, genre: String? = null, query: String? = null): List<RadioStation> = when (shelf) {
        RadioShelf.Favourites -> favourites.value
        RadioShelf.Recent -> recent.value
        RadioShelf.Top -> fetch("/json/stations/topclick/80")
        RadioShelf.Trending -> fetch("/json/stations/topvote/80")
        RadioShelf.Local -> if (homeCountry.isBlank()) fetch("/json/stations/topclick/80") else search(country = homeCountry)
        RadioShelf.Genre -> search(tag = genre.orEmpty())
        RadioShelf.Search -> search(name = query.orEmpty())
    }.filter { it.url.isNotBlank() && it.lastCheckOk == 1 }.distinctBy { it.name.lowercase().trim() to it.url }

    private suspend fun search(name: String? = null, tag: String? = null, country: String? = null): List<RadioStation> =
        fetch(
            "/json/stations/search",
            buildMap {
                name?.takeIf { it.isNotBlank() }?.let { put("name", it) }
                tag?.takeIf { it.isNotBlank() }?.let { put("tag", it); put("tagExact", "false") }
                country?.takeIf { it.isNotBlank() }?.let { put("countrycode", it) }
                put("order", "clickcount")
                put("reverse", "true")
                put("hidebroken", "true")
                put("limit", "80")
            },
        )

    suspend fun genres(): List<RadioTag> = runCatching {
        val body = request("/json/tags", mapOf("order" to "stationcount", "reverse" to "true", "limit" to "60", "hidebroken" to "true"))
        json.decodeFromString(ListSerializer(RadioTag.serializer()), body)
            .filter { it.name.length in 2..18 && it.count >= 40 }
    }.getOrDefault(emptyList())

    private suspend fun fetch(path: String, params: Map<String, String> = emptyMap()): List<RadioStation> =
        json.decodeFromString(ListSerializer(RadioStation.serializer()), request(path, params))

    /** Tries each directory server in turn. */
    private suspend fun request(path: String, params: Map<String, String>): String {
        var lastError: Throwable? = null
        repeat(servers.size) {
            val server = servers[serverIndex % servers.size]
            try {
                val response = client.get(server + path) {
                    header("User-Agent", "NuvioThor/1.0")
                    params.forEach { (key, value) -> parameter(key, value) }
                }
                if (response.status.isSuccess()) return response.bodyAsText()
                lastError = IllegalStateException("HTTP ${response.status.value}")
            } catch (error: Throwable) {
                lastError = error
            }
            serverIndex++
        }
        throw lastError ?: IllegalStateException("Radio directory unavailable")
    }

    /** The directory asks apps to report plays; it keeps its "top" lists honest. */
    private fun countClick(station: RadioStation) {
        scope.launch { runCatching { request("/json/url/${station.id}", emptyMap()) } }
    }
}
