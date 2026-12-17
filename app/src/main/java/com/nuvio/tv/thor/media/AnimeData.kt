package com.nuvio.tv.thor.media

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields
import java.util.concurrent.TimeUnit

/** One anime as the Anime section shows it. */
data class Anime(
    val title: String,
    val romaji: String,
    val poster: String?,
    val format: String? = null,
    val episodes: Int? = null,
    val score: Int? = null,
    val genres: List<String> = emptyList(),
    val year: Int? = null,
    val isMovie: Boolean = false,
    val nextEpisode: Int? = null,
    val nextAt: Long? = null,
    val color: String? = null,
    val banner: String? = null,
    val description: String? = null,
    val studio: String? = null,
)

/** An episode airing (or streaming) at a time: Japanese broadcast, or the English dub. */
data class AiringEpisode(
    val anime: Anime,
    val episode: Int,
    val atMs: Long,
    /** "dub", "sub" or "raw" (Japanese broadcast). */
    val kind: String,
    val streams: List<String> = emptyList(),
    val delayed: String? = null,
)

/**
 * The Anime section's data: what's airing each day (English dub and Japanese/sub, from AnimeSchedule.net, with
 * AniList for the Japanese broadcast if that's unavailable) and lists from AniList (trending, this season, top).
 */
object AnimeData {
    private const val TAG = "AnimeData"
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private var app: Context? = null
    private val cache = HashMap<String, Pair<Long, Any>>()

    fun init(context: Context) { app = context.applicationContext }

    private fun prefs() = app?.getSharedPreferences("thor_anime", Context.MODE_PRIVATE)

    /** An AnimeSchedule.net app token, if you added one (only needed if their public timetable is refused). */
    var token: String?
        get() = prefs()?.getString("asToken", null)?.takeIf { it.isNotBlank() }
        set(value) { prefs()?.edit()?.putString("asToken", value?.trim())?.apply(); cache.clear() }

    /** Why the dub list couldn't load, if it couldn't (shown with the "connect" option). */
    @Volatile var dubProblem: String? = null
        private set

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> cached(key: String, ttlMs: Long, load: suspend () -> T): T {
        cache[key]?.let { (at, value) -> if (System.currentTimeMillis() - at < ttlMs) return value as T }
        return load().also { cache[key] = System.currentTimeMillis() to (it as Any) }
    }

    // ------------------------------------------------------------------ airing by day

    /** Episodes coming out on [day] (local time), dub or sub. */
    suspend fun airing(day: LocalDate, dub: Boolean): List<AiringEpisode> {
        val zone = ZoneId.systemDefault()
        val week = day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        val year = day.get(IsoFields.WEEK_BASED_YEAR)
        val kind = if (dub) "dub" else "sub"
        val all = runCatching {
            cached("as:$kind:$year:$week", 60 * 60_000L) { animeSchedule(kind, week, year, zone.id) }
        }.onFailure { Log.w(TAG, "AnimeSchedule $kind failed", it) }.getOrNull()
        if (dub) dubProblem = if (all == null) "The dub schedule didn't load." else null
        val list = all ?: if (dub) emptyList() else runCatching {
            cached("al:$day", 30 * 60_000L) { aniListAiring(day, zone) }
        }.getOrDefault(emptyList())
        return list.filter { Instant.ofEpochMilli(it.atMs).atZone(zone).toLocalDate() == day }.sortedBy { it.atMs }
    }

    private suspend fun animeSchedule(kind: String, week: Int, year: Int, tz: String): List<AiringEpisode> = withContext(Dispatchers.IO) {
        val url = "https://animeschedule.net/api/v3/timetables/$kind?week=$week&year=$year&tz=" + java.net.URLEncoder.encode(tz, "UTF-8")
        val request = Request.Builder().url(url).header("User-Agent", "NuvioTVThor/1.0").apply {
            token?.let { header("Authorization", "Bearer $it") }
        }.build()
        http.newCall(request).execute().use { r ->
            if (r.code == 401 || r.code == 403) error("AnimeSchedule needs a token (HTTP ${r.code})")
            if (!r.isSuccessful) error("HTTP ${r.code}")
            val a = JSONArray(r.body?.string().orEmpty())
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { j ->
                val at = parseInstant(j.optString("episodeDate")) ?: return@mapNotNull null
                val english = j.optString("english").ifBlank { null }
                val title = english ?: j.optString("title").ifBlank { j.optString("romaji") }
                val streams = j.optJSONObject("streams")?.let { s -> s.keys().asSequence().map { k -> streamName(k) }.toList() }.orEmpty()
                val delayed = j.optString("delayedText").ifBlank { null }
                AiringEpisode(
                    anime = Anime(
                        title = title, romaji = j.optString("romaji").ifBlank { title },
                        poster = j.optString("imageVersionRoute").ifBlank { null }?.let { "https://img.animeschedule.net/production/assets/public/img/$it" },
                        episodes = j.optInt("episodes").takeIf { it > 0 },
                    ),
                    episode = j.optInt("episodeNumber"),
                    atMs = at,
                    kind = j.optString("airType", kind),
                    streams = streams,
                    delayed = delayed,
                )
            }.filter { !it.anime.title.isBlank() }
        }
    }

