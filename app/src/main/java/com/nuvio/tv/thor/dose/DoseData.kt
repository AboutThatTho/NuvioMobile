package com.nuvio.tv.thor.dose

import android.content.Context
import android.util.Log
import com.nuvio.dailydose.DailyPlanner
import com.nuvio.dailydose.DayPlan
import com.nuvio.dailydose.DoseAi
import com.nuvio.dailydose.Feedback
import com.nuvio.dailydose.Found
import com.nuvio.dailydose.Genres
import com.nuvio.dailydose.RowRecipe
import com.nuvio.dailydose.Seen
import com.nuvio.dailydose.Taste
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** A row on screen: its recipe and the titles TMDB found for it. */
data class DoseRow(val recipe: RowRecipe, val items: List<Found>)

/** More about a title, for the big card: running time and the title logo. */
data class DoseDetail(val runtime: Int?, val logo: String?, val genreNames: List<String>)

/**
 * Your Daily Dose on the TV: works out your taste from what you've watched (via TMDB), plans today's rows
 * with [DailyPlanner] (plus a few from Gemini if you added a key), and fills each row from TMDB.
 * Today's plan is saved, so the rows stay put all day; tomorrow brings new ones.
 */
object DoseData {
    private const val TAG = "DoseData"
    private const val IMG = "https://image.tmdb.org/t/p/"
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    private val lock = Mutex()
    private var app: Context? = null

    @dagger.hilt.EntryPoint
    @dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
    interface Deps {
        fun watchProgress(): com.nuvio.tv.domain.repository.WatchProgressRepository
        fun library(): com.nuvio.tv.domain.repository.LibraryRepository
    }

    fun init(context: Context) { app = context.applicationContext }

    /** Screenshot tests: fixed rows and details, and no network. */
    @Volatile internal var preview: List<DoseRow>? = null
    @Volatile internal var previewTaste: Taste = Taste()

    /** Your own plan, feedback and history: one file per profile, so profiles never see each other's day. */
    private fun prefs() = app?.getSharedPreferences("thor_dose_p${com.nuvio.tv.core.profile.ActiveProfile.id}", Context.MODE_PRIVATE)

    /** Shared by every profile: the Gemini key and TMDB lookups that aren't personal. */
    private fun shared() = app?.getSharedPreferences("thor_dose", Context.MODE_PRIVATE)
    private fun tmdbKey(): String? = com.nuvio.tv.BuildConfig.TMDB_API_KEY.takeIf { it.isNotBlank() }

    /** What kind of trouble today's rows had, kept apart so the screen can say the right thing. */
    enum class Trouble { None, NoKey, Offline, NoHistory }

    @Volatile var trouble: Trouble = Trouble.None
        private set

    /** Why there are no rows, when there's a reason worth showing. */
    @Volatile var problem: String? = null
        private set

    /** True when the rows on screen are the last good ones, kept because TMDB can't be reached. */
    @Volatile var stale: Boolean = false
        private set

    /** TMDB answered, but refused this build's key (wrong or revoked). */
    @Volatile var keyRefused: Boolean = false
        private set
    private val refused = java.util.concurrent.atomic.AtomicInteger()
    private val calls = java.util.concurrent.atomic.AtomicInteger()
    private val failures = java.util.concurrent.atomic.AtomicInteger()

    // ------------------------------------------------------------------------------------ the Gemini key

    /** Your Gemini key, pasted from your phone. Never sent anywhere but Google. */
    var aiKey: String?
        get() = shared()?.getString("gemini_key", null)?.takeIf { it.isNotBlank() }
        set(value) {
            shared()?.edit()?.putString("gemini_key", value?.trim().orEmpty())?.apply()
            forgetToday() // so AI rows join today's
        }

    /** Why the AI rows didn't come today, if they didn't. */
    @Volatile var aiProblem: String? = null
        private set

    // ------------------------------------------------------------------------------------ feedback

