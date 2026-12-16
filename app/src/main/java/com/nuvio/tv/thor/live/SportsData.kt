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
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class League(val id: String, val label: String, val sport: String, val path: String)

data class Team(val name: String, val short: String, val logo: String?, val score: String?, val color: String?, val record: String?, val winner: Boolean)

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
) {
    val live: Boolean get() = state == "in"
}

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
    private val http by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build() }
    private val mutableGames = MutableStateFlow<List<Game>>(emptyList())
    val games: StateFlow<List<Game>> = mutableGames.asStateFlow()
    val loading = MutableStateFlow(false)
    val dayOffset = MutableStateFlow(0)
    private var started = false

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
        dayOffset.value = offset.coerceIn(-1, 6)
        scope.launch { load() }
    }

    private suspend fun load() {
        loading.value = true
        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, dayOffset.value) }.time)
        val all = LEAGUES.map { league -> scope.async { runCatching { fetch(league, date) }.onFailure { Log.w(TAG, "${league.label} failed", it) }.getOrDefault(emptyList()) } }.awaitAll().flatten()
        mutableGames.value = all.sortedWith(compareBy<Game>({ if (it.live) 0 else if (it.state == "pre") 1 else 2 }, { it.startMs }))
        loading.value = false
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
                venue = comp.optJSONObject("venue")?.optString("fullName"),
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