    private fun streamName(key: String): String = when (key.lowercase()) {
        "crunchyroll" -> "Crunchyroll"; "netflix" -> "Netflix"; "hidive" -> "HIDIVE"; "hulu" -> "Hulu"
        "amazon", "primevideo" -> "Prime Video"; "disneyplus" -> "Disney+"; "youtube" -> "YouTube"; "bilibili" -> "Bilibili"
        else -> key.replaceFirstChar(Char::uppercase)
    }

    private fun parseInstant(text: String): Long? = runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()

    private suspend fun aniListAiring(day: LocalDate, zone: ZoneId): List<AiringEpisode> {
        val from = day.atStartOfDay(zone).toEpochSecond()
        val to = day.plusDays(1).atStartOfDay(zone).toEpochSecond()
        val query = """
            query(${'$'}from:Int,${'$'}to:Int){ Page(perPage:100){ airingSchedules(airingAt_greater:${'$'}from, airingAt_lesser:${'$'}to, sort:TIME){
              airingAt episode media{ title{romaji english} coverImage{large color} isAdult format episodes countryOfOrigin } } } }
        """.trimIndent()
        val data = aniList(query, JSONObject().put("from", from).put("to", to))
        val list = data.optJSONObject("Page")?.optJSONArray("airingSchedules") ?: return emptyList()
        return (0 until list.length()).mapNotNull { list.optJSONObject(it) }.mapNotNull { s ->
            val m = s.optJSONObject("media") ?: return@mapNotNull null
            if (m.optBoolean("isAdult")) return@mapNotNull null
            AiringEpisode(anime = anime(m), episode = s.optInt("episode"), atMs = s.optLong("airingAt") * 1000, kind = "raw")
        }
    }

    // ------------------------------------------------------------------ lists

    enum class Shelf(val label: String) { Trending("Trending"), Season("This season"), Popular("All-time popular"), Top("Top rated"), Movies("Movies") }

    suspend fun shelf(shelf: Shelf): List<Anime> = cached("shelf:$shelf", 30 * 60_000L) {
        val today = LocalDate.now()
        val season = when (today.monthValue) { in 1..3 -> "WINTER"; in 4..6 -> "SPRING"; in 7..9 -> "SUMMER"; else -> "FALL" }
        val (sort, extra) = when (shelf) {
            Shelf.Trending -> "TRENDING_DESC" to ""
            Shelf.Season -> "POPULARITY_DESC" to ", season:$season, seasonYear:${today.year}"
            Shelf.Popular -> "POPULARITY_DESC" to ""
            Shelf.Top -> "SCORE_DESC" to ""
            Shelf.Movies -> "POPULARITY_DESC" to ", format:MOVIE"
        }
        val query = """
            { Page(perPage:40){ media(type:ANIME, isAdult:false, sort:[$sort]$extra){
              title{romaji english} coverImage{large color} bannerImage description(asHtml:false) format episodes averageScore genres seasonYear
              studios(isMain:true){nodes{name}} nextAiringEpisode{episode airingAt} } } }
        """.trimIndent()
        val list = aniList(query, JSONObject()).optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
        (0 until list.length()).mapNotNull { list.optJSONObject(it) }.map { anime(it) }
    }

