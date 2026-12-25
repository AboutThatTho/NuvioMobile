package com.nuvio.tv.thor.live

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import android.util.Xml
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/** A playlist: an M3U link, or an Xtream Codes login. */
data class LivePlaylist(
    val id: String,
    val name: String,
    val url: String = "",
    val server: String = "",
    val username: String = "",
    val password: String = "",
    val userAgent: String = "",
    val streamFormat: String = "ts",
    val enabled: Boolean = true,
) {
    val isXtream: Boolean get() = server.isNotBlank() && username.isNotBlank()

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("url", url).put("server", server)
        .put("username", username).put("password", password).put("userAgent", userAgent).put("streamFormat", streamFormat).put("enabled", enabled)

    companion object {
        fun fromJson(j: JSONObject) = LivePlaylist(
            id = j.optString("id").ifBlank { System.nanoTime().toString(36) },
            name = j.optString("name").ifBlank { "Playlist" },
            url = j.optString("url"),
            server = j.optString("server").trimEnd('/'),
            username = j.optString("username"),
            password = j.optString("password"),
            userAgent = j.optString("userAgent"),
            streamFormat = j.optString("streamFormat").ifBlank { "ts" }.let { if (it == "auto") "ts" else it },
            enabled = j.optBoolean("enabled", true),
        )
    }
}

data class LiveChannel(
    val key: String,
    val name: String,
    val logo: String?,
    val group: String,
    val number: Int,
    val url: String,
    val tvgId: String?,
    val headers: Map<String, String>,
    val playlist: String,
)

data class LiveProgram(val startMs: Long, val endMs: Long, val title: String, val subtitle: String?, val description: String?, val category: String?)

/** The channel's name as people read it ("Sky News Australia"), and its country tag if it had one ("AU"). */
val LiveChannel.title: String get() = LiveNames.split(name).first
val LiveChannel.region: String? get() = LiveNames.split(name).second

/** The clock Live TV reads: the real one, or a fixed instant for screenshots and tests. */
object LiveClock {
    @Volatile var fixed: Long? = null
    fun now(): Long = fixed ?: System.currentTimeMillis()
}

