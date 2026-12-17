package com.nuvio.tv.thor.live

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class League(val id: String, val label: String, val sport: String, val path: String)

data class Team(
    val name: String,
    val short: String,
    val logo: String?,
    val score: String?,
    val color: String?,
    val record: String?,
    val winner: Boolean,
    val id: String = "",
    /** The name fans use ("Knicks"); falls back to the full name. */
    val nick: String = name,
    val altColor: String? = null,
)

data class Game(
    val id: String,
    val league: League,
    val name: String,
    val startMs: Long,
    /** "pre", "in" or "post". */
    val state: String,
    val detail: String,
    val home: Team,
    val away: Team,
    val networks: List<String>,
    val venue: String?,
    /** ESPN's status name, e.g. STATUS_POSTPONED. */
    val statusName: String = "",
    val venueId: String? = null,
) {
    val live: Boolean get() = state == "in"
    /** League plus game: unique across the whole list. */
    val key: String get() = league.id + ":" + id
    val called: Boolean get() = statusName.contains("POSTPONED") || statusName.contains("CANCELED") || statusName.contains("SUSPENDED") || statusName.contains("DELAYED")
    /** Scores mean something (in progress or final, and not postponed). */
    val hasScore: Boolean get() = state != "pre" && !called
}

/** A team you follow, kept per profile. */
data class FavTeam(val key: String, val league: String, val name: String, val nick: String, val logo: String?, val color: String?) {
    fun toJson(): JSONObject = JSONObject().put("key", key).put("league", league).put("name", name).put("nick", nick).put("logo", logo ?: "").put("color", color ?: "")
    companion object {
        fun from(j: JSONObject) = FavTeam(j.optString("key"), j.optString("league"), j.optString("name"), j.optString("nick"), j.optString("logo").ifBlank { null }, j.optString("color").ifBlank { null })
        fun of(game: Game, t: Team) = FavTeam(game.league.id + ":" + t.id.ifBlank { t.short }, game.league.id, t.name, t.nick, t.logo, t.color)
    }
}

/** A channel that may show a game: confirmed by the TV guide, or only matched by the network's name. */
data class WatchOption(val channel: LiveChannel, val confirmed: Boolean, val program: LiveProgram?)

/**
 * Sports: today's games across the big leagues (scores from ESPN's public scoreboards), and which of your Live TV
 * channels show each one, from the networks the game is on.
 */