    private fun anime(m: JSONObject): Anime {
        val t = m.optJSONObject("title")
        val english = t?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
        val romaji = t?.optString("romaji").orEmpty()
        val next = m.optJSONObject("nextAiringEpisode")
        return Anime(
            title = english ?: romaji, romaji = romaji,
            poster = m.optJSONObject("coverImage")?.optString("large")?.takeIf { it.isNotBlank() },
            color = m.optJSONObject("coverImage")?.optString("color")?.takeIf { it.startsWith("#") },
            format = m.optString("format").takeIf { it.isNotBlank() && it != "null" },
            episodes = m.optInt("episodes").takeIf { it > 0 },
            score = m.optInt("averageScore").takeIf { it > 0 },
            genres = m.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.optString(it) } }.orEmpty(),
            year = m.optInt("seasonYear").takeIf { it > 0 },
            isMovie = m.optString("format") == "MOVIE",
            nextEpisode = next?.optInt("episode"),
            nextAt = next?.optLong("airingAt")?.takeIf { it > 0 }?.times(1000),
            banner = m.optString("bannerImage").takeIf { it.startsWith("http") },
            description = cleanText(m.optString("description")),
            studio = m.optJSONObject("studios")?.optJSONArray("nodes")?.optJSONObject(0)?.optString("name")?.takeIf { it.isNotBlank() },
        )
    }

    private fun cleanText(raw: String?): String? = raw?.takeIf { it.isNotBlank() && it != "null" }
        ?.replace(Regex("<br\\s*/?>"), " ")?.replace(Regex("<[^>]+>"), "")
        ?.replace(Regex("\\(Source:[^)]*\\)"), "")?.replace(Regex("\\s+"), " ")?.trim()

    private val extras = HashMap<String, Anime?>()

    /**
     * Fills in the banner, story, score and genres for one from the airing schedule (which only has a title and
     * a poster), from AniList. Cached; the original comes back if nothing's found.
     */
    suspend fun enrich(a: Anime): Anime {
        if (a.banner != null && a.description != null) return a
        val key = a.romaji.ifBlank { a.title }
        val found = if (extras.containsKey(key)) extras[key] else runCatching {
            val query = """
                query(${'$'}s:String){ Media(search:${'$'}s, type:ANIME, isAdult:false){
                  title{romaji english} coverImage{large color} bannerImage description(asHtml:false) format episodes averageScore genres seasonYear
                  studios(isMain:true){nodes{name}} nextAiringEpisode{episode airingAt} } }
            """.trimIndent()
            aniList(query, JSONObject().put("s", key)).optJSONObject("Media")?.let { anime(it) }
        }.getOrNull().also { extras[key] = it }
        found ?: return a
        return a.copy(
            poster = a.poster ?: found.poster, banner = found.banner, description = found.description, score = a.score ?: found.score,
            genres = a.genres.ifEmpty { found.genres }, format = a.format ?: found.format, episodes = a.episodes ?: found.episodes,
            year = a.year ?: found.year, color = a.color ?: found.color, studio = found.studio, isMovie = a.isMovie || found.isMovie,
        )
    }

    /** English dub episodes over the next [days] days after today, soonest first. */
    suspend fun comingUp(days: Int = 6): List<AiringEpisode> {
        val today = LocalDate.now()
        return (1..days).flatMap { airing(today.plusDays(it.toLong()), dub = true) }
            .distinctBy { it.anime.romaji.ifBlank { it.anime.title } }
    }

    private suspend fun aniList(query: String, variables: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("query", query).put("variables", variables).toString().toRequestBody("application/json".toMediaType())
        http.newCall(Request.Builder().url("https://graphql.anilist.co").post(body).header("Accept", "application/json").build()).execute().use { r ->
            if (!r.isSuccessful) error("AniList HTTP ${r.code}")
            JSONObject(r.body?.string().orEmpty()).optJSONObject("data") ?: JSONObject()
        }
    }

    // ------------------------------------------------------------------ opening one in Nuvio

    /** Finds the show (or movie) on TMDB and returns its IMDb id, so Nuvio can open its page. */
    suspend fun imdbIdFor(a: Anime): Pair<String, String>? = withContext(Dispatchers.IO) {
        val key = com.nuvio.tv.BuildConfig.TMDB_API_KEY.takeIf { it.isNotBlank() } ?: return@withContext null
        val type = if (a.isMovie) "movie" else "tv"
        for (name in listOf(a.title, a.romaji).distinct().filter { it.isNotBlank() }) {
            val q = java.net.URLEncoder.encode(name, "UTF-8")
            val results = runCatching {
                http.newCall(Request.Builder().url("https://api.themoviedb.org/3/search/$type?api_key=$key&query=$q").build()).execute().use { r ->
                    JSONObject(r.body?.string().orEmpty()).optJSONArray("results")
                }
            }.getOrNull() ?: continue
            // Prefer Japanese animation.
            val pick = (0 until results.length()).mapNotNull { results.optJSONObject(it) }
                .sortedByDescending { (if (it.optString("original_language") == "ja") 2 else 0) + (if (it.optJSONArray("genre_ids")?.toString()?.contains("16") == true) 1 else 0) }
                .firstOrNull() ?: continue
            val id = pick.optInt("id")
            val imdb = runCatching {
                http.newCall(Request.Builder().url("https://api.themoviedb.org/3/$type/$id/external_ids?api_key=$key").build()).execute().use { r ->
                    JSONObject(r.body?.string().orEmpty()).optString("imdb_id").takeIf { it.startsWith("tt") }
                }
            }.getOrNull()
            if (imdb != null) return@withContext imdb to (if (a.isMovie) "movie" else "series")
        }
        null
    }
}
