package com.nuvio.tv.thor.live

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Nuvio's own 24/7 stations, in the spirit of FieldStation42: channels that play a show on a schedule, so you flip
 * to them like cable. Each one plays the same streams your add-ons find for that episode; the schedule comes from
 * the clock alone (see [StationSchedule]), so every TV and the Thor agree on what's on. They sit in Live TV beside
 * your playlist channels, with real guide listings.
 */
object Stations {
    private const val TAG = "ThorStations"
    const val SCHEME = "nuvio-station://"
    /** Every schedule starts counting from midnight New York time, 1 January 2026. */
    private const val EPOCH_MS = 1_767_243_600_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build() }
    private var prefs: SharedPreferences? = null
    private var app: Context? = null

    /** A station: what it plays and how it's billed. */
    data class Def(val id: String, val name: String, val imdb: String, val number: Int, val fallbackMinutes: Int, val blurb: String)

    /** The stations built in so far. */
    val builtIn = listOf(
        Def("dbz247", "DBZ 24/7", "tt0214341", 900, 24, "Dragon Ball Z from the first episode, around the clock"),
    )

    private val mutableChannels = MutableStateFlow<List<LiveChannel>>(emptyList())
    val channels: StateFlow<List<LiveChannel>> = mutableChannels.asStateFlow()
    private val mutablePrograms = MutableStateFlow<Map<String, List<LiveProgram>>>(emptyMap())
    val programs: StateFlow<Map<String, List<LiveProgram>>> = mutablePrograms.asStateFlow()
    private val schedules = HashMap<String, StationSchedule>()
    private val posters = HashMap<String, String?>()
    /** The release group last played on each station, so episodes keep the same audio and quality. */
    private val lastGroup = HashMap<String, String>()
    /** Streams found ahead of time for the next episode, by station and episode. */
    private val ready = HashMap<String, Pair<Tune, Long>>()

    @dagger.hilt.EntryPoint
    @dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
    interface Deps {
        fun streams(): com.nuvio.tv.domain.repository.StreamRepository
    }

    fun isStation(c: LiveChannel) = c.url.startsWith(SCHEME)
    private fun idOf(c: LiveChannel) = c.url.removePrefix(SCHEME)

    fun init(context: Context) {
        if (prefs != null) return
        app = context.applicationContext
        val p = context.getSharedPreferences("thor_stations", Context.MODE_PRIVATE)
        prefs = p
        lastGroup.putAll(p.all.filterKeys { it.startsWith("group.") }.mapKeys { it.key.removePrefix("group.") }.mapValues { it.value.toString() })
        builtIn.forEach { d -> read(d)?.let { schedules[d.id] = it } }
        publish()
        scope.launch {
            for (d in builtIn) {
                val age = System.currentTimeMillis() - p.getLong("at.${d.id}", 0L)
                if (schedules[d.id] == null || age > 7 * 86_400_000L) runCatching { load(d) }.onFailure { Log.w(TAG, "Couldn't load ${d.name}: ${it.javaClass.simpleName}") }
            }
            publish()
            // Keep the listings rolling forward.
            while (true) { delay(15 * 60_000L); publish() }
        }
    }

    /** The episode list, from Cinemeta (the same metadata Nuvio's pages use), in broadcast order without specials. */
    private fun load(d: Def) {
        val body = http.newCall(Request.Builder().url("https://v3-cinemeta.strem.io/meta/series/${d.imdb}.json").build()).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
        val meta = JSONObject(body).optJSONObject("meta") ?: error("no meta")
        val minutes = Regex("""\d+""").find(meta.optString("runtime"))?.value?.toIntOrNull()?.takeIf { it in 5..180 } ?: d.fallbackMinutes
        val videos = meta.optJSONArray("videos") ?: JSONArray()
        val items = (0 until videos.length()).mapNotNull { i ->
            val v = videos.optJSONObject(i) ?: return@mapNotNull null
            val season = v.optInt("season", -1)
            val episode = v.optInt("episode", v.optInt("number", -1))
            if (season <= 0 || episode <= 0) return@mapNotNull null
            StationItem(v.optString("id").ifBlank { "${d.imdb}:$season:$episode" }, season, episode, v.optString("name").ifBlank { v.optString("title") }.ifBlank { "Episode $episode" }, minutes * 60_000L)
        }.distinctBy { it.season to it.episode }.sortedWith(compareBy({ it.season }, { it.episode }))
        if (items.isEmpty()) error("no episodes")
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("v", it.videoId).put("s", it.season).put("e", it.episode).put("t", it.title).put("d", it.durationMs)) }
        prefs?.edit()?.putString("items.${d.id}", a.toString())?.putString("poster.${d.id}", meta.optString("poster").ifBlank { null })
            ?.putString("logo.${d.id}", meta.optString("logo").ifBlank { null })?.putLong("at.${d.id}", System.currentTimeMillis())?.apply()
        schedules[d.id] = StationSchedule(items, EPOCH_MS)
        posters[d.id] = meta.optString("poster").ifBlank { null }
    }

    private fun read(d: Def): StationSchedule? = runCatching {
        val a = JSONArray(prefs?.getString("items.${d.id}", null) ?: return null)
        posters[d.id] = prefs?.getString("poster.${d.id}", null)
        val items = (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            StationItem(o.getString("v"), o.optInt("s"), o.optInt("e"), o.optString("t"), o.optLong("d"))
        }
        StationSchedule(items, EPOCH_MS).takeIf { items.isNotEmpty() }
    }.getOrNull()

    private fun channelOf(d: Def) = LiveChannel(
        key = "station:${d.id}", name = d.name, logo = prefs?.getString("logo.${d.id}", null), group = "Nuvio Stations",
        number = d.number, url = SCHEME + d.id, tvgId = null, headers = emptyMap(), playlist = "Nuvio",
    )

    private fun label(item: StationItem) = listOfNotNull(
        if (item.season != null && item.episode != null) "S${item.season} E${item.episode}" else null,
        item.title.takeIf { it.isNotBlank() && !it.startsWith("Episode ") },
    ).joinToString(" · ").ifBlank { null }

    /** Publishes the stations and their listings, from 2 hours ago to a day ahead. */
    private fun publish() {
        val now = LiveClock.now()
        val chans = ArrayList<LiveChannel>()
        val progs = HashMap<String, List<LiveProgram>>()
        for (d in builtIn) {
            val c = channelOf(d)
            chans += c
            val s = schedules[d.id] ?: continue
            progs[c.key] = s.between(now - 2 * 3_600_000L, now + 24 * 3_600_000L).map { slot ->
                LiveProgram(slot.startMs, slot.endMs, d.name.removeSuffix(" 24/7").let { if (d.id == "dbz247") "Dragon Ball Z" else it }, label(slot.item), d.blurb, "Animation")
            }
        }
        mutableChannels.value = chans
        mutablePrograms.value = progs
        LiveRepository.stationsChanged()
    }

    /** A station ready to play: the player route, the slot it's for, and where in the episode the clock says we are. */
    internal data class Tune(val route: String, val slot: StationSchedule.Slot, val stationId: String)

    /** What's on [c] right now, ready to play; null if no add-on has a stream for it. */
    internal suspend fun tune(c: LiveChannel, at: Long = LiveClock.now()): Tune? {
        val d = builtIn.firstOrNull { it.id == idOf(c) } ?: return null
        val s = schedules[d.id] ?: withContext(Dispatchers.IO) { runCatching { load(d) }; schedules[d.id] } ?: return null
        var slot = s.at(at) ?: return null
        // Near the end of an episode, start the next one instead of the last few seconds of this one.
        if (slot.endMs - at < 45_000L) slot = s.next(slot)
        // Try this episode, then the next few, so one missing episode never leaves the channel dark.
        repeat(4) {
            cached(d.id, slot)?.let { return it }
            resolve(d, c, slot)?.let { return it }
            slot = s.next(slot)
        }
        return null
    }

    /** Finds the next episode's stream ahead of time, so the change-over is quick. */
    internal fun prefetch(c: LiveChannel, after: StationSchedule.Slot) {
        val d = builtIn.firstOrNull { it.id == idOf(c) } ?: return
        val s = schedules[d.id] ?: return
        val next = s.next(after)
        if (cached(d.id, next) != null) return
        scope.launch { resolve(d, c, next)?.let { ready["${d.id}|${next.index}|${next.startMs}"] = it to System.currentTimeMillis() } }
    }

    /** The slot that follows [slot] on this channel's station. */
    internal fun after(c: LiveChannel, slot: StationSchedule.Slot): StationSchedule.Slot? = schedules[idOf(c)]?.next(slot)

    private fun cached(id: String, slot: StationSchedule.Slot): Tune? {
        val key = "$id|${slot.index}|${slot.startMs}"
        val (t, at) = ready[key] ?: return null
        return if (System.currentTimeMillis() - at < 20 * 60_000L) t else { ready.remove(key); null }
    }

    private suspend fun resolve(d: Def, c: LiveChannel, slot: StationSchedule.Slot): Tune? {
        val context = app ?: return null
        val repo = runCatching { dagger.hilt.android.EntryPointAccessors.fromApplication(context, Deps::class.java).streams() }.getOrNull() ?: return null
        val item = slot.item
        var found: List<Stream> = emptyList()
        // Take the add-ons' answers as they come; stop early once there's a good playable English dub.
        withTimeoutOrNull(14_000L) {
            repo.getStreamsFromAllAddons("series", item.videoId, item.season, item.episode, contentId = d.imdb).takeWhile { r ->
                if (r is NetworkResult.Success) found = r.data.flatMap { it.streams }
                val best = pickFrom(d, found)
                !(best != null && StationPicker.score(optionOf(best), lastGroup[d.id]) >= 30)
            }.collect {}
        }
        val stream = pickFrom(d, found) ?: run { Log.i(TAG, "${d.name}: no stream for ${item.videoId}"); return null }
        stream.behaviorHints?.bingeGroup?.let { g -> lastGroup[d.id] = g; prefs?.edit()?.putString("group.${d.id}", g)?.apply() }
        val url = stream.getStreamUrl() ?: stream.getEffectiveInfoHash()?.let { "torrent://$it" } ?: return null
        val route = Screen.Player.createRoute(
            streamUrl = url,
            title = c.title,
            streamName = stream.getDisplayNameOrNull(),
            headers = stream.behaviorHints?.proxyHeaders?.request?.takeIf { it.isNotEmpty() },
            contentName = if (d.id == "dbz247") "Dragon Ball Z" else d.name,
            poster = posters[d.id],
            logo = c.logo,
            season = item.season,
            episode = item.episode,
            episodeTitle = item.title,
            filename = stream.behaviorHints?.filename,
            videoSize = stream.behaviorHints?.videoSize,
            // The clock decides where to start, not saved progress; and a station never fills Continue Watching.
            startFromBeginning = true,
            addonName = stream.addonName,
            addonLogo = stream.addonLogo,
            infoHash = if (stream.getStreamUrl() == null) stream.getEffectiveInfoHash() else null,
            fileIdx = if (stream.getStreamUrl() == null) stream.getEffectiveFileIdx() else null,
        )
        return Tune(route, slot, d.id)
    }

    private fun optionOf(s: Stream): StationPicker.Option {
        val text = listOfNotNull(s.name, s.title, s.description, s.behaviorHints?.filename).joinToString(" ")
        val quality = if (s.qualityValue > 0) s.qualityValue else Regex("""(\d{3,4})p""").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: -1
        return StationPicker.Option(
            key = s.stableKey(), text = text,
            direct = s.getStreamUrl() != null && !s.isUsenet() && s.ytId == null && !s.isExternal(),
            torrent = s.isTorrent(),
            quality = quality, group = s.behaviorHints?.bingeGroup,
            cached = s.debridCacheStatus?.state == com.nuvio.tv.domain.model.StreamDebridCacheState.CACHED,
        )
    }

    private fun pickFrom(d: Def, streams: List<Stream>): Stream? {
        val options = streams.map { it to optionOf(it) }
        val best = StationPicker.pick(options.map { it.second }, lastGroup[d.id]) ?: return null
        return options.firstOrNull { it.second.key == best.key }?.first
    }
}