    fun feedback(): Feedback {
        val p = prefs() ?: return Feedback()
        val today = LocalDate.now()
        val disliked = runCatching { JSONObject(p.getString("disliked", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val keep = disliked.keys().asSequence().filter { runCatching { LocalDate.parse(disliked.getString(it)) >= today }.getOrDefault(false) }.toSet()
        val liked = p.getStringSet("liked", emptySet()).orEmpty()
        val genres = runCatching { JSONObject(p.getString("likedGenres", "{}") ?: "{}") }.getOrDefault(JSONObject())
        return Feedback(liked, keep, genres.keys().asSequence().associate { it.toInt() to genres.optInt(it) })
    }

    /** "More like this": this row and its genres count for more from tomorrow. */
    fun moreLikeThis(row: RowRecipe) {
        val p = prefs() ?: return
        p.edit().putStringSet("liked", p.getStringSet("liked", emptySet()).orEmpty() + row.id).apply()
        bumpGenres(row, +1)
    }

    /** "Not for me": this row stays away for 30 days and its genres count for less. */
    fun notForMe(row: RowRecipe) {
        val p = prefs() ?: return
        val disliked = runCatching { JSONObject(p.getString("disliked", "{}") ?: "{}") }.getOrDefault(JSONObject())
        disliked.put(row.id, LocalDate.now().plusDays(30).toString())
        p.edit().putString("disliked", disliked.toString()).apply()
        bumpGenres(row, -1)
    }

    private fun bumpGenres(row: RowRecipe, by: Int) {
        val p = prefs() ?: return
        val g = runCatching { JSONObject(p.getString("likedGenres", "{}") ?: "{}") }.getOrDefault(JSONObject())
        row.tags.forEach { id -> g.put(id.toString(), (g.optInt(id.toString()) + by).coerceIn(-3, 3)) }
        p.edit().putString("likedGenres", g.toString()).apply()
    }

    // ------------------------------------------------------------------------------------ today's rows

    /** Shuffle today: a different set of rows (and still the same on every device that shuffles as often). */
    fun reroll() {
        val p = prefs() ?: return
        val today = LocalDate.now().toString()
        val n = if (p.getString("rerollDate", null) == today) p.getInt("reroll", 0) + 1 else 1
        p.edit().putString("rerollDate", today).putInt("reroll", n).remove("plan").apply()
    }

    private fun rerollToday(): Int {
        val p = prefs() ?: return 0
        return if (p.getString("rerollDate", null) == LocalDate.now().toString()) p.getInt("reroll", 0) else 0
    }

    private fun forgetToday() { prefs()?.edit()?.remove("plan")?.apply() }

    /** Rows shown in the last five days (so they don't come straight back). */
    private fun recentlyShown(today: LocalDate): Set<String> {
        val o = runCatching { JSONObject(prefs()?.getString("shown", "{}") ?: "{}") }.getOrDefault(JSONObject())
        return o.keys().asSequence().filter { d ->
            val date = runCatching { LocalDate.parse(d) }.getOrNull() ?: return@filter false
            date < today && date >= today.minusDays(5)
        }.flatMap { d -> o.optJSONArray(d)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty() }.toSet()
    }

    private fun rememberShown(today: LocalDate, ids: List<String>) {
        val p = prefs() ?: return
        val o = runCatching { JSONObject(p.getString("shown", "{}") ?: "{}") }.getOrDefault(JSONObject())
        o.put(today.toString(), JSONArray(ids))
        // Keep a week.
        o.keys().asSequence().toList().forEach { d -> if (runCatching { LocalDate.parse(d) < today.minusDays(7) }.getOrDefault(true)) o.remove(d) }
        p.edit().putString("shown", o.toString()).apply()
    }

    /** Today's rows, filled. The plan is made once a day (or per shuffle); filling uses TMDB each time. */
    suspend fun today(): List<DoseRow> = preview?.also { lastTaste = previewTaste } ?: withContext(Dispatchers.IO) {
        stale = false
        if (tmdbKey() == null) {
            trouble = Trouble.NoKey
            problem = "This build of the app has no TMDB key, so there's nothing to fill the rows with. Add TMDB_API_KEY to the GitHub repository's Actions secrets, then update the app."
            return@withContext lastGood().also { stale = it.isNotEmpty() }
        }
        problem = null
        trouble = Trouble.None
        calls.set(0)
        failures.set(0)
        refused.set(0)
        keyRefused = false
        val rows = lock.withLock {
            val today = LocalDate.now()
            val iso = today.toString()
            val reroll = rerollToday()
            val saved = runCatching { DayPlan.fromJson(Json.parseToJsonElement(prefs()?.getString("plan", "") ?: "") as? JsonObject) }.getOrNull()
            val taste = taste()
            if (taste.favourites.isEmpty() && taste.genres.isEmpty()) trouble = Trouble.NoHistory
            val plan = if (saved != null && saved.dateIso == iso && saved.reroll == reroll) saved else {
                val aiRows = aiRows(taste, iso, today.year, recentTitles())
                val rows = DailyPlanner.plan(iso, today.year, taste, recentlyShown(today), feedback(), extra = aiRows, reroll = reroll)
                DayPlan(iso, reroll, rows).also { p ->
                    prefs()?.edit()?.putString("plan", p.toJson().toString())?.apply()
                    rememberShown(today, p.rows.map { it.id })
                }
            }
            coroutineScope {
                plan.rows.map { r -> async { runCatching { fill(r, taste, iso) }.getOrNull() } }.awaitAll().filterNotNull()
            } to taste
        }
        lastTaste = rows.second
        if (rows.first.isEmpty() && refused.get() > 0) {
            trouble = Trouble.NoKey
            keyRefused = true
            problem = "TMDB refused this build's key. Check the TMDB_API_KEY secret on GitHub (the short API key, not the read access token), then update the app."
            return@withContext lastGood().also { stale = it.isNotEmpty() }
        }
        if (rows.first.isEmpty() && calls.get() > 0 && failures.get() * 2 >= calls.get()) {
            // TMDB couldn't be reached: show the last good day rather than nothing.
            trouble = Trouble.Offline
            problem = "Can't reach TMDB right now."
            return@withContext lastGood().also { stale = it.isNotEmpty() }
        }
        if (rows.first.isNotEmpty()) keepGood(rows.first)
        rows.first
    }

    /** The taste the rows were made from (for choosing the day's three picks). */
    @Volatile var lastTaste: Taste = Taste()
        private set

    private fun keepGood(rows: List<DoseRow>) {
        val a = JSONArray()
        rows.forEach { r ->
            a.put(JSONObject().put("recipe", r.recipe.toJson().toString()).put("items", JSONArray(r.items.map { f ->
                JSONObject().put("id", f.tmdbId).put("type", f.type).put("title", f.title).put("poster", f.poster ?: "").put("backdrop", f.backdrop ?: "")
                    .put("overview", f.overview).put("rating", f.rating).put("year", f.year ?: 0).put("genres", JSONArray(f.genres))
            })))
        }
        prefs()?.edit()?.putString("lastGood", a.toString())?.apply()
    }

    private fun lastGood(): List<DoseRow> = runCatching {
        val a = JSONArray(prefs()?.getString("lastGood", "[]") ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            val recipe = RowRecipe.fromJson(Json.parseToJsonElement(o.getString("recipe")) as JsonObject) ?: return@mapNotNull null
            val items = o.getJSONArray("items").let { it2 ->
                (0 until it2.length()).map { k ->
                    val f = it2.getJSONObject(k)
                    Found(
                        f.optInt("id"), f.optString("type"), f.optString("title"), f.optString("poster").ifBlank { null }, f.optString("backdrop").ifBlank { null },
                        f.optString("overview"), f.optDouble("rating", 0.0), f.optInt("year").takeIf { y -> y > 0 },
                        f.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.optInt(it) } }.orEmpty(),
                    )
                }
            }
            DoseRow(recipe, items)
        }
    }.getOrDefault(emptyList())

    // ------------------------------------------------------------------------------------ saving to your Library

    private fun library() = app?.let { runCatching { dagger.hilt.android.EntryPointAccessors.fromApplication(it, Deps::class.java).library() }.getOrNull() }

    /** Whether a title is in your Nuvio Library. */
    fun savedFlow(imdb: String, type: String): kotlinx.coroutines.flow.Flow<Boolean> =
        (if (preview != null) null else library()?.isInLibrary(imdb, type)) ?: kotlinx.coroutines.flow.flowOf(false)

    /** Adds the title to your Nuvio Library, or takes it out. */
    suspend fun toggleSave(f: Found, imdb: String, type: String) {
        val lib = library() ?: return
        lib.toggleDefault(
            com.nuvio.tv.domain.model.LibraryEntryInput(
                itemId = imdb, itemType = type, title = f.title, year = f.year, imdbId = imdb, tmdbId = f.tmdbId,
                poster = f.poster, background = f.backdrop, description = f.overview.ifBlank { null },
                releaseInfo = f.year?.toString(), genres = f.genres.mapNotNull { Genres.movieNames[it] },
            ),
        )
    }

    private fun recentTitles(): List<String> {
        val o = runCatching { JSONObject(prefs()?.getString("titles", "{}") ?: "{}") }.getOrDefault(JSONObject())
        return o.keys().asSequence().toList().takeLast(20)
    }

    private suspend fun fill(r: RowRecipe, taste: Taste, iso: String): DoseRow? {
        val key = tmdbKey() ?: return null
        val found: List<Found> = if (r.similarTo != null) {
            val t = if (r.type == "tv") "tv" else "movie"
            results(get("https://api.themoviedb.org/3/$t/${r.similarTo}/recommendations?api_key=$key&page=1"), r.type)
        } else {
            val keywordIds = r.keywords.mapNotNull { keywordId(it) }
            if (r.keywords.isNotEmpty() && keywordIds.isEmpty()) return null // the row is about those keywords
            val params = r.discoverParams(keywordIds) ?: return null
            val q = params.entries.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
            val t = if (r.type == "tv") "tv" else "movie"
            // Two pages, mixed by the day, so a row feels new even when it comes back.
            (1..2).flatMap { page -> results(get("https://api.themoviedb.org/3/discover/$t?api_key=$key&$q&page=$page"), r.type) }
                .shuffled(java.util.Random(DailyPlanner.seedOf(iso + r.id)))
        }
        val kept = r.keep(found, taste)
        if (kept.isEmpty()) return null
        // Remember titles for the AI's "don't repeat" list.
        prefs()?.let { p ->
            val o = runCatching { JSONObject(p.getString("titles", "{}") ?: "{}") }.getOrDefault(JSONObject())
            o.put(r.title, iso)
            while (o.length() > 40) o.remove(o.keys().next())
            p.edit().putString("titles", o.toString()).apply()
        }
        return DoseRow(r, kept)
    }

    private fun results(json: JSONObject?, type: String): List<Found> {
        val a = json?.optJSONArray("results") ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            val date = o.optString(if (type == "tv") "first_air_date" else "release_date")
            Found(
                tmdbId = o.optInt("id"),
                type = type,
                title = o.optString(if (type == "tv") "name" else "title"),
                poster = o.optString("poster_path").takeIf { it.startsWith("/") }?.let { IMG + "w342" + it },
                backdrop = o.optString("backdrop_path").takeIf { it.startsWith("/") }?.let { IMG + "w780" + it },
                overview = o.optString("overview"),
                rating = o.optDouble("vote_average", 0.0),
                year = date.take(4).toIntOrNull(),
                genres = o.optJSONArray("genre_ids")?.let { g -> (0 until g.length()).map { g.optInt(it) } }.orEmpty(),
            )
        }
    }