object SportsRepository {
    private const val TAG = "ThorSports"
    val LEAGUES = listOf(
        League("nfl", "NFL", "football", "football/nfl"),
        League("nba", "NBA", "basketball", "basketball/nba"),
        League("mlb", "MLB", "baseball", "baseball/mlb"),
        League("nhl", "NHL", "hockey", "hockey/nhl"),
        League("cfb", "College Football", "football", "football/college-football"),
        League("cbb", "College Basketball", "basketball", "basketball/mens-college-basketball"),
        League("wnba", "WNBA", "basketball", "basketball/wnba"),
        League("mls", "MLS", "soccer", "soccer/usa.1"),
        League("epl", "Premier League", "soccer", "soccer/eng.1"),
        League("ucl", "Champions League", "soccer", "soccer/uefa.champions"),
        League("laliga", "LaLiga", "soccer", "soccer/esp.1"),
        League("ufc", "UFC", "mma", "mma/ufc"),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prefs: android.content.SharedPreferences? = null

    /** Why the last refresh failed (every league), while the last good games stay on screen. */
    val error = MutableStateFlow<String?>(null)
    private val mutableFavourites = MutableStateFlow<List<FavTeam>>(emptyList())
    val favourites: StateFlow<List<FavTeam>> = mutableFavourites.asStateFlow()
    val hideScores = MutableStateFlow(false)
    private var profileLoaded = -1

    fun init(context: android.content.Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences("thor_sports", android.content.Context.MODE_PRIVATE)
        loadProfile()
    }

    /** Favourites and Hide scores belong to the profile in use. */
    fun loadProfile() {
        val p = prefs ?: return
        val pid = com.nuvio.tv.core.profile.ActiveProfile.id
        if (pid == profileLoaded) return
        profileLoaded = pid
        mutableFavourites.value = runCatching {
            val a = org.json.JSONArray(p.getString("fav:$pid", "[]"))
            (0 until a.length()).map { FavTeam.from(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
        hideScores.value = p.getBoolean("hide:$pid", false)
    }

    fun isFavourite(key: String) = favourites.value.any { it.key == key }

    fun toggleFavourite(team: FavTeam) {
        val list = favourites.value
        mutableFavourites.value = if (list.any { it.key == team.key }) list.filterNot { it.key == team.key } else list + team
        prefs?.edit()?.putString("fav:${com.nuvio.tv.core.profile.ActiveProfile.id}", org.json.JSONArray(mutableFavourites.value.map { it.toJson() }).toString())?.apply()
    }

    fun setHideScores(on: Boolean) {
        hideScores.value = on
        prefs?.edit()?.putBoolean("hide:${com.nuvio.tv.core.profile.ActiveProfile.id}", on)?.apply()
    }

    fun favKey(game: Game, t: Team) = game.league.id + ":" + t.id.ifBlank { t.short }
    private val http by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build() }
    private val mutableGames = MutableStateFlow<List<Game>>(emptyList())
    val games: StateFlow<List<Game>> = mutableGames.asStateFlow()
    val loading = MutableStateFlow(false)
    val dayOffset = MutableStateFlow(0)
    private var started = false

    /** Screenshot tests: fixed games and arena photos, and no network. */
    @Volatile internal var previewPhotos: Map<String, String>? = null
    internal fun previewWith(games: List<Game>, photos: Map<String, String> = emptyMap()) {
        started = true
        previewPhotos = photos
        mutableGames.value = games
        loading.value = false
        error.value = null
    }

    fun start() {
        if (started) return
        started = true
        scope.launch {
            while (isActive) {
                load()
                // Faster while games are on.
                delay(if (mutableGames.value.any { it.live }) 30_000L else 5 * 60_000L)
            }
        }
    }

    fun setDay(offset: Int) {
        val next = offset.coerceIn(-1, 6)
        if (next != dayOffset.value) {
            dayOffset.value = next
            // Never show one day's games under another day's tab.
            mutableGames.value = emptyList()
        }
        scope.launch { load() }
    }

    /** Try again now (after a failed refresh). */
    fun refresh() { scope.launch { load() } }

    private val loadLock = kotlinx.coroutines.sync.Mutex()

    private suspend fun load(): Unit = loadLock.withLock {
        loading.value = true
        val day = dayOffset.value
        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, day) }.time)
        val results = LEAGUES.map { league -> scope.async { runCatching { fetch(league, date) }.onFailure { Log.w(TAG, "${league.label} failed", it) } } }.awaitAll()
        // A day change while this was loading: its answer is stale.
        if (day != dayOffset.value) { loading.value = false; return@withLock }
        val ok = results.filter { it.isSuccess }
        if (ok.isEmpty()) {
            error.value = "Couldn't reach the scoreboards."
        } else {
            error.value = null
            mutableGames.value = ok.flatMap { it.getOrDefault(emptyList()) }
                .sortedWith(compareBy<Game>({ if (it.live) 0 else if (it.state == "pre") 1 else 2 }, { it.startMs }))
        }
        loading.value = false
    }

    // ---------------------------------------------------------------- arena photos

    private val venueArt = HashMap<String, Pair<Long, String?>>()

    /** A photo of the arena from ESPN's game summary, when it has one (misses are retried after ten minutes). */
    suspend fun arenaPhoto(game: Game): String? = previewPhotos?.let { it[game.key] } ?: kotlinx.coroutines.withContext(Dispatchers.IO) {
        val cacheKey = game.venueId ?: game.key
        venueArt[cacheKey]?.let { (at, url) -> if (url != null || System.currentTimeMillis() - at < 10 * 60_000L) return@withContext url }
        val url = runCatching {
            val text = http.newCall(Request.Builder().url("https://site.api.espn.com/apis/site/v2/sports/${game.league.path}/summary?event=${game.id}").build()).execute()
                .use { if (it.isSuccessful) it.body!!.string() else error("HTTP ${it.code}") }
            val images = JSONObject(text).optJSONObject("gameInfo")?.optJSONObject("venue")?.optJSONArray("images")
            val list = (0 until (images?.length() ?: 0)).mapNotNull { images?.optJSONObject(it) }
            (list.firstOrNull { it.optJSONArray("rel")?.toString()?.contains("full") == true } ?: list.firstOrNull())?.optString("href")?.takeIf { it.startsWith("http") }
        }.getOrNull()
        venueArt[cacheKey] = System.currentTimeMillis() to url
        url
    }