/** Live TV: your playlists and guides, their channels, and what's on. Kept here and refreshed in the background. */
object LiveRepository {
    private const val TAG = "ThorLive"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).followRedirects(true).build()
    }
    private var prefs: SharedPreferences? = null
    private var dir: File? = null

    data class Setup(val playlists: List<LivePlaylist> = emptyList(), val epgUrls: List<String> = emptyList(), val favorites: Set<String> = emptySet())

    private val mutableSetup = MutableStateFlow(Setup())
    val setup: StateFlow<Setup> = mutableSetup.asStateFlow()
    /** The playlists' channels; [channels] adds Nuvio's own 24/7 stations in front of them. */
    private val mutableChannels = MutableStateFlow<List<LiveChannel>>(emptyList())
    private val shownChannels = MutableStateFlow<List<LiveChannel>>(emptyList())
    val channels: StateFlow<List<LiveChannel>> = shownChannels.asStateFlow()
    /** Guide listings by channel key, for roughly the last 2 hours to the next day. */
    private val mutablePrograms = MutableStateFlow<Map<String, List<LiveProgram>>>(emptyMap())
    private val shownPrograms = MutableStateFlow<Map<String, List<LiveProgram>>>(emptyMap())
    val programs: StateFlow<Map<String, List<LiveProgram>>> = shownPrograms.asStateFlow()

    /** Shows the playlists' channels and listings together with the stations'. */
    @Synchronized private fun publish() {
        shownChannels.value = Stations.channels.value + mutableChannels.value
        shownPrograms.value = mutablePrograms.value + Stations.programs.value
    }

    internal fun stationsChanged() = publish()
    val status = MutableStateFlow("")
    val loading = MutableStateFlow(false)
    /** When the listings shown were loaded (0 = never); [guideFailed] when the last refresh couldn't replace them. */
    val guideUpdatedAt = MutableStateFlow(0L)
    val guideFailed = MutableStateFlow(false)
    /** Why the guide is empty, in words, or null when it has listings. */
    val guideNote = MutableStateFlow<String?>(null)
    /** The last playlist refresh failed for every playlist (the channels shown, if any, are the saved ones). */
    val channelsFailed = MutableStateFlow(false)
    private val mutableRecent = MutableStateFlow<List<String>>(emptyList())
    val recent: StateFlow<List<String>> = mutableRecent.asStateFlow()
    private var refreshJob: Job? = null

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.getSharedPreferences("thor_live", Context.MODE_PRIVATE)
        prefs = p
        dir = File(context.filesDir, "thor_live").apply { mkdirs() }
        mutableSetup.value = readSetup(p)
        mutableRecent.value = p.getString("recent", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        guideUpdatedAt.value = p.getLong("guideAt", 0L)
        LiveReminders.init(context)
        Stations.init(context)
        scope.launch {
            loadCache()
            val age = System.currentTimeMillis() - p.getLong("refreshed", 0L)
            if (mutableSetup.value.playlists.isNotEmpty() && (mutableChannels.value.isEmpty() || age > 12 * 3_600_000L)) refresh()
            else if (age > 3 * 3_600_000L) refreshGuide()
        }
    }

    private fun readSetup(p: SharedPreferences): Setup {
        val j = runCatching { JSONObject(p.getString("setup", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val playlists = j.optJSONArray("playlists")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(LivePlaylist::fromJson) } }.orEmpty()
        val epg = j.optJSONArray("epg")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
        val fav = j.optJSONArray("favorites")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }.orEmpty()
        return Setup(playlists, epg, fav)
    }

    private fun saveSetup(s: Setup) {
        mutableSetup.value = s
        val j = JSONObject()
            .put("playlists", JSONArray(s.playlists.map { it.toJson() }))
            .put("epg", JSONArray(s.epgUrls))
            .put("favorites", JSONArray(s.favorites.toList()))
        prefs?.edit()?.putString("setup", j.toString())?.apply()
    }

    fun addPlaylist(p: LivePlaylist) {
        saveSetup(mutableSetup.value.let { it.copy(playlists = it.playlists.filterNot { x -> x.id == p.id } + p) })
        refresh()
    }

    fun removePlaylist(id: String) {
        saveSetup(mutableSetup.value.let { it.copy(playlists = it.playlists.filterNot { x -> x.id == id }) })
        refresh()
    }

    fun addEpg(url: String) {
        if (url.isBlank()) return
        saveSetup(mutableSetup.value.let { it.copy(epgUrls = (it.epgUrls + url.trim()).distinct()) })
        refreshGuide()
    }

    fun removeEpg(url: String) {
        saveSetup(mutableSetup.value.let { it.copy(epgUrls = it.epgUrls - url) })
        refreshGuide()
    }

    /** A whole setup (from the Thor, or the phone): playlists, guides and favourite channel names. */
    fun importSetup(json: JSONObject) {
        val playlists = json.optJSONArray("playlists")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(LivePlaylist::fromJson) } }.orEmpty()
        val epg = json.optJSONArray("epg")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
        val favNames = json.optJSONArray("favorites")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        val current = mutableSetup.value
        saveSetup(
            current.copy(
                playlists = (current.playlists.filterNot { c -> playlists.any { it.id == c.id } } + playlists),
                epgUrls = (current.epgUrls + epg).distinct(),
                favorites = current.favorites + favNames.map { "name:" + it.lowercase() },
            ),
        )
        refresh()
    }

    fun isFavorite(c: LiveChannel): Boolean {
        val f = mutableSetup.value.favorites
        return c.key in f || ("name:" + c.name.lowercase()) in f
    }

    fun toggleFavorite(c: LiveChannel) {
        val s = mutableSetup.value
        val on = isFavorite(c)
        saveSetup(s.copy(favorites = if (on) s.favorites - c.key - ("name:" + c.name.lowercase()) else s.favorites + c.key))
    }

    fun played(c: LiveChannel) {
        val list = (listOf(c.key) + mutableRecent.value.filter { it != c.key }).take(20)
        mutableRecent.value = list
        prefs?.edit()?.putString("recent", list.joinToString("\n"))?.putString("last", c.key)?.apply()
    }

    fun lastChannelKey(): String? = prefs?.getString("last", null) ?: previewLast

    /** The end of the last listing loaded: the guide's real horizon. */
    fun guideHorizon(): Long? = shownPrograms.value.values.maxOfOrNull { list -> list.maxOfOrNull { it.endMs } ?: 0L }?.takeIf { it > 0L }

    /** The next showing of the same programme (same title, and episode when known) after [after], on any channel. */
    fun nextAiring(title: String, subtitle: String?, after: Long): Pair<LiveChannel, LiveProgram>? {
        val byKey = shownChannels.value.associateBy { it.key }
        return shownPrograms.value.asSequence()
            .flatMap { (k, list) -> list.asSequence().map { k to it } }
            .filter { (_, p) -> p.startMs > after && p.title.equals(title, ignoreCase = true) && (subtitle.isNullOrBlank() || p.subtitle.equals(subtitle, ignoreCase = true)) }
            .mapNotNull { (k, p) -> byKey[k]?.let { it to p } }
            .minByOrNull { it.second.startMs }
    }

    private var previewLast: String? = null

    /** For screenshots: these channels and listings, no network, nothing saved. */
    fun previewWith(channels: List<LiveChannel>, programs: Map<String, List<LiveProgram>>, favorites: Set<String> = emptySet(), recent: List<String> = emptyList(), last: String? = null, playlists: Int = 1) {
        mutableChannels.value = channels
        mutablePrograms.value = programs
        publish()
        mutableSetup.value = Setup(playlists = List(playlists) { LivePlaylist("preview$it", "Preview") }, favorites = favorites)
        mutableRecent.value = recent
        previewLast = last
        guideUpdatedAt.value = LiveClock.now() - 600_000L
        status.value = "${channels.size} channels"
    }

    fun nowNext(c: LiveChannel, now: Long = LiveClock.now()): Pair<LiveProgram?, LiveProgram?> {
        val list = shownPrograms.value[c.key] ?: return null to null
        val i = list.indexOfFirst { now in it.startMs until it.endMs }
        return if (i >= 0) list[i] to list.getOrNull(i + 1) else null to list.firstOrNull { it.startMs > now }
    }

    // ---------------------------------------------------------------- loading

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            loading.value = true
            try {
                val all = ArrayList<LiveChannel>()
                var failures = 0
                for (p in mutableSetup.value.playlists.filter { it.enabled }) {
                    status.value = "Loading ${p.name}…"
                    runCatching { if (p.isXtream) loadXtream(p) else loadM3u(p) }
                        .onSuccess { all += it }
                        .onFailure { failures++; status.value = "${p.name}: couldn't load (${it.javaClass.simpleName})"; Log.w(TAG, "Playlist ${p.name} failed: ${it.javaClass.simpleName}") }
                }
                channelsFailed.value = all.isEmpty() && failures > 0
                if (all.isNotEmpty() || mutableSetup.value.playlists.isEmpty()) {
                    mutableChannels.value = all
                    publish()
                    saveChannels(all)
                    prefs?.edit()?.putLong("refreshed", System.currentTimeMillis())?.apply()
                }
                status.value = "${all.size} channels"
                loadGuide()
            } finally {
                loading.value = false
            }
        }
    }

    fun refreshGuide() {
        scope.launch { loading.value = true; try { loadGuide() } finally { loading.value = false } }
    }

    private fun open(url: String, userAgent: String = ""): InputStream {
        val request = Request.Builder().url(url)
            .header("User-Agent", userAgent.ifBlank { "Mozilla/5.0 (Linux; Android 11; SHIELD Android TV) NuvioTVThor" })
            .build()
        val response = http.newCall(request).execute()
        if (!response.isSuccessful) { response.close(); error("HTTP ${response.code}") }
        val body = BufferedInputStream(response.body!!.byteStream())
        body.mark(4)
        val b1 = body.read(); val b2 = body.read()
        body.reset()
        return if (b1 == 0x1f && b2 == 0x8b) GZIPInputStream(body) else body
    }

    private fun loadM3u(p: LivePlaylist): List<LiveChannel> {
        val out = ArrayList<LiveChannel>()
        val headers = if (p.userAgent.isNotBlank()) mapOf("User-Agent" to p.userAgent) else emptyMap()
        var epgFromHeader: String? = null
        open(p.url, p.userAgent).bufferedReader().useLines { lines ->
            var info: String? = null
            var extraUa: String? = null
            var group: String? = null
            for (raw in lines) {
                val line = raw.trim()
                when {
                    line.startsWith("#EXTM3U") -> epgFromHeader = attr(line, "url-tvg") ?: attr(line, "x-tvg-url")
                    line.startsWith("#EXTINF") -> { info = line; extraUa = null; group = null }
                    line.startsWith("#EXTVLCOPT:http-user-agent=") -> extraUa = line.substringAfter('=')
                    line.startsWith("#EXTGRP:") -> group = line.substringAfter(':')
                    line.isNotEmpty() && !line.startsWith("#") && info != null -> {
                        val i = info!!
                        val name = i.substringAfterLast(",").trim().ifBlank { attr(i, "tvg-name") ?: "Channel" }
                        val h = extraUa?.let { headers + ("User-Agent" to it) } ?: headers
                        out += LiveChannel(
                            key = p.id + ":" + (attr(i, "tvg-id")?.takeIf { it.isNotBlank() }?.let { "$it|$name" } ?: line),
                            name = name,
                            logo = attr(i, "tvg-logo")?.takeIf { it.startsWith("http") },
                            group = attr(i, "group-title")?.takeIf { it.isNotBlank() } ?: group ?: "Other",
                            number = attr(i, "tvg-chno")?.toIntOrNull() ?: (out.size + 1),
                            url = line,
                            tvgId = attr(i, "tvg-id")?.takeIf { it.isNotBlank() },
                            headers = h,
                            playlist = p.name,
                        )
                        info = null
                    }
                }
            }
        }
        epgFromHeader?.split(',')?.map { it.trim() }?.filter { it.startsWith("http") }?.let { urls ->
            embeddedEpg[p.id] = urls
        }
        return out
    }

    private val embeddedEpg = HashMap<String, List<String>>()

    private fun attr(line: String, name: String): String? {
        val i = line.indexOf("$name=\"")
        if (i < 0) return null
        val start = i + name.length + 2
        val end = line.indexOf('"', start)
        return if (end > start) line.substring(start, end) else ""
    }

    private fun loadXtream(p: LivePlaylist): List<LiveChannel> {
        val base = p.server.let { if (it.startsWith("http")) it else "http://$it" }.trimEnd('/')
        fun api(action: String) = "$base/player_api.php?username=${enc(p.username)}&password=${enc(p.password)}&action=$action"
        val categories = JSONArray(open(api("get_live_categories"), p.userAgent).bufferedReader().readText())
        val names = (0 until categories.length()).associate { categories.getJSONObject(it).optString("category_id") to categories.getJSONObject(it).optString("category_name") }
        val streams = JSONArray(open(api("get_live_streams"), p.userAgent).bufferedReader().readText())
        val headers = if (p.userAgent.isNotBlank()) mapOf("User-Agent" to p.userAgent) else emptyMap()
        val ext = if (p.streamFormat == "m3u8") "m3u8" else "ts"
        embeddedEpg[p.id] = listOf("$base/xmltv.php?username=${enc(p.username)}&password=${enc(p.password)}")
        return (0 until streams.length()).map { i ->
            val s = streams.getJSONObject(i)
            val id = s.optString("stream_id")
            LiveChannel(
                key = p.id + ":" + id,
                name = s.optString("name").trim(),
                logo = s.optString("stream_icon").takeIf { it.startsWith("http") },
                group = names[s.optString("category_id")] ?: "Other",
                number = s.optInt("num", i + 1),
                url = "$base/live/${enc(p.username)}/${enc(p.password)}/$id.$ext",
                tvgId = s.optString("epg_channel_id").takeIf { it.isNotBlank() && it != "null" },
                headers = headers,
                playlist = p.name,
            )
        }
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    /** Reads every guide, keeping only this playlist's channels and the hours that matter (2 h back to 24 h ahead). */
    private fun loadGuide() {
        val channels = mutableChannels.value
        if (channels.isEmpty()) return
        val byTvg = HashMap<String, MutableList<String>>()
        val byName = HashMap<String, MutableList<String>>()
        channels.forEach { c ->
            c.tvgId?.lowercase()?.let { byTvg.getOrPut(it) { ArrayList() } += c.key }
            byName.getOrPut(norm(c.name)) { ArrayList() } += c.key
        }
        val urls = (mutableSetup.value.epgUrls + embeddedEpg.values.flatten()).distinct()
        if (urls.isEmpty()) {
            if (mutablePrograms.value.isEmpty()) guideNote.value = "Your playlist doesn't come with a TV guide. Add a guide (XMLTV) link in Setup and the listings appear here."
            return
        }
        val now = System.currentTimeMillis()
        val from = now - 2 * 3_600_000L
        val to = now + 24 * 3_600_000L
        val result = HashMap<String, MutableList<LiveProgram>>()
        var guideErrors = 0
        for (url in urls) {
            status.value = "Loading the guide…"
            runCatching {
                open(url).use { input ->
                    val parser = Xml.newPullParser()
                    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                    parser.setInput(input, null)
                    val names = HashMap<String, String>()
                    var event = parser.eventType
                    var currentId: String? = null
                    var start = 0L; var stop = 0L
                    var title: String? = null; var sub: String? = null; var desc: String? = null; var cat: String? = null
                    var inChannel: String? = null
                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.START_TAG) {
                            when (parser.name) {
                                "channel" -> inChannel = parser.getAttributeValue(null, "id")
                                "display-name" -> if (inChannel != null) { val n = parser.nextText(); if (n.isNotBlank()) names.putIfAbsent(inChannel!!, n) }
                                "programme" -> {
                                    currentId = parser.getAttributeValue(null, "channel")
                                    start = time(parser.getAttributeValue(null, "start"))
                                    stop = time(parser.getAttributeValue(null, "stop"))
                                    title = null; sub = null; desc = null; cat = null
                                    if (stop < from || start > to) currentId = null
                                }
                                "title" -> if (currentId != null) title = parser.nextText()
                                "sub-title" -> if (currentId != null) sub = parser.nextText()
                                "desc" -> if (currentId != null) desc = parser.nextText().take(400)
                                "category" -> if (currentId != null && cat == null) cat = parser.nextText()
                            }
                        } else if (event == XmlPullParser.END_TAG) {
                            if (parser.name == "channel") inChannel = null
                            if (parser.name == "programme" && currentId != null && title != null) {
                                val id = currentId!!
                                val keys = byTvg[id.lowercase()] ?: names[id]?.let { byName[norm(it)] } ?: byName[norm(id)]
                                keys?.forEach { k -> result.getOrPut(k) { ArrayList() } += LiveProgram(start, stop, title!!, sub, desc, cat) }
                                currentId = null
                            }
                        }
                        event = parser.next()
                    }
                }
            }.onFailure { guideErrors++; Log.w(TAG, "A guide failed to load: ${it.javaClass.simpleName}") }
        }
        val sorted = result.mapValues { (_, list) -> list.sortedBy { it.startMs }.distinctBy { it.startMs } }
        guideNote.value = when {
            sorted.isNotEmpty() -> null
            guideErrors == urls.size -> "The TV guide couldn't be downloaded. It may be too large or the provider may be down; Nuvio will try again."
            else -> "The TV guide loaded, but none of its listings match these channels. A guide made for this provider (or these countries) will fill it in."
        }
        if (sorted.isNotEmpty()) {
            mutablePrograms.value = sorted
            publish()
            saveGuide(sorted)
            guideUpdatedAt.value = System.currentTimeMillis()
            prefs?.edit()?.putLong("guideAt", guideUpdatedAt.value)?.apply()
            guideFailed.value = false
            LiveReminders.reconcile()
        } else if (guideErrors > 0) {
            guideFailed.value = true // keep the listings we had, and say how old they are
        }
        status.value = "${channels.size} channels · guide for ${sorted.size}"
    }

    private val xmltvTime = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
    }
    private val xmltvTimeNoZone = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
    }

    private fun time(s: String?): Long {
        if (s.isNullOrBlank()) return 0L
        val t = s.trim()
        return runCatching { if (t.length > 14) xmltvTime.get()!!.parse(t)!!.time else xmltvTimeNoZone.get()!!.parse(t.take(14))!!.time }.getOrDefault(0L)
    }

    fun norm(name: String): String = name.lowercase()
        .replace(Regex("""^[a-z]{2,3}\s*[:|\-]\s*"""), "")
        .replace(Regex("""\b(hd|fhd|uhd|4k|sd|hevc|h265|backup|\(.*?\)|\[.*?\])\b"""), "")
        .replace(Regex("[^a-z0-9]"), "")

    // ---------------------------------------------------------------- cache

    private fun saveChannels(list: List<LiveChannel>) {
        val a = JSONArray()
        list.forEach { c ->
            a.put(JSONObject().put("k", c.key).put("n", c.name).put("l", c.logo ?: "").put("g", c.group).put("#", c.number).put("u", c.url)
                .put("t", c.tvgId ?: "").put("p", c.playlist).put("h", JSONObject(c.headers)))
        }
        runCatching { File(dir, "channels.json").writeText(a.toString()) }
    }

    private fun saveGuide(map: Map<String, List<LiveProgram>>) {
        val o = JSONObject()
        map.forEach { (k, list) ->
            o.put(k, JSONArray().apply { list.forEach { p -> put(JSONArray().put(p.startMs).put(p.endMs).put(p.title).put(p.subtitle ?: "").put(p.description ?: "").put(p.category ?: "")) } })
        }
        runCatching { File(dir, "guide.json").writeText(o.toString()) }
    }

    private fun loadCache() {
        runCatching {
            val a = JSONArray(File(dir, "channels.json").readText())
            mutableChannels.value = (0 until a.length()).map { i ->
                val c = a.getJSONObject(i)
                val h = c.optJSONObject("h")
                LiveChannel(
                    key = c.getString("k"), name = c.optString("n"), logo = c.optString("l").ifBlank { null }, group = c.optString("g"),
                    number = c.optInt("#"), url = c.optString("u"), tvgId = c.optString("t").ifBlank { null },
                    headers = h?.keys()?.asSequence()?.associateWith { h.optString(it) }.orEmpty(), playlist = c.optString("p"),
                )
            }
        }
        runCatching {
            val o = JSONObject(File(dir, "guide.json").readText())
            val now = System.currentTimeMillis()
            mutablePrograms.value = o.keys().asSequence().associateWith { k ->
                val a = o.getJSONArray(k)
                (0 until a.length()).map { i ->
                    val p = a.getJSONArray(i)
                    LiveProgram(p.getLong(0), p.getLong(1), p.getString(2), p.optString(3).ifBlank { null }, p.optString(4).ifBlank { null }, p.optString(5).ifBlank { null })
                }.filter { it.endMs > now - 2 * 3_600_000L }
            }
        }
        status.value = if (mutableChannels.value.isEmpty()) "" else "${mutableChannels.value.size} channels"
        publish()
    }
}