    private val keywordCache = HashMap<String, Int?>()

    private fun keywordId(name: String): Int? {
        keywordCache[name]?.let { return it }
        val saved = shared()?.getInt("kw:$name", 0) ?: 0
        if (saved > 0) return saved.also { keywordCache[name] = it }
        val key = tmdbKey() ?: return null
        val a = get("https://api.themoviedb.org/3/search/keyword?api_key=$key&query=" + URLEncoder.encode(name, "UTF-8"))?.optJSONArray("results")
        val list = a?.let { (0 until it.length()).mapNotNull { i -> it.optJSONObject(i) } }.orEmpty()
        val id = (list.firstOrNull { it.optString("name").equals(name, true) } ?: list.firstOrNull())?.optInt("id")?.takeIf { it > 0 }
        keywordCache[name] = id
        id?.let { shared()?.edit()?.putInt("kw:$name", it)?.apply() }
        return id
    }

    private fun get(url: String): JSONObject? {
        calls.incrementAndGet()
        return runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (r.code == 401) refused.incrementAndGet()
                if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()) else null
            }
        }.onFailure { failures.incrementAndGet() }.getOrNull()
    }

    // ------------------------------------------------------------------------------------ your taste

    /** What you've watched on this profile (newest first), described by TMDB. Lookups are cached. */
    private suspend fun taste(): Taste {
        val context = app ?: return Taste()
        val repo = runCatching { dagger.hilt.android.EntryPointAccessors.fromApplication(context, Deps::class.java).watchProgress() }.getOrNull() ?: return Taste()
        val progress = withTimeoutOrNull(5_000) { repo.allProgress.first() }.orEmpty()
        val watched = withTimeoutOrNull(3_000) { repo.watchedItems.first() }.orEmpty()
        val now = System.currentTimeMillis()
        data class Entry(val imdb: String, val type: String, val finished: Boolean, val at: Long)
        val entries = LinkedHashMap<String, Entry>()
        progress.sortedByDescending { it.lastWatched }.forEach { p ->
            val done = p.duration > 0 && p.position >= p.duration * 0.85
            val prev = entries[p.contentId]
            if (prev == null) entries[p.contentId] = Entry(p.contentId, p.contentType, done || p.season != null, p.lastWatched)
        }
        watched.forEach { w -> if (w.contentId !in entries) entries[w.contentId] = Entry(w.contentId, w.contentType, true, w.watchedAt) }
        val recent = entries.values.filter { it.imdb.startsWith("tt") }.sortedByDescending { it.at }.take(60)
        val seen = recent.mapNotNull { e ->
            val d = describe(e.imdb) ?: return@mapNotNull null
            Seen(d.type, d.id, d.title, d.genres, d.year, d.countries, d.language, e.finished, (now - e.at).coerceAtLeast(0L) / 86_400_000.0)
        }
        return Taste.from(seen)
    }

    private data class Described(val type: String, val id: Int, val title: String, val genres: List<Int>, val year: Int?, val countries: List<String>, val language: String?)

    /** TMDB's description of an IMDb title (cached for good). */
    private fun describe(imdb: String): Described? {
        val p = shared() ?: return null
        p.getString("tm:$imdb", null)?.let { s -> return runCatching { parseDescribed(JSONObject(s)) }.getOrNull() }
        val key = tmdbKey() ?: return null
        val j = get("https://api.themoviedb.org/3/find/$imdb?api_key=$key&external_source=imdb_id") ?: return null
        val movie = j.optJSONArray("movie_results")?.optJSONObject(0)
        val tv = j.optJSONArray("tv_results")?.optJSONObject(0)
        val o = movie ?: tv ?: return null
        val type = if (movie != null) "movie" else "tv"
        val saved = JSONObject()
            .put("type", type).put("id", o.optInt("id"))
            .put("title", o.optString(if (type == "tv") "name" else "title"))
            .put("genres", o.optJSONArray("genre_ids") ?: JSONArray())
            .put("year", o.optString(if (type == "tv") "first_air_date" else "release_date").take(4).toIntOrNull() ?: 0)
            .put("countries", o.optJSONArray("origin_country") ?: JSONArray())
            .put("lang", o.optString("original_language"))
        p.edit().putString("tm:$imdb", saved.toString()).apply()
        return parseDescribed(saved)
    }

    private fun parseDescribed(o: JSONObject) = Described(
        type = o.optString("type"),
        id = o.optInt("id"),
        title = o.optString("title"),
        genres = o.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.optInt(it) } }.orEmpty(),
        year = o.optInt("year").takeIf { it > 0 },
        countries = o.optJSONArray("countries")?.let { g -> (0 until g.length()).map { g.optString(it) } }.orEmpty(),
        language = o.optString("lang").ifBlank { null },
    )

    // ------------------------------------------------------------------------------------ Gemini (optional)

    private suspend fun aiRows(taste: Taste, iso: String, year: Int, avoid: List<String>): List<RowRecipe> {
        val key = aiKey ?: return emptyList<RowRecipe>().also { aiProblem = null }
        val prompt = DoseAi.prompt(taste, iso, year, avoid)
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 1.0))
            .toString()
        for (model in listOf("gemini-flash-latest", "gemini-2.5-flash", "gemini-2.0-flash")) {
            val result = runCatching {
                val request = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                    .header("x-goog-api-key", key)
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(request).execute().use { r ->
                    val text = r.body?.string().orEmpty()
                    if (r.code == 404) return@use null // try the next model name
                    if (!r.isSuccessful) error(if (r.code == 400 || r.code == 403) "Gemini refused the key" else "Gemini HTTP ${r.code}")
                    JSONObject(text).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
                }
            }
            result.exceptionOrNull()?.let { e ->
                aiProblem = e.message
                Log.w(TAG, "AI rows failed: ${e.message}")
                return emptyList()
            }
            val text = result.getOrNull() ?: continue
            val rows = DoseAi.parse(text, year)
            aiProblem = if (rows.isEmpty()) "Gemini's rows didn't fit, so today uses built-in rows" else null
            return rows
        }
        aiProblem = "Couldn't find a Gemini model for this key"
        return emptyList()
    }

    // ------------------------------------------------------------------------------------ opening a title

    private val details = HashMap<String, DoseDetail>()

    /** Running time, title logo and genre names for the big card. */
    suspend fun detail(f: Found): DoseDetail = if (preview != null) DoseDetail(97, null, f.genres.mapNotNull { Genres.movieNames[it] }) else withContext(Dispatchers.IO) {
        val id = "${f.type}:${f.tmdbId}"
        details[id]?.let { return@withContext it }
        val key = tmdbKey()
        val t = if (f.type == "tv") "tv" else "movie"
        val j = key?.let { get("https://api.themoviedb.org/3/$t/${f.tmdbId}?api_key=$it&append_to_response=images&include_image_language=en,null") }
        val runtime = j?.optInt("runtime")?.takeIf { it > 0 } ?: j?.optJSONArray("episode_run_time")?.optInt(0)?.takeIf { it > 0 }
        val logos = j?.optJSONObject("images")?.optJSONArray("logos")
        val logo = logos?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.sortedByDescending { if (it.optString("iso_639_1") == "en") 1 else 0 }.firstOrNull() }
            ?.optString("file_path")?.takeIf { it.startsWith("/") }?.let { IMG + "w500" + it }
        val names = f.genres.map { if (f.type == "tv") Genres.fromTv(it) else it }.mapNotNull { Genres.movieNames[it] }.distinct()
        DoseDetail(runtime, logo, names).also { details[id] = it }
    }

    /** The IMDb id and Nuvio type for a title, so Nuvio can open its page. */
    suspend fun imdbFor(f: Found): Pair<String, String>? = if (preview != null) "tt0000000" to (if (f.type == "tv") "series" else "movie") else withContext(Dispatchers.IO) {
        val key = tmdbKey() ?: return@withContext null
        val t = if (f.type == "tv") "tv" else "movie"
        val imdb = get("https://api.themoviedb.org/3/$t/${f.tmdbId}/external_ids?api_key=$key")?.optString("imdb_id")?.takeIf { it.startsWith("tt") }
        imdb?.let { it to (if (f.type == "tv") "series" else "movie") }
    }
}
