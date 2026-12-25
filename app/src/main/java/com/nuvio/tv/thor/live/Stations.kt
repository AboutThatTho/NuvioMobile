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
    /** Bumped when the stored lineups change shape, so they're rebuilt. */
    private const val LINEUP_VERSION = 2
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build() }
    private var prefs: SharedPreferences? = null
    private var app: Context? = null

    /** A show or film a station plays: found on Cinemeta by its IMDb id, or by title and year. */
    data class Pick(val title: String, val year: Int? = null, val imdb: String? = null)

    enum class Kind { SERIES, BLOCK, MOVIES }

    /** A station: what it plays, how it lines it up, and how it's billed. */
    data class Def(
        val id: String,
        val name: String,
        val number: Int,
        val kind: Kind,
        val picks: List<Pick>,
        val blurb: String,
        val category: String,
        val group: String = "Nuvio Stations",
        val shuffle: Boolean = false,
        val fallbackMinutes: Int = 24,
    )

    private fun series(id: String, name: String, number: Int, pick: Pick, blurb: String, category: String = "Animation", minutes: Int = 24) =
        Def(id, name, number, Kind.SERIES, listOf(pick), blurb, category, fallbackMinutes = minutes)

    /** The stations built in so far. */
    val builtIn = listOf(
        series("dbz247", "DBZ 24/7", 900, Pick("Dragon Ball Z", 1989, "tt0214341"), "Dragon Ball Z from the first episode, around the clock"),
        Def(
            "toonami", "Toonami", 901, Kind.BLOCK,
            listOf(
                Pick("Dragon Ball Z", 1989, "tt0214341"), Pick("Sailor Moon", 1992), Pick("Mobile Suit Gundam Wing", 1995),
                Pick("Outlaw Star", 1998), Pick("Cowboy Bebop", 1998), Pick("Yu Yu Hakusho", 1992), Pick("Rurouni Kenshin", 1996),
                Pick("The Big O", 1999), Pick("Tenchi Universe", 1995), Pick("Zoids: Chaotic Century", 1999), Pick("Dragon Ball GT", 1996),
                Pick("Inuyasha", 2000), Pick("Naruto", 2002), Pick("Fullmetal Alchemist", 2003), Pick("Bleach", 2004),
            ),
            "The classic Toonami lineup, show after show", "Animation",
        ),
        series("dbgt", "Dragon Ball GT 24/7", 902, Pick("Dragon Ball GT", 1996), "Dragon Ball GT from the start, around the clock"),
        series("daima", "Dragon Ball Daima 24/7", 903, Pick("Dragon Ball Daima", 2024), "Dragon Ball Daima, all of it, on a loop"),
        series("dbsuper", "Dragon Ball Super 24/7", 904, Pick("Dragon Ball Super", 2015), "Dragon Ball Super from the first episode"),
        Def(
            "dbmovies", "Dragon Ball Movies", 905, Kind.MOVIES,
            listOf(
                Pick("Dragon Ball: Curse of the Blood Rubies", 1986), Pick("Dragon Ball: Sleeping Princess in Devil's Castle", 1987),
                Pick("Dragon Ball: Mystical Adventure", 1988), Pick("Dragon Ball Z: Dead Zone", 1989), Pick("Dragon Ball Z: The World's Strongest", 1990),
                Pick("Dragon Ball Z: The Tree of Might", 1990), Pick("Dragon Ball Z: Bardock - The Father of Goku", 1990), Pick("Dragon Ball Z: Lord Slug", 1991),
                Pick("Dragon Ball Z: Cooler's Revenge", 1991), Pick("Dragon Ball Z: The Return of Cooler", 1992), Pick("Dragon Ball Z: Super Android 13!", 1992),
                Pick("Dragon Ball Z: Broly - The Legendary Super Saiyan", 1993), Pick("Dragon Ball Z: The History of Trunks", 1993), Pick("Dragon Ball Z: Bojack Unbound", 1993),
                Pick("Dragon Ball Z: Broly - Second Coming", 1994), Pick("Dragon Ball Z: Bio-Broly", 1994), Pick("Dragon Ball Z: Fusion Reborn", 1995),
                Pick("Dragon Ball Z: Wrath of the Dragon", 1995), Pick("Dragon Ball: The Path to Power", 1996), Pick("Dragon Ball Z: Battle of Gods", 2013),
                Pick("Dragon Ball Z: Resurrection 'F'", 2015), Pick("Dragon Ball Super: Broly", 2018), Pick("Dragon Ball Super: Super Hero", 2022),
            ),
            "Every Dragon Ball film, in order", "Movies", fallbackMinutes = 50,
        ),
        series("mha", "My Hero Academia 24/7", 910, Pick("My Hero Academia", 2016, "tt5626028"), "My Hero Academia from the first episode"),
        series("demonslayer", "Demon Slayer 24/7", 911, Pick("Demon Slayer: Kimetsu no Yaiba", 2019, "tt9335498"), "Demon Slayer from the first episode"),
        Def(
            "ghibli", "Studio Ghibli", 920, Kind.MOVIES,
            listOf(
                Pick("Nausicaä of the Valley of the Wind", 1984), Pick("Castle in the Sky", 1986), Pick("My Neighbor Totoro", 1988), Pick("Grave of the Fireflies", 1988),
                Pick("Kiki's Delivery Service", 1989), Pick("Only Yesterday", 1991), Pick("Porco Rosso", 1992), Pick("Ocean Waves", 1993), Pick("Pom Poko", 1994),
                Pick("Whisper of the Heart", 1995), Pick("Princess Mononoke", 1997), Pick("My Neighbors the Yamadas", 1999), Pick("Spirited Away", 2001),
                Pick("The Cat Returns", 2002), Pick("Howl's Moving Castle", 2004), Pick("Tales from Earthsea", 2006), Pick("Ponyo", 2008),
                Pick("The Secret World of Arrietty", 2010), Pick("From Up on Poppy Hill", 2011), Pick("The Wind Rises", 2013),
                Pick("The Tale of the Princess Kaguya", 2013), Pick("When Marnie Was There", 2014), Pick("Earwig and the Witch", 2020), Pick("The Boy and the Heron", 2023),
            ),
            "Every Studio Ghibli film", "Movies", shuffle = true, fallbackMinutes = 110,
        ),
        Def(
            "marvel", "Marvel Movies", 930, Kind.MOVIES,
            listOf(
                Pick("Iron Man", 2008), Pick("The Incredible Hulk", 2008), Pick("Iron Man 2", 2010), Pick("Thor", 2011), Pick("Captain America: The First Avenger", 2011),
                Pick("The Avengers", 2012), Pick("Iron Man 3", 2013), Pick("Thor: The Dark World", 2013), Pick("Captain America: The Winter Soldier", 2014),
                Pick("Guardians of the Galaxy", 2014), Pick("Avengers: Age of Ultron", 2015), Pick("Ant-Man", 2015), Pick("Captain America: Civil War", 2016),
                Pick("Doctor Strange", 2016), Pick("Guardians of the Galaxy Vol. 2", 2017), Pick("Spider-Man: Homecoming", 2017), Pick("Thor: Ragnarok", 2017),
                Pick("Black Panther", 2018), Pick("Avengers: Infinity War", 2018), Pick("Ant-Man and the Wasp", 2018), Pick("Captain Marvel", 2019),
                Pick("Avengers: Endgame", 2019), Pick("Spider-Man: Far From Home", 2019), Pick("Black Widow", 2021), Pick("Shang-Chi and the Legend of the Ten Rings", 2021),
                Pick("Eternals", 2021), Pick("Spider-Man: No Way Home", 2021), Pick("Doctor Strange in the Multiverse of Madness", 2022), Pick("Thor: Love and Thunder", 2022),
                Pick("Black Panther: Wakanda Forever", 2022), Pick("Ant-Man and the Wasp: Quantumania", 2023), Pick("Guardians of the Galaxy Vol. 3", 2023),
                Pick("The Marvels", 2023), Pick("Deadpool & Wolverine", 2024), Pick("Captain America: Brave New World", 2025), Pick("Thunderbolts*", 2025),
                Pick("The Fantastic Four: First Steps", 2025),
            ),
            "The Marvel Cinematic Universe in release order", "Movies", fallbackMinutes = 130,
        ),
        series("lucy", "I Love Lucy", 940, Pick("I Love Lucy", 1951, "tt0043208"), "I Love Lucy from the first episode", "Comedy", 25),
        series("twilightzone", "The Twilight Zone", 941, Pick("The Twilight Zone", 1959), "The original Twilight Zone, every episode", "Drama", 25),
        series("unsolved", "Unsolved Mysteries", 950, Pick("Unsolved Mysteries", 1987), "Robert Stack's Unsolved Mysteries, case after case", "Documentary", 45),
        Def(
            "kungfu", "Kung Fu Cinema", 960, Kind.MOVIES,
            listOf(
                Pick("Come Drink with Me", 1966), Pick("The One-Armed Swordsman", 1967), Pick("Fist of Fury", 1972), Pick("The Way of the Dragon", 1972),
                Pick("Enter the Dragon", 1973), Pick("The 36th Chamber of Shaolin", 1978), Pick("Five Deadly Venoms", 1978), Pick("Drunken Master", 1978),
                Pick("Snake in the Eagle's Shadow", 1978), Pick("Project A", 1983), Pick("Police Story", 1985), Pick("Once Upon a Time in China", 1991),
                Pick("Iron Monkey", 1993), Pick("Fist of Legend", 1994), Pick("The Legend of Drunken Master", 1994), Pick("Crouching Tiger, Hidden Dragon", 2000),
                Pick("Hero", 2002), Pick("Kung Fu Hustle", 2004), Pick("Ip Man", 2008), Pick("The Raid", 2011),
            ),
            "Shaw Brothers, Bruce Lee, Jackie Chan and more", "Movies", shuffle = true, fallbackMinutes = 100,
        ),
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
                if (schedules[d.id] == null || age > 7 * 86_400_000L || p.getInt("v.${d.id}", 0) < LINEUP_VERSION) {
                    runCatching { load(d); p.edit().putInt("v.${d.id}", LINEUP_VERSION).apply(); publish() }
                        .onFailure { Log.w(TAG, "Couldn't load ${d.name}: ${it.javaClass.simpleName}") }
                }
            }
            publish()
            // Keep the listings rolling forward.
            while (true) { delay(15 * 60_000L); publish() }
        }
    }

    private fun get(url: String): JSONObject = http.newCall(Request.Builder().url(url).header("User-Agent", "NuvioTVThor/1.0").build()).execute().use { r ->
        if (!r.isSuccessful) error("HTTP ${r.code}")
        JSONObject(r.body?.string().orEmpty())
    }

    private fun norm(t: String) = t.lowercase().replace("&", "and").filter { it.isLetterOrDigit() }

    /** The IMDb id for a pick: given, remembered, or found on Cinemeta by title and year. */
    private fun idFor(pick: Pick, type: String): String? {
        pick.imdb?.let { return it }
        val key = "id.$type.${norm(pick.title)}.${pick.year}"
        prefs?.getString(key, null)?.let { return it }
        val q = java.net.URLEncoder.encode(pick.title, "UTF-8").replace("+", "%20")
        val metas = runCatching { get("https://v3-cinemeta.strem.io/catalog/$type/top/search=$q.json").optJSONArray("metas") }.getOrNull() ?: return null
        val list = (0 until metas.length()).mapNotNull { metas.optJSONObject(it) }
        fun yearOf(o: JSONObject) = Regex("""\d{4}""").find(o.optString("releaseInfo").ifBlank { o.optString("year") })?.value?.toIntOrNull()
        fun yearOk(o: JSONObject) = pick.year == null || yearOf(o)?.let { kotlin.math.abs(it - pick.year) <= 1 } == true
        val want = norm(pick.title)
        val best = list.firstOrNull { norm(it.optString("name")) == want && yearOk(it) }
            ?: list.firstOrNull { norm(it.optString("name")) == want }
            ?: list.firstOrNull { yearOk(it) && (norm(it.optString("name")).contains(want) || want.contains(norm(it.optString("name")))) }
        val id = best?.optString("id")?.takeIf { it.startsWith("tt") } ?: return null
        prefs?.edit()?.putString(key, id)?.apply()
        return id
    }

    /** A show's episodes from Cinemeta (the metadata Nuvio's pages use), in broadcast order without specials. */
    private fun episodes(pick: Pick, fallbackMinutes: Int): List<StationItem> {
        val id = idFor(pick, "series") ?: return emptyList()
        val meta = get("https://v3-cinemeta.strem.io/meta/series/$id.json").optJSONObject("meta") ?: return emptyList()
        val minutes = Regex("""\d+""").find(meta.optString("runtime"))?.value?.toIntOrNull()?.takeIf { it in 5..180 } ?: fallbackMinutes
        val show = meta.optString("name").ifBlank { pick.title }
        logos[id] = meta.optString("logo").ifBlank { null }
        val videos = meta.optJSONArray("videos") ?: JSONArray()
        return (0 until videos.length()).mapNotNull { i ->
            val v = videos.optJSONObject(i) ?: return@mapNotNull null
            val season = v.optInt("season", -1)
            val episode = v.optInt("episode", v.optInt("number", -1))
            if (season <= 0 || episode <= 0) return@mapNotNull null
            StationItem(
                v.optString("id").ifBlank { "$id:$season:$episode" }, season, episode,
                v.optString("name").ifBlank { v.optString("title") }.ifBlank { "Episode $episode" }, minutes * 60_000L,
                show = show, contentId = id, type = "series",
            )
        }.distinctBy { it.season to it.episode }.sortedWith(compareBy({ it.season }, { it.episode }))
    }

    /** A film from Cinemeta, with its own running time. */
    private fun movie(pick: Pick, fallbackMinutes: Int): StationItem? {
        val id = idFor(pick, "movie") ?: return null
        val meta = runCatching { get("https://v3-cinemeta.strem.io/meta/movie/$id.json").optJSONObject("meta") }.getOrNull()
        val minutes = meta?.optString("runtime")?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() }?.takeIf { it in 30..300 } ?: fallbackMinutes
        val name = meta?.optString("name")?.ifBlank { null } ?: pick.title
        logos[id] = meta?.optString("logo")?.ifBlank { null }
        return StationItem(id, null, null, name, minutes * 60_000L, show = name, contentId = id, type = "movie", year = pick.year)
    }

    private val logos = HashMap<String, String?>()

    /** Builds a station's lineup from Cinemeta and keeps it for a week. */
    private fun load(d: Def) {
        val items: List<StationItem> = when (d.kind) {
            Kind.SERIES -> episodes(d.picks.first(), d.fallbackMinutes)
            Kind.BLOCK -> StationLineup.rotate(d.picks.map { p -> runCatching { episodes(p, d.fallbackMinutes) }.getOrDefault(emptyList()) })
            Kind.MOVIES -> d.picks.mapNotNull { p -> runCatching { movie(p, d.fallbackMinutes) }.getOrNull() }
                .let { if (d.shuffle) StationLineup.shuffled(it, d.id.hashCode().toLong()) else it }
        }
        if (items.isEmpty()) error("nothing found")
        val a = JSONArray()
        items.forEach {
            a.put(JSONObject().put("v", it.videoId).put("s", it.season ?: -1).put("e", it.episode ?: -1).put("t", it.title).put("d", it.durationMs)
                .put("n", it.show).put("c", it.contentId).put("y", it.type).put("r", it.year ?: -1))
        }
        val logo = if (d.kind == Kind.SERIES) items.first().contentId.let { logos[it] } else null
        val poster = items.first().contentId.let { "https://images.metahub.space/poster/medium/$it/img" }
        prefs?.edit()?.putString("items.${d.id}", a.toString())?.putString("poster.${d.id}", poster)
            ?.putString("logo.${d.id}", logo)?.putLong("at.${d.id}", System.currentTimeMillis())?.apply()
        schedules[d.id] = StationSchedule(items, EPOCH_MS)
        posters[d.id] = poster
    }

    private fun read(d: Def): StationSchedule? = runCatching {
        val a = JSONArray(prefs?.getString("items.${d.id}", null) ?: return null)
        posters[d.id] = prefs?.getString("poster.${d.id}", null)
        val items = (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            StationItem(
                o.getString("v"), o.optInt("s", -1).takeIf { it > 0 }, o.optInt("e", -1).takeIf { it > 0 }, o.optString("t"), o.optLong("d"),
                show = o.optString("n"), contentId = o.optString("c").ifBlank { o.getString("v").substringBefore(':') },
                type = o.optString("y").ifBlank { "series" }, year = o.optInt("r", -1).takeIf { it > 0 },
            )
        }
        StationSchedule(items, EPOCH_MS).takeIf { items.isNotEmpty() }
    }.getOrNull()

    private fun channelOf(d: Def) = LiveChannel(
        key = "station:${d.id}", name = d.name, logo = prefs?.getString("logo.${d.id}", null), group = d.group,
        number = d.number, url = SCHEME + d.id, tvgId = null, headers = emptyMap(), playlist = "Nuvio",
    )

    private fun label(item: StationItem) = when (item.type) {
        "movie" -> item.year?.toString()
        else -> listOfNotNull(
            if (item.season != null && item.episode != null) "S${item.season} E${item.episode}" else null,
            item.title.takeIf { it.isNotBlank() && !it.startsWith("Episode ") },
        ).joinToString(" · ").ifBlank { null }
    }

    /** Publishes the stations and their listings, from 2 hours ago to a day ahead. */
    private fun publish() {
        val now = LiveClock.now()
        val chans = ArrayList<LiveChannel>()
        val progs = HashMap<String, List<LiveProgram>>()
        for (d in builtIn) {
            val s = schedules[d.id] ?: continue // a station shows up once its lineup has loaded
            val c = channelOf(d)
            chans += c
            progs[c.key] = s.between(now - 2 * 3_600_000L, now + 24 * 3_600_000L).map { slot ->
                LiveProgram(slot.startMs, slot.endMs, slot.item.show.ifBlank { d.name }, label(slot.item), d.blurb, d.category)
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
            repo.getStreamsFromAllAddons(item.type, item.videoId, item.season, item.episode, contentId = item.contentId.ifBlank { null }).takeWhile { r ->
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
            contentName = item.show.ifBlank { d.name },
            poster = item.contentId.takeIf { it.startsWith("tt") }?.let { "https://images.metahub.space/poster/medium/$it/img" } ?: posters[d.id],
            logo = c.logo,
            season = item.season,
            episode = item.episode,
            episodeTitle = item.title.takeIf { item.type != "movie" },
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
