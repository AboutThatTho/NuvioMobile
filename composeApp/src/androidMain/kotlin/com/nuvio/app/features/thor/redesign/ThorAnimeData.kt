package com.nuvio.app.features.thor.redesign

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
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
import kotlinx.coroutines.sync.withLock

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

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /** Screenshot tests: fixed lists and art, and no network. */
    internal data class Preview(
        val dub: List<AiringEpisode>,
        val sub: List<AiringEpisode>,
        val shelves: Map<Shelf, List<Anime>>,
        val resume: Resume?,
        val art: Art?,
    )
    @Volatile internal var preview: Preview? = null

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

    /**
     * Episodes on [day] (local time), dub or sub, or a failure (so the screen can say "couldn't load" with Retry
     * rather than "nothing today"). The Japanese list falls back to AniList if AnimeSchedule.net refuses.
     */
    suspend fun airingResult(day: LocalDate, dub: Boolean): Result<List<AiringEpisode>> {
        preview?.let { return Result.success(if (dub) it.dub else it.sub) }
        val zone = ZoneId.systemDefault()
        val week = day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        val year = day.get(IsoFields.WEEK_BASED_YEAR)
        val kind = if (dub) "dub" else "sub"
        val all = attempt { cached("as:$kind:$year:$week", 60 * 60_000L) { animeSchedule(kind, week, year, zone.id) } }
        if (dub) dubProblem = all.exceptionOrNull()?.let { "The dub schedule didn't load." }
        val list = if (all.isSuccess || dub) all else attempt { cached("al:$day", 30 * 60_000L) { aniListAiring(day, zone) } }
        return list.map { l -> l.filter { Instant.ofEpochMilli(it.atMs).atZone(zone).toLocalDate() == day }.sortedBy { it.atMs } }
    }

    /** Every airing over [days] days from [from], in time order (nothing merged: a calendar keeps them all). */
    suspend fun week(from: LocalDate, days: Int, dub: Boolean): Result<List<AiringEpisode>> {
        val parts = (0 until days).map { airingResult(from.plusDays(it.toLong()), dub) }
        if (parts.all { it.isFailure }) return Result.failure(parts.first().exceptionOrNull()!!)
        return Result.success(parts.flatMap { it.getOrDefault(emptyList()) }.sortedBy { it.atMs })
    }

    /** runCatching that lets cancellation through, so a stale request stops instead of becoming an error. */
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Throwable) {
        Log.w(TAG, "failed: ${e.message}")
        Result.failure(e)
    }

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
        val request = Request.Builder().url(url).header("User-Agent", "NuvioThor/1.0").apply {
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

    suspend fun shelfResult(shelf: Shelf): Result<List<Anime>> = preview?.let { Result.success(it.shelves[shelf].orEmpty()) } ?: attempt { shelf(shelf) }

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

    /** AniList details by title: found ones kept, misses retried after ten minutes, failures not kept at all. */
    private val extras = HashMap<String, Pair<Long, Anime?>>()
    private val extrasLock = kotlinx.coroutines.sync.Mutex()

    private fun lookupKey(a: Anime) = a.romaji.ifBlank { a.title }

    private fun merge(a: Anime, found: Anime?): Anime {
        found ?: return a
        return a.copy(
            poster = a.poster ?: found.poster, banner = found.banner ?: a.banner, description = found.description ?: a.description,
            score = a.score ?: found.score, genres = a.genres.ifEmpty { found.genres }, format = a.format ?: found.format,
            episodes = a.episodes ?: found.episodes, year = a.year ?: found.year, color = a.color ?: found.color,
            studio = found.studio ?: a.studio, isMovie = a.isMovie || found.isMovie,
        )
    }

    /** Banner, story, score and genres for one from the airing schedule (which only has a title and a poster). */
    suspend fun enrich(a: Anime): Anime = enrichAll(listOf(a)).firstOrNull() ?: a

    /** The same for many at once: AniList answers up to ten titles per request. */
    suspend fun enrichAll(list: List<Anime>): List<Anime> {
        if (preview != null) return list
        val wanted = extrasLock.withLock {
            list.filter { it.banner == null || it.description == null }.map { lookupKey(it) }.distinct()
                .filter { k -> extras[k]?.let { (at, f) -> f != null || System.currentTimeMillis() - at < 10 * 60_000L } != true }
        }
        for (chunk in wanted.chunked(10)) {
            val fields = "title{romaji english} coverImage{large color} bannerImage description(asHtml:false) format episodes averageScore genres seasonYear studios(isMain:true){nodes{name}} nextAiringEpisode{episode airingAt}"
            val query = "query(" + chunk.indices.joinToString(",") { "\$s$it:String" } + "){" +
                chunk.indices.joinToString(" ") { "m$it: Media(search:\$s$it, type:ANIME, isAdult:false){ $fields }" } + "}"
            val vars = JSONObject().apply { chunk.forEachIndexed { i, k -> put("s$i", k) } }
            // AniList answers a title it can't find with an error for that alias but data for the rest.
            val data = attempt { aniListLenient(query, vars) }.getOrNull() ?: continue
            extrasLock.withLock {
                chunk.forEachIndexed { i, k -> extras[k] = System.currentTimeMillis() to data.optJSONObject("m$i")?.let { anime(it) } }
            }
        }
        return extrasLock.withLock { list.map { a -> merge(a, extras[lookupKey(a)]?.second) } }
    }

    private suspend fun aniListLenient(query: String, variables: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("query", query).put("variables", variables).toString().toRequestBody("application/json".toMediaType())
        http.newCall(Request.Builder().url("https://graphql.anilist.co").post(body).header("Accept", "application/json").build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            val data = runCatching { JSONObject(text).optJSONObject("data") }.getOrNull()
            if (data == null) error("AniList HTTP ${r.code}")
            data
        }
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

    /** Titles opened before: AniList title → IMDb id and type (so they open at once, and progress can be matched). */
    private fun ids(): JSONObject = runCatching { JSONObject(prefs()?.getString("ids", "{}") ?: "{}") }.getOrDefault(JSONObject())

    private fun remember(a: Anime, imdb: String, type: String) {
        val o = ids()
        o.put(lookupKey(a), JSONObject().put("id", imdb).put("type", type))
        prefs()?.edit()?.putString("ids", o.toString())?.apply()
    }

    /** IMDb ids already known to be anime (opened from here before). */
    fun knownAnimeIds(): Set<String> = ids().let { o -> o.keys().asSequence().mapNotNull { o.optJSONObject(it)?.optString("id") }.toSet() }

    /**
     * The IMDb id and Nuvio type for a show, so Nuvio can open its page: TMDB when this build has a key, otherwise
     * Cinemeta's public catalog (the one Nuvio itself uses). Remembered once found.
     */
    suspend fun imdbIdFor(a: Anime): Pair<String, String>? = if (preview != null) "tt0000000" to "series" else withContext(Dispatchers.IO) {
        ids().optJSONObject(lookupKey(a))?.let { j -> j.optString("id").takeIf { it.startsWith("tt") }?.let { return@withContext it to j.optString("type", "series") } }
        val found = tmdbImdb(a) ?: cinemetaImdb(a)
        found?.also { remember(a, it.first, it.second) }
    }

    private fun tmdbImdb(a: Anime): Pair<String, String>? {
        val key = runCatching { com.nuvio.app.features.tmdb.TmdbSettingsRepository.effectiveApiKey() }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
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
            if (imdb != null) return imdb to (if (a.isMovie) "movie" else "series")
        }
        return null
    }

    private const val CINEMETA = "https://v3-cinemeta.strem.io"

    private fun cinemetaImdb(a: Anime): Pair<String, String>? {
        val type = if (a.isMovie) "movie" else "series"
        for (name in listOf(a.title, a.romaji).distinct().filter { it.isNotBlank() }) {
            val q = java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")
            val metas = runCatching {
                http.newCall(Request.Builder().url("$CINEMETA/catalog/$type/top/search=$q.json").build()).execute().use { r ->
                    if (!r.isSuccessful) null else JSONObject(r.body?.string().orEmpty()).optJSONArray("metas")
                }
            }.getOrNull() ?: continue
            val list = (0 until metas.length()).mapNotNull { metas.optJSONObject(it) }.filter { it.optString("id").startsWith("tt") }
            fun norm(t: String) = t.lowercase().filter { it.isLetterOrDigit() }
            val exact = list.firstOrNull { m -> norm(m.optString("name")) in setOf(norm(a.title), norm(a.romaji)) }
            val pick = exact ?: list.firstOrNull { m -> a.year == null || m.optString("releaseInfo").take(4).toIntOrNull()?.let { kotlin.math.abs(it - a.year) <= 1 } == true }
                ?: list.firstOrNull()
            pick?.let { return it.optString("id") to type }
        }
        return null
    }

    /** A wide picture and a title logo for a show, from Cinemeta's details (keyless). */
    data class Art(val backdrop: String?, val logo: String?)

    private val art = HashMap<String, Art>()

    suspend fun artFor(imdb: String, type: String): Art = preview?.art ?: withContext(Dispatchers.IO) {
        art[imdb]?.let { return@withContext it }
        val meta = attempt {
            http.newCall(Request.Builder().url("$CINEMETA/meta/$type/$imdb.json").build()).execute().use { r ->
                if (!r.isSuccessful) error("HTTP ${r.code}") else JSONObject(r.body?.string().orEmpty()).optJSONObject("meta")
            }
        }.getOrNull()
        val result = Art(
            backdrop = meta?.optString("background")?.takeIf { it.startsWith("http") },
            logo = meta?.optString("logo")?.takeIf { it.startsWith("http") } ?: "https://images.metahub.space/logo/medium/$imdb/img",
        )
        if (meta != null) art[imdb] = result
        result
    }

    // ------------------------------------------------------------------ continue watching

    /** A watch-progress entry in the shape the Anime screen reads (the TV's own model has these names). */
    data class Progress(
        val contentId: String, val name: String, val season: Int?, val episode: Int?, val episodeTitle: String?,
        val videoId: String, val poster: String?, val backdrop: String?, val logo: String?,
        val entry: com.nuvio.app.features.watchprogress.WatchProgressEntry? = null,
    )

    /** The anime you were last part-way through on this profile, with the exact episode. */
    data class Resume(val progress: Progress, val fraction: Float?, val leftMs: Long?)

    /**
     * Your most recent unfinished anime episode: a series in progress whose IMDb id was opened from here before,
     * or whose name matches one of [titles] (the shows on this screen). Never guesses from anything else.
     */
    suspend fun resume(titles: Collection<String>): Resume? {
        preview?.let { return it.resume }
        if (app == null) return null
        val all = runCatching { com.nuvio.app.features.watchprogress.WatchProgressRepository.uiState.value.entries }.getOrDefault(emptyList())
        fun norm(t: String) = t.lowercase().filter { it.isLetterOrDigit() }
        val names = titles.map { norm(it) }.filter { it.length >= 3 }.toSet()
        val known = knownAnimeIds()
        return all.asSequence()
            .filter { (it.parentMetaType.equals("series", true) || it.contentType.equals("series", true)) && it.seasonNumber != null && it.episodeNumber != null }
            .filter { it.parentMetaId in known || norm(it.title) in names }
            .filter { p -> !p.isCompleted && (p.durationMs <= 0 || p.lastPositionMs < p.durationMs * 0.92) }
            .sortedByDescending { it.lastUpdatedEpochMs }
            .firstOrNull()
            ?.let { p ->
                val fraction = p.progressPercent?.div(100f) ?: if (p.durationMs > 0) p.lastPositionMs.toFloat() / p.durationMs else null
                Resume(
                    Progress(p.parentMetaId, p.title, p.seasonNumber, p.episodeNumber, p.episodeTitle, p.videoId, p.poster, p.background, p.logo, p),
                    fraction?.coerceIn(0f, 1f),
                    if (p.durationMs > 0) (p.durationMs - p.lastPositionMs).coerceAtLeast(0L) else null,
                )
            }
    }

    // ------------------------------------------------------------------ remembered choices

    var lastDay: Int
        get() = prefs()?.getInt("day", 0) ?: 0
        set(value) { prefs()?.edit()?.putInt("day", value)?.apply() }

    var lastDub: Boolean
        get() = prefs()?.getBoolean("dub", true) ?: true
        set(value) { prefs()?.edit()?.putBoolean("dub", value)?.apply() }
}