    private val iso = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    }

    private fun fetch(league: League, date: String): List<Game> {
        val url = "https://site.api.espn.com/apis/site/v2/sports/${league.path}/scoreboard?dates=$date&limit=200"
        val text = http.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body!!.string() else error("HTTP ${it.code}") }
        val events = JSONObject(text).optJSONArray("events") ?: return emptyList()
        return (0 until events.length()).mapNotNull { i ->
            val e = events.getJSONObject(i)
            val comp = e.optJSONArray("competitions")?.optJSONObject(0) ?: return@mapNotNull null
            val competitors = comp.optJSONArray("competitors") ?: return@mapNotNull null
            fun team(side: String): Team? {
                val list = (0 until competitors.length()).map { competitors.getJSONObject(it) }
                val c = list.firstOrNull { it.optString("homeAway") == side } ?: list.getOrNull(if (side == "home") 0 else 1) ?: return null
                val t = c.optJSONObject("team") ?: c.optJSONObject("athlete") ?: JSONObject()
                return Team(
                    name = t.optString("displayName").ifBlank { t.optString("fullName") },
                    short = t.optString("abbreviation").ifBlank { t.optString("shortName").ifBlank { t.optString("displayName").take(12) } },
                    logo = t.optString("logo").ifBlank { t.optJSONObject("flag")?.optString("href") ?: t.optJSONArray("logos")?.optJSONObject(0)?.optString("href") ?: "" }.takeIf { it.startsWith("http") },
                    score = c.optString("score").takeIf { it.isNotBlank() },
                    color = t.optString("color").takeIf { it.length == 6 },
                    record = c.optJSONArray("records")?.optJSONObject(0)?.optString("summary"),
                    winner = c.optBoolean("winner"),
                    id = t.optString("id").ifBlank { c.optString("id") },
                    nick = t.optString("name").takeIf { it.isNotBlank() && it.length > 2 } ?: t.optString("shortDisplayName").ifBlank { t.optString("displayName") },
                    altColor = t.optString("alternateColor").takeIf { it.length == 6 },
                )
            }
            val home = team("home") ?: return@mapNotNull null
            val away = team("away") ?: home
            val status = (comp.optJSONObject("status") ?: e.optJSONObject("status"))?.optJSONObject("type")
            val networks = LinkedHashSet<String>()
            comp.optJSONArray("broadcasts")?.let { b -> for (j in 0 until b.length()) b.getJSONObject(j).optJSONArray("names")?.let { n -> for (k in 0 until n.length()) networks += n.getString(k) } }
            comp.optJSONArray("geoBroadcasts")?.let { b -> for (j in 0 until b.length()) b.getJSONObject(j).optJSONObject("media")?.optString("shortName")?.takeIf { it.isNotBlank() }?.let { networks += it } }
            Game(
                id = e.optString("id"),
                league = league,
                name = e.optString("shortName").ifBlank { e.optString("name") },
                startMs = runCatching { iso.get()!!.parse(e.optString("date"))!!.time }.getOrDefault(0L),
                state = status?.optString("state") ?: "pre",
                detail = status?.optString("shortDetail") ?: "",
                home = home,
                away = away,
                networks = networks.toList(),
                venue = comp.optJSONObject("venue")?.optString("fullName")?.takeIf { it.isNotBlank() },
                statusName = status?.optString("name").orEmpty(),
                venueId = comp.optJSONObject("venue")?.optString("id")?.takeIf { it.isNotBlank() },
            )
        }
    }

    // ---------------------------------------------------------------- which channel

    /** Other names channels go by. */
    private val ALIASES = mapOf(
        "espn" to listOf("espn"), "espn2" to listOf("espn2", "espn 2"), "espnu" to listOf("espnu"), "espnews" to listOf("espnews"),
        "abc" to listOf("abc"), "cbs" to listOf("cbs"), "nbc" to listOf("nbc"), "fox" to listOf("fox"),
        "fs1" to listOf("fs1", "fox sports 1"), "fs2" to listOf("fs2", "fox sports 2"), "tnt" to listOf("tnt"), "tbs" to listOf("tbs"),
        "trutv" to listOf("trutv", "tru tv"), "nfl net" to listOf("nfl network"), "nfln" to listOf("nfl network"),
        "nba tv" to listOf("nba tv"), "mlb network" to listOf("mlb network"), "mlbn" to listOf("mlb network"), "nhl network" to listOf("nhl network"),
        "cbssn" to listOf("cbs sports network", "cbssn"), "cbs sports network" to listOf("cbs sports network", "cbssn"),
        "btn" to listOf("big ten network", "btn"), "big ten network" to listOf("big ten network", "btn"),
        "sec network" to listOf("sec network"), "secn" to listOf("sec network"), "acc network" to listOf("acc network", "accn"), "accn" to listOf("acc network"),
        "usa net" to listOf("usa network"), "usa network" to listOf("usa network"), "golf" to listOf("golf channel"), "nbcsn" to listOf("nbcsn"),
        "tsn" to listOf("tsn"), "sportsnet" to listOf("sportsnet"), "sky sports" to listOf("sky sports"), "tnt sports" to listOf("tnt sports"),
        "bein sports" to listOf("bein"), "univision" to listOf("univision"), "telemundo" to listOf("telemundo"), "unimas" to listOf("unimas"),
    )

    /**
     * Where to watch [game]: channels whose TV guide lists the game first (confirmed), then channels that only
     * match a network the game is on (uncertain). [programs] is the Live TV guide.
     */
    fun watchOptions(game: Game, channels: List<LiveChannel>, programs: Map<String, List<LiveProgram>>): List<WatchOption> {
        if (channels.isEmpty()) return emptyList()
        val names = listOf(game.home, game.away).flatMap { listOf(it.nick, it.name) }.map { it.lowercase().trim() }.filter { it.length >= 4 }.distinct()
        val from = game.startMs - 30 * 60_000L
        val to = game.startMs + 4 * 3_600_000L
        val byKey = channels.associateBy { it.key }
        val confirmed = if (names.isEmpty() || game.startMs <= 0) emptyList() else programs.entries.mapNotNull { (key, list) ->
            val c = byKey[key] ?: return@mapNotNull null
            val hit = list.firstOrNull { p ->
                p.endMs > from && p.startMs < to && run {
                    val text = (p.title + " " + (p.subtitle ?: "") + " " + (p.description ?: "")).lowercase()
                    // Both teams named, or one team and the guide calls it live sport.
                    val count = listOf(game.home, game.away).count { t -> listOf(t.nick, t.name).any { n -> n.length >= 4 && text.contains(n.lowercase()) } }
                    count >= 2 || (count == 1 && (p.category?.lowercase()?.contains("sport") == true || text.contains(" vs") || text.contains(" at ")))
                }
            } ?: return@mapNotNull null
            WatchOption(c, true, hit)
        }.sortedBy { if (it.program!!.startMs <= game.startMs + 15 * 60_000L) 0 else 1 }.take(6)
        val seen = confirmed.map { it.channel.url }.toSet()
        val byName = channelsFor(game, channels).filter { it.url !in seen }.map { WatchOption(it, false, null) }
        return confirmed + byName
    }

    /** Your channels that carry [game], best first. */
    fun channelsFor(game: Game, channels: List<LiveChannel>): List<LiveChannel> {
        if (channels.isEmpty()) return emptyList()
        val wanted = game.networks.flatMap { n -> ALIASES[n.lowercase().trim()] ?: listOf(n.lowercase().trim()) }.map { LiveRepository.norm(it) }.filter { it.length >= 2 }.distinct()
        if (wanted.isEmpty()) return emptyList()
        val scored = channels.mapNotNull { c ->
            val n = LiveRepository.norm(c.name)
            val hit = wanted.firstOrNull { w -> n == w || (n.startsWith(w) && (n.length - w.length) <= 6 && !n.substring(w.length).firstOrNull().let { it != null && it.isDigit() && w.last().isLetter() }) }
                ?: return@mapNotNull null
            var score = if (n == hit) 100 else 60
            val raw = c.name.lowercase()
            if (raw.startsWith("us") || raw.contains("usa") || raw.contains("(us)")) score += 15
            if (raw.contains("fhd") || raw.contains("hd")) score += 5
            if (raw.contains("backup")) score -= 10
            c to score
        }
        return scored.sortedByDescending { it.second }.map { it.first }.distinctBy { it.url }.take(8)
    }
}
