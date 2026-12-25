package com.nuvio.dailydose

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.math.exp
import kotlin.math.min

/*
 * Your Daily Dose: new rows of movies and shows to discover every day.
 *
 * This file is copied unchanged into Nuvio Thor (composeApp commonMain) and Nuvio TV Thor (app main).
 * It has no Android code, no network and no clock: the apps pass in today's date, what you've watched
 * and what TMDB knows about it, and get back the rows to show and the TMDB queries that fill them.
 *
 * The rules:
 *  - The rows are chosen from the date, so they stay the same all day and match on every device.
 *  - Most rows lean on what you watch (genres, decades, places, languages, recent favourites);
 *    one or two each day stretch a little further, so it doesn't turn into the same five genres.
 *  - A row is a recipe, not a list of titles: TMDB fills it, so every title really fits the row.
 *  - Rows an AI suggests (optional) are checked against fixed genres, years, countries and languages;
 *    anything that doesn't fit is dropped and a built-in row takes its place.
 */

// ================================================================================================ genres

object Genres {
    // TMDB's movie genre ids. Show genres are mapped onto these for your taste, and back for queries.
    const val ACTION = 28
    const val ADVENTURE = 12
    const val ANIMATION = 16
    const val COMEDY = 35
    const val CRIME = 80
    const val DOCUMENTARY = 99
    const val DRAMA = 18
    const val FAMILY = 10751
    const val FANTASY = 14
    const val HISTORY = 36
    const val HORROR = 27
    const val MUSIC = 10402
    const val MYSTERY = 9648
    const val ROMANCE = 10749
    const val SCIFI = 878
    const val THRILLER = 53
    const val WAR = 10752
    const val WESTERN = 37

    val movieNames: Map<Int, String> = mapOf(
        ACTION to "Action", ADVENTURE to "Adventure", ANIMATION to "Animation", COMEDY to "Comedy", CRIME to "Crime",
        DOCUMENTARY to "Documentary", DRAMA to "Drama", FAMILY to "Family", FANTASY to "Fantasy", HISTORY to "History",
        HORROR to "Horror", MUSIC to "Music", MYSTERY to "Mystery", ROMANCE to "Romance", SCIFI to "Science Fiction",
        THRILLER to "Thriller", WAR to "War", WESTERN to "Western",
    )

    private val aliases: Map<String, Int> = buildMap {
        movieNames.forEach { (id, name) -> put(name.lowercase(), id) }
        put("sci-fi", SCIFI); put("scifi", SCIFI); put("sci fi", SCIFI); put("science-fiction", SCIFI)
        put("action & adventure", ACTION); put("sci-fi & fantasy", SCIFI); put("war & politics", WAR)
        put("animated", ANIMATION); put("anime", ANIMATION); put("cartoon", ANIMATION)
        put("comedies", COMEDY); put("horror movies", HORROR); put("documentaries", DOCUMENTARY); put("docs", DOCUMENTARY)
        put("musical", MUSIC); put("kids", FAMILY); put("suspense", THRILLER); put("noir", CRIME); put("detective", MYSTERY)
        put("historical", HISTORY); put("romantic", ROMANCE); put("war film", WAR)
    }

    /** A genre's movie id from its name as a person or an AI would write it; null when unknown. */
    fun idOf(name: String?): Int? = name?.trim()?.lowercase()?.let { aliases[it] }

    /** Show genre ids folded onto movie ids, so one taste covers both. */
    fun fromTv(id: Int): Int = when (id) {
        10759 -> ACTION
        10765 -> SCIFI
        10768 -> WAR
        10762 -> FAMILY
        10764, 10767, 10763, 10766 -> -1 // reality, talk, news, soap: not part of taste
        else -> id
    }

    /** The show genre for a movie genre, or null when shows don't have one (horror, thriller…). */
    fun toTv(id: Int): Int? = when (id) {
        ACTION, ADVENTURE -> 10759
        SCIFI, FANTASY -> 10765
        WAR, HISTORY -> 10768
        ANIMATION, COMEDY, CRIME, DOCUMENTARY, DRAMA, FAMILY, MYSTERY, WESTERN -> id
        else -> null
    }
}

// ================================================================================================ taste

/** Something you watched, as TMDB describes it. [ageDays] is how long ago you last watched it. */
data class Seen(
    val type: String,
    val tmdbId: Int,
    val title: String,
    val genres: List<Int>,
    val year: Int?,
    val countries: List<String> = emptyList(),
    val language: String? = null,
    val finished: Boolean = true,
    val ageDays: Double = 0.0,
)

/** What you like, worked out from what you watch. Recent and finished titles count most. */
data class Taste(
    val genres: Map<Int, Double> = emptyMap(),
    val decades: Map<Int, Double> = emptyMap(),
    val countries: Map<String, Double> = emptyMap(),
    val languages: Map<String, Double> = emptyMap(),
    val seenMovies: Set<Int> = emptySet(),
    val seenShows: Set<Int> = emptySet(),
    val showShare: Double = 0.3,
    /** Recent favourites, newest first: for "Because you watched" and the AI's summary. */
    val favourites: List<Seen> = emptyList(),
) {
    val isEmpty: Boolean get() = genres.isEmpty()

    /** How well a set of genres fits this taste, 0..1 (an even spread when nothing is known). */
    fun genreFit(ids: List<Int>): Double {
        if (ids.isEmpty()) return 0.35
        if (genres.isEmpty()) return 0.5
        val top = genres.values.maxOrNull() ?: return 0.5
        return ids.maxOf { (genres[it] ?: 0.0) / top }.coerceIn(0.0, 1.0)
    }

    fun topGenres(n: Int): List<Int> = genres.entries.sortedByDescending { it.value }.take(n).map { it.key }
    fun topDecade(): Int? = decades.maxByOrNull { it.value }?.key
    fun topLanguageOtherThanEnglish(): String? = languages.filterKeys { it != "en" }.maxByOrNull { it.value }?.takeIf { it.value >= 0.08 }?.key

    fun hasSeen(type: String, id: Int): Boolean = if (type == "tv") id in seenShows else id in seenMovies

    companion object {
        fun from(items: List<Seen>): Taste {
            if (items.isEmpty()) return Taste()
            val genres = HashMap<Int, Double>()
            val decades = HashMap<Int, Double>()
            val countries = HashMap<String, Double>()
            val languages = HashMap<String, Double>()
            var shows = 0.0
            var total = 0.0
            items.forEach { s ->
                // Halves about every six weeks; something you gave up on counts for less.
                val w = (if (s.finished) 1.0 else 0.45) * exp(-s.ageDays.coerceAtLeast(0.0) / 60.0)
                total += w
                if (s.type == "tv") shows += w
                val gs = s.genres.map { if (s.type == "tv") Genres.fromTv(it) else it }.filter { it > 0 }.distinct()
                gs.forEach { g -> genres[g] = (genres[g] ?: 0.0) + w / gs.size.coerceAtLeast(1) }
                s.year?.let { y -> val d = y / 10 * 10; decades[d] = (decades[d] ?: 0.0) + w }
                s.countries.take(2).forEach { c -> countries[c.uppercase()] = (countries[c.uppercase()] ?: 0.0) + w }
                s.language?.lowercase()?.let { l -> languages[l] = (languages[l] ?: 0.0) + w }
            }
            fun <K> norm(m: Map<K, Double>): Map<K, Double> { val sum = m.values.sum(); return if (sum <= 0) emptyMap() else m.mapValues { it.value / sum } }
            return Taste(
                genres = norm(genres),
                decades = norm(decades),
                countries = norm(countries),
                languages = norm(languages),
                seenMovies = items.filter { it.type == "movie" }.map { it.tmdbId }.toSet(),
                seenShows = items.filter { it.type == "tv" }.map { it.tmdbId }.toSet(),
                showShare = if (total > 0) shows / total else 0.3,
                favourites = items.filter { it.finished }.sortedBy { it.ageDays }.take(12),
            )
        }
    }
}

// ================================================================================================ rows

/**
 * One row: its name, why you're seeing it, and the TMDB query that fills it. Genre ids are movie ids
 * (converted for shows). [keywords] are names, looked up on TMDB by the app; any one of them may match.
 * [similarTo] makes it a "Because you watched" row (TMDB's recommendations for that title).
 */
data class RowRecipe(
    val id: String,
    val title: String,
    val why: String,
    val type: String = "movie",
    val genres: List<Int> = emptyList(),
    val anyGenres: List<Int> = emptyList(),
    val withoutGenres: List<Int> = emptyList(),
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val keywords: List<String> = emptyList(),
    val country: String? = null,
    val language: String? = null,
    val minRating: Double = 6.5,
    val minVotes: Int = 250,
    val maxVotes: Int? = null,
    val minRuntime: Int? = null,
    val maxRuntime: Int? = null,
    val sort: String = "vote_count.desc",
    val similarTo: Int? = null,
    val source: String = "built-in",
) {
    /** The genres this row is about, for matching it to your taste. */
    val tags: List<Int> get() = (genres + anyGenres).distinct()

    /**
     * The TMDB /discover query for this row (without the key or page). [keywordIds] are the TMDB ids of
     * [keywords], looked up by the app. Null when the row can't be asked for this way (a show row whose
     * genres have no show equivalent).
     */
    fun discoverParams(keywordIds: List<Int> = emptyList()): Map<String, String>? {
        val tv = type == "tv"
        fun conv(ids: List<Int>): List<Int>? = if (!tv) ids else ids.map { Genres.toTv(it) ?: return null }.distinct()
        val all = conv(genres) ?: return null
        val any = if (tv) anyGenres.mapNotNull { Genres.toTv(it) }.distinct() else anyGenres
        val without = if (tv) withoutGenres.mapNotNull { Genres.toTv(it) } else withoutGenres
        val p = LinkedHashMap<String, String>()
        p["sort_by"] = sort
        p["include_adult"] = "false"
        p["vote_count.gte"] = minVotes.toString()
        p["vote_average.gte"] = minRating.toString()
        maxVotes?.let { p["vote_count.lte"] = it.toString() }
        // TMDB: comma = all of, pipe = any of.
        val withGenres = when {
            all.isNotEmpty() && any.isNotEmpty() -> null // TMDB can't mix; keep "all", filter "any" after
            all.isNotEmpty() -> all.joinToString(",")
            any.isNotEmpty() -> any.joinToString("|")
            else -> null
        }
        (withGenres ?: all.takeIf { it.isNotEmpty() }?.joinToString(","))?.let { p["with_genres"] = it }
        if (without.isNotEmpty()) p["without_genres"] = without.joinToString(",")
        val dateKey = if (tv) "first_air_date" else "primary_release_date"
        yearFrom?.let { p["$dateKey.gte"] = "$it-01-01" }
        yearTo?.let { p["$dateKey.lte"] = "$it-12-31" }
        if (keywordIds.isNotEmpty()) p["with_keywords"] = keywordIds.joinToString("|")
        country?.let { p["with_origin_country"] = it }
        language?.let { p["with_original_language"] = it }
        minRuntime?.let { p["with_runtime.gte"] = it.toString() }
        maxRuntime?.let { p["with_runtime.lte"] = it.toString() }
        return p
    }

    /** Titles TMDB found that really fit: any-of genres (when mixed with all-of), not seen, enough of them. */
    fun keep(results: List<Found>, taste: Taste, min: Int = 8, max: Int = 20): List<Found> {
        val anyIds = if (type == "tv") anyGenres.mapNotNull { Genres.toTv(it) } else anyGenres
        val needAny = genres.isNotEmpty() && anyIds.isNotEmpty()
        val out = results
            .asSequence()
            .filter { !taste.hasSeen(type, it.tmdbId) }
            .filter { !needAny || it.genres.any { g -> g in anyIds } }
            .filter { it.poster != null }
            .distinctBy { it.tmdbId }
            .take(max)
            .toList()
        return if (out.size >= min) out else emptyList()
    }

    fun toJson(): JsonObject = buildJsonObject {
        put("id", id); put("title", title); put("why", why); put("type", type)
        if (genres.isNotEmpty()) put("genres", ints(genres))
        if (anyGenres.isNotEmpty()) put("anyGenres", ints(anyGenres))
        if (withoutGenres.isNotEmpty()) put("withoutGenres", ints(withoutGenres))
        yearFrom?.let { put("yearFrom", it) }
        yearTo?.let { put("yearTo", it) }
        if (keywords.isNotEmpty()) put("keywords", buildJsonArray { keywords.forEach { add(JsonPrimitive(it)) } })
        country?.let { put("country", it) }
        language?.let { put("language", it) }
        put("minRating", minRating); put("minVotes", minVotes)
        maxVotes?.let { put("maxVotes", it) }
        minRuntime?.let { put("minRuntime", it) }
        maxRuntime?.let { put("maxRuntime", it) }
        put("sort", sort)
        similarTo?.let { put("similarTo", it) }
        put("source", source)
    }

    companion object {
        private fun ints(list: List<Int>) = buildJsonArray { list.forEach { add(JsonPrimitive(it)) } }

        fun fromJson(o: JsonObject): RowRecipe? {
            fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
            fun n(k: String) = (o[k] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }
            fun d(k: String) = (o[k] as? JsonPrimitive)?.doubleOrNull
            fun ints(k: String) = (o[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.longOrNull?.toInt() }.orEmpty()
            return RowRecipe(
                id = s("id") ?: return null,
                title = s("title") ?: return null,
                why = s("why") ?: "",
                type = s("type") ?: "movie",
                genres = ints("genres"),
                anyGenres = ints("anyGenres"),
                withoutGenres = ints("withoutGenres"),
                yearFrom = n("yearFrom")?.toInt(),
                yearTo = n("yearTo")?.toInt(),
                keywords = (o["keywords"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty(),
                country = s("country"),
                language = s("language"),
                minRating = d("minRating") ?: 6.5,
                minVotes = n("minVotes")?.toInt() ?: 250,
                maxVotes = n("maxVotes")?.toInt(),
                minRuntime = n("minRuntime")?.toInt(),
                maxRuntime = n("maxRuntime")?.toInt(),
                sort = s("sort") ?: "vote_count.desc",
                similarTo = n("similarTo")?.toInt(),
                source = s("source") ?: "built-in",
            )
        }
    }
}

/** A title TMDB returned for a row. */
data class Found(
    val tmdbId: Int,
    val type: String,
    val title: String,
    val poster: String?,
    val backdrop: String?,
    val overview: String,
    val rating: Double,
    val year: Int?,
    val genres: List<Int>,
)

// ================================================================================================ the built-in rows

/** Rows written by hand: each a name, a reason and a recipe. [year] is this year, for "recent" rows. */
object RowBook {
    fun all(year: Int): List<RowRecipe> = listOf(
        // Crime and mystery
        RowRecipe("nyc-crime-80s-90s", "Gritty New York Crime, 1980–1999", "Street-level crime from the city's roughest years", genres = listOf(Genres.CRIME), yearFrom = 1980, yearTo = 1999, keywords = listOf("new york city")),
        RowRecipe("heists-gone-wrong", "Heists Where Everything Goes Wrong", "Perfect plans, imperfect crews", genres = listOf(Genres.CRIME), keywords = listOf("heist", "robbery")),
        RowRecipe("true-crime-stories", "Based on Real Crimes", "Crime stories that actually happened", genres = listOf(Genres.CRIME), keywords = listOf("based on true story", "true crime")),
        RowRecipe("mafia", "Made Men", "The mob, from the inside", genres = listOf(Genres.CRIME), keywords = listOf("mafia", "organized crime", "gangster")),
        RowRecipe("neo-noir", "Neo-Noir After Dark", "Rain, neon and bad decisions", anyGenres = listOf(Genres.CRIME, Genres.THRILLER), keywords = listOf("neo-noir")),
        RowRecipe("serial-killers", "Hunting a Killer", "Detectives on the trail of a serial killer", anyGenres = listOf(Genres.CRIME, Genres.THRILLER), keywords = listOf("serial killer")),
        RowRecipe("conspiracies", "Conspiracies and Cover-Ups", "Someone doesn't want this getting out", genres = listOf(Genres.THRILLER), keywords = listOf("conspiracy", "cover-up")),
        RowRecipe("whodunits", "Whodunits", "Clues, suspects and a twist", genres = listOf(Genres.MYSTERY), keywords = listOf("whodunit", "murder mystery")),
        RowRecipe("bw-mysteries", "Black-and-White Mysteries", "Classic suspense before color", genres = listOf(Genres.MYSTERY), yearTo = 1959, minVotes = 120),
        RowRecipe("courtroom", "Courtroom Drama", "Everything comes down to the verdict", genres = listOf(Genres.DRAMA), keywords = listOf("courtroom", "trial")),
        RowRecipe("prison-breaks", "Prison Breaks", "Getting out is the whole story", keywords = listOf("prison escape", "prison")),
        RowRecipe("spies", "Spies and Double Agents", "Trust no one", genres = listOf(Genres.THRILLER), keywords = listOf("spy", "espionage")),
        RowRecipe("revenge", "Revenge Thrillers", "Payback, served cold", genres = listOf(Genres.THRILLER), keywords = listOf("revenge")),
        RowRecipe("psych-thrillers", "Psychological Thrillers", "Nothing is what it seems", genres = listOf(Genres.THRILLER), keywords = listOf("psychological thriller")),
        RowRecipe("unexplained", "The Unexplained", "Mysteries nobody can quite explain", anyGenres = listOf(Genres.MYSTERY, Genres.THRILLER, Genres.HORROR), keywords = listOf("paranormal", "supernatural", "unexplained")),
        // Action and adventure
        RowRecipe("90s-action", "'90s Action Blockbusters", "Big explosions, bigger one-liners", genres = listOf(Genres.ACTION), yearFrom = 1990, yearTo = 1999, sort = "popularity.desc"),
        RowRecipe("car-chases", "Floor It", "The best car chases on film", genres = listOf(Genres.ACTION), keywords = listOf("car chase")),
        RowRecipe("martial-arts", "Kung Fu Cinema", "Fists, kicks and choreography", genres = listOf(Genres.ACTION), keywords = listOf("martial arts", "kung fu")),
        RowRecipe("survival", "Survival", "Against the odds and the elements", keywords = listOf("survival")),
        RowRecipe("disasters", "Disaster Movies", "When the world falls apart", genres = listOf(Genres.ACTION), keywords = listOf("natural disaster", "disaster")),
        RowRecipe("war-stories", "War Stories", "On the front line", genres = listOf(Genres.WAR)),
        RowRecipe("westerns", "Westerns Worth the Ride", "Dust, duels and the frontier", genres = listOf(Genres.WESTERN), minVotes = 150),
        // Sci-fi, fantasy and horror
        RowRecipe("mind-benders", "Mind-Bending Sci-Fi", "Films that mess with your head", genres = listOf(Genres.SCIFI), keywords = listOf("time travel", "alternate reality", "dystopia")),
        RowRecipe("time-loops", "Time Loops and Time Travel", "Again. And again. And again.", keywords = listOf("time loop", "time travel")),
        RowRecipe("space", "Lost in Space", "Adventures beyond Earth", genres = listOf(Genres.SCIFI), keywords = listOf("space", "outer space", "astronaut")),
        RowRecipe("robots-ai", "Robots and AI", "When the machines start thinking", genres = listOf(Genres.SCIFI), keywords = listOf("artificial intelligence", "robot", "android")),
        RowRecipe("fantasy-epics", "Fantasy Epics", "Swords, sorcery and big quests", genres = listOf(Genres.FANTASY), minRating = 7.0),
        RowRecipe("80s-horror", "'80s Horror Classics", "Practical effects and pure dread", genres = listOf(Genres.HORROR), yearFrom = 1980, yearTo = 1989, minRating = 6.2),
        RowRecipe("modern-horror", "Horror That Gets Under Your Skin", "Recent horror worth losing sleep over", genres = listOf(Genres.HORROR), yearFrom = year - 10, minRating = 6.5),
        RowRecipe("zombies", "Zombie Apocalypse", "The dead won't stay down", genres = listOf(Genres.HORROR), keywords = listOf("zombie")),
        RowRecipe("found-footage", "Found Footage", "Shaky cameras, real fear", genres = listOf(Genres.HORROR), keywords = listOf("found footage"), minRating = 5.8),
        RowRecipe("vacations-wrong", "Vacations Gone Wrong", "Should have stayed home", anyGenres = listOf(Genres.HORROR, Genres.THRILLER), keywords = listOf("vacation", "holiday", "trip")),
        RowRecipe("short-scary", "Short and Scary", "Horror in under 95 minutes", genres = listOf(Genres.HORROR), maxRuntime = 95),
        // Comedy, drama and the rest
        RowRecipe("feel-good", "Feel-Good Comedies", "Guaranteed to lift your mood", genres = listOf(Genres.COMEDY), withoutGenres = listOf(Genres.HORROR, Genres.THRILLER, Genres.CRIME)),
        RowRecipe("romcoms", "Romantic Comedies", "Meet-cutes and happy endings", genres = listOf(Genres.COMEDY, Genres.ROMANCE)),
        RowRecipe("buddy-comedy", "Buddy Comedies", "Two mismatched partners, one job", genres = listOf(Genres.COMEDY), keywords = listOf("buddy comedy", "buddy cop")),
        RowRecipe("coming-of-age", "Coming of Age", "Growing up, the hard way", genres = listOf(Genres.DRAMA), keywords = listOf("coming of age")),
        RowRecipe("sports-underdogs", "Sports Underdogs", "Nobody thought they'd make it", genres = listOf(Genres.DRAMA), keywords = listOf("sports", "underdog")),
        RowRecipe("music-lives", "Music Lives", "Stories of the music and the people behind it", genres = listOf(Genres.MUSIC), keywords = listOf("biography", "musician")),
        RowRecipe("road-trips", "Road Trips", "Life happens between places", keywords = listOf("road trip")),
        RowRecipe("family-night", "Family Movie Night", "Something everyone can watch", genres = listOf(Genres.FAMILY), minRating = 6.8),
        RowRecipe("animation-classics", "Animation for Grown-Ups Too", "Animated films with real heart", genres = listOf(Genres.ANIMATION), minRating = 7.2),
        RowRecipe("docs", "Documentaries You Can't Stop Watching", "Real stories, stranger than fiction", genres = listOf(Genres.DOCUMENTARY), minRating = 7.0, minVotes = 150),
        RowRecipe("history", "History Comes Alive", "Big moments, retold", genres = listOf(Genres.HISTORY)),
        // Time, length and places
        RowRecipe("under-90", "Under 90 Minutes, Over 7 Stars", "Great films that won't keep you up late", maxRuntime = 90, minRating = 7.0),
        RowRecipe("epics", "Long Epics Worth Every Minute", "For when you've got the whole evening", minRuntime = 150, minRating = 7.5, minVotes = 1000),
        RowRecipe("hidden-gems", "Hidden Gems", "Loved by the few who found them", minRating = 7.2, minVotes = 120, maxVotes = 2000),
        RowRecipe("this-decade", "This Decade's Best", "The standouts of the last ten years", yearFrom = year - 9, minRating = 7.3, minVotes = 1500),
        RowRecipe("cult-classics", "Cult Classics", "Midnight-movie favorites", keywords = listOf("cult film")),
        RowRecipe("set-in-nyc", "New York, New York", "Movies that couldn't be set anywhere else", keywords = listOf("new york city", "manhattan, new york city")),
        RowRecipe("korean-thrillers", "Korean Thrillers", "Twisty, tense and beautifully made", genres = listOf(Genres.THRILLER), language = "ko", minVotes = 150),
        RowRecipe("japanese-animation", "Japanese Animated Films", "From Ghibli and beyond", genres = listOf(Genres.ANIMATION), language = "ja", minVotes = 150),
        RowRecipe("french-crime", "French Crime", "Cool, stylish and morally grey", genres = listOf(Genres.CRIME), language = "fr", minVotes = 100),
        RowRecipe("hong-kong-action", "Hong Kong Action", "Bullets, ballet and stunt work", genres = listOf(Genres.ACTION), country = "HK", minVotes = 100),
        // Shows
        RowRecipe("tv-crime", "Crime Shows to Binge", "One more episode, then bed", type = "tv", genres = listOf(Genres.CRIME), minRating = 7.8, minVotes = 300),
        RowRecipe("tv-mystery", "Mystery Series", "Every episode, another clue", type = "tv", genres = listOf(Genres.MYSTERY), minRating = 7.5, minVotes = 200),
        RowRecipe("tv-british-comedy", "British Comedy TV", "Dry, silly and very British", type = "tv", genres = listOf(Genres.COMEDY), country = "GB", minRating = 7.2, minVotes = 100),
        RowRecipe("tv-anime", "Anime Series", "Japan's best animated series", type = "tv", genres = listOf(Genres.ANIMATION), language = "ja", minRating = 7.8, minVotes = 200),
        RowRecipe("tv-scifi", "Sci-Fi and Fantasy Series", "Worlds you'll want to stay in", type = "tv", genres = listOf(Genres.SCIFI), minRating = 7.6, minVotes = 300),
        RowRecipe("tv-docuseries", "Docuseries", "True stories told over several episodes", type = "tv", genres = listOf(Genres.DOCUMENTARY), minRating = 7.6, minVotes = 80),
        RowRecipe("tv-sitcoms", "Comfort Sitcoms", "Easy to put on, hard to turn off", type = "tv", genres = listOf(Genres.COMEDY), minRating = 7.6, minVotes = 500),
    )
}

// ================================================================================================ the day's plan

/** Your reactions to rows: more like a row, or not for you (which keeps it away for a while). */
data class Feedback(val liked: Set<String> = emptySet(), val disliked: Set<String> = emptySet(), val likedGenres: Map<Int, Int> = emptyMap())

object DailyPlanner {
    /** A seed from today's date (and an optional reroll), the same on every device. */
    fun seedOf(dateIso: String, reroll: Int = 0): Long {
        var h = -0x340d631b7bdddcdbL // FNV-1a 64
        ("$dateIso#$reroll").forEach { c -> h = (h xor c.code.toLong()) * 0x100000001b3L }
        return h
    }

    /** SplitMix64: well-mixed numbers from the day's seed, so neighbouring days don't look alike. */
    private class Rng(seed: Long) {
        private var s = seed
        fun next(): Double {
            s += -0x61c8864680b583ebL
            var z = s
            z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
            z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
            z = z xor (z ushr 31)
            return (z ushr 11).toDouble() / (1L shl 53).toDouble()
        }
    }

    /**
     * Today's rows: "Picked for You Today" first, then "Because you watched…" when there's a recent
     * favourite, then rows that fit your taste, with [stretch] rows that reach a little further mixed in.
     * Rows in [recentlyShown] (the last few days) and [Feedback.disliked] are left out while others remain.
     */
    fun plan(
        dateIso: String,
        year: Int,
        taste: Taste,
        recentlyShown: Set<String> = emptySet(),
        feedback: Feedback = Feedback(),
        extra: List<RowRecipe> = emptyList(),
        count: Int = 9,
        stretch: Int = 2,
        reroll: Int = 0,
    ): List<RowRecipe> {
        val rng = Rng(seedOf(dateIso, reroll))
        val out = ArrayList<RowRecipe>()
        out += pickedForYou(taste, year)
        because(taste, rng.next(), recentlyShown)?.let { out += it }
        out += extra.take(4)
        val pool = (taste.topDecade()?.let { listOfNotNull(decadeRow(taste, it)) }.orEmpty() + RowBook.all(year))
            .filter { it.id !in feedback.disliked && out.none { o -> o.id == it.id || o.title == it.title } }
        val fresh = pool.filter { it.id !in recentlyShown }.ifEmpty { pool }
        val wantShows = taste.showShare
        fun fit(r: RowRecipe): Double {
            var f = taste.genreFit(r.tags)
            if (r.id in feedback.liked) f += 0.35
            r.tags.forEach { g -> f += 0.08 * (feedback.likedGenres[g] ?: 0).coerceIn(-3, 3) }
            r.language?.let { l -> if ((taste.languages[l] ?: 0.0) > 0.05) f += 0.15 }
            r.country?.let { c -> if ((taste.countries[c] ?: 0.0) > 0.05) f += 0.1 }
            r.yearFrom?.let { from -> taste.topDecade()?.let { d -> if (d in from / 10 * 10..(r.yearTo ?: year)) f += 0.1 } }
            if (r.type == "tv") f *= 0.6 + wantShows else f *= 1.3 - wantShows * 0.6
            return f
        }
        val scored = fresh.map { it to fit(it) }
        val safeCount = (count - out.size - stretch).coerceAtLeast(0)
        // Taste first, with enough chance that the same favourites don't win every day.
        val safe = scored.map { (r, f) -> r to f * (0.55 + 0.9 * rng.next()) }.sortedByDescending { it.second }.take(safeCount).map { it.first }
        val rest = scored.filter { (r, _) -> r !in safe }
        // Stretch: rows outside your two favourite genres (but not ones far off your taste).
        val top = taste.topGenres(2).toSet()
        val outside = rest.filter { (r, _) -> top.isEmpty() || (r.tags.isNotEmpty() && r.tags.none { it in top }) }.ifEmpty { rest }
        val stretchRows = outside.map { (r, f) -> r to (0.25 + min(f, 0.6)) * rng.next() }.sortedByDescending { it.second }.take(stretch)
            .map { it.first.copy(why = it.first.why + " · something different today") }
        // Mix the stretch rows in after the first few.
        val body = ArrayList(safe)
        stretchRows.forEachIndexed { i, r -> body.add(min(body.size, 2 + i * 3), r) }
        out += body
        return out.take(count)
    }

    /** The first row every day: your favourite genres, freshly shuffled. */
    fun pickedForYou(taste: Taste, year: Int): RowRecipe {
        val top = taste.topGenres(3)
        return RowRecipe(
            id = "picked-for-you",
            title = "Picked for You Today",
            why = if (top.isEmpty()) "Popular favorites to get you started" else "Because you watch a lot of " + top.take(2).mapNotNull { Genres.movieNames[it] }.joinToString(" and "),
            anyGenres = top,
            minRating = 7.0,
            minVotes = 800,
            sort = "popularity.desc",
        )
    }

    /** "Because you watched X": one of your recent favourites, picked by the day. */
    fun because(taste: Taste, pick01: Double = 0.0, recentlyShown: Set<String> = emptySet()): RowRecipe? {
        val recent = taste.favourites.take(6)
        val favs = recent.filter { "because-${it.type}-${it.tmdbId}" !in recentlyShown }.ifEmpty { recent }
        if (favs.isEmpty()) return null
        val pick = favs[(pick01 * favs.size).toInt().coerceIn(0, favs.lastIndex)]
        return RowRecipe(
            id = "because-${pick.type}-${pick.tmdbId}",
            title = "Because You Watched ${pick.title}",
            why = "More in the same spirit",
            type = pick.type,
            similarTo = pick.tmdbId,
            minRating = 6.3,
        )
    }

    /** Your favourite genre from your favourite decade ("Crime from the '90s"). */
    fun decadeRow(taste: Taste, decade: Int): RowRecipe? {
        val g = taste.topGenres(1).firstOrNull() ?: return null
        val name = Genres.movieNames[g] ?: return null
        val label = if (decade >= 2000) "the ${decade}s" else "the '${(decade % 100).toString().padStart(2, '0')}s"
        return RowRecipe(
            id = "decade-$g-$decade",
            title = "$name from $label",
            why = "Your favorite genre from your favorite decade",
            genres = listOf(g),
            yearFrom = decade,
            yearTo = decade + 9,
            minRating = 6.8,
        )
    }
}

// ================================================================================================ the AI (optional)

/**
 * Rows from an AI, when you've added a key: it gets a short summary of your taste (genres, decades,
 * a few recent favourites, never your full history) and invents rows. Its answer is checked here;
 * anything outside the fixed genres, years, countries and languages is dropped.
 */
object DoseAi {
    fun prompt(taste: Taste, dateIso: String, year: Int, avoid: List<String>, count: Int = 4): String {
        val genres = taste.topGenres(5).mapNotNull { Genres.movieNames[it] }
        val decades = taste.decades.entries.sortedByDescending { it.value }.take(3).map { "${it.key}s" }
        val favs = taste.favourites.take(8).map { it.title }
        return buildString {
            appendLine("You create rows for a movie and TV app's home screen, like a streaming service's themed categories.")
            appendLine("Today is $dateIso. Invent $count fresh, specific, fun row ideas for this viewer. Make them feel hand-picked:")
            appendLine("specific themes (\"Heists Where Everything Goes Wrong\"), not plain genres (\"Crime Movies\").")
            appendLine("Viewer's favorite genres: ${genres.ifEmpty { listOf("unknown") }.joinToString(", ")}.")
            appendLine("Favorite decades: ${decades.ifEmpty { listOf("unknown") }.joinToString(", ")}.")
            if (favs.isNotEmpty()) appendLine("Recently enjoyed: ${favs.joinToString(", ")}.")
            appendLine("Make at least one row a little outside their usual taste.")
            if (avoid.isNotEmpty()) appendLine("Don't repeat these recent rows: ${avoid.take(20).joinToString("; ")}.")
            appendLine("Answer with JSON only: {\"rows\":[{\"title\":\"...\",\"why\":\"one short line\",\"type\":\"movie\" or \"tv\",")
            appendLine("\"genres\":[names],\"exclude_genres\":[names],\"year_from\":number or null,\"year_to\":number or null,")
            appendLine("\"keywords\":[up to 3 simple TMDB keywords like \"heist\", \"new york city\", \"time travel\"],")
            appendLine("\"country\":2-letter code or null,\"language\":2-letter code or null,\"min_rating\":number 5-8,")
            appendLine("\"max_runtime\":minutes or null,\"sort\":\"popular\" or \"top\" or \"new\"}]}")
            appendLine("Genre names must come from: ${Genres.movieNames.values.joinToString(", ")}.")
            appendLine("Use years between 1920 and $year. Prefer rows that will match many well-known titles.")
        }
    }

    private val country = Regex("^[A-Z]{2}$")
    private val language = Regex("^[a-z]{2}$")

    /** The rows in the AI's [text] that pass every check (at most [max]). */
    fun parse(text: String, year: Int, max: Int = 4): List<RowRecipe> {
        val json = extractJson(text) ?: return emptyList()
        val rows = (json["rows"] as? JsonArray) ?: return emptyList()
        val out = ArrayList<RowRecipe>()
        val seenTitles = HashSet<String>()
        for (e in rows) {
            val o = e as? JsonObject ?: continue
            fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content?.trim()
            fun num(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull
            fun names(k: String) = (o[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()
            val title = s("title")?.takeIf { it.length in 3..60 } ?: continue
            if (!seenTitles.add(title.lowercase())) continue
            val genres = names("genres").mapNotNull { Genres.idOf(it) }.distinct().take(2)
            val without = names("exclude_genres").mapNotNull { Genres.idOf(it) }.filter { it !in genres }.distinct()
            val keywords = names("keywords").map { it.trim().lowercase() }.filter { it.length in 2..40 && it.none { c -> c == '|' || c == ',' } }.distinct().take(3)
            val c = s("country")?.uppercase()?.takeIf { country.matches(it) }
            val l = s("language")?.lowercase()?.takeIf { language.matches(it) }
            var from = num("year_from")?.toInt()?.coerceIn(1920, year)
            var to = num("year_to")?.toInt()?.coerceIn(1920, year)
            if (from != null && to != null && from > to) { val t = from; from = to; to = t }
            // A row must ask for something specific, or TMDB just returns the most popular films.
            if (genres.isEmpty() && keywords.isEmpty() && c == null && l == null && from == null) continue
            val type = if (s("type")?.lowercase() == "tv") "tv" else "movie"
            if (type == "tv" && genres.any { Genres.toTv(it) == null }) continue
            out += RowRecipe(
                id = "ai-" + title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40),
                title = title,
                why = s("why")?.take(90) ?: "",
                type = type,
                genres = genres,
                withoutGenres = without,
                yearFrom = from,
                yearTo = to,
                keywords = keywords,
                country = c,
                language = l,
                minRating = (num("min_rating") ?: 6.5).coerceIn(5.0, 8.0),
                minVotes = if (l != null && l != "en") 100 else 200,
                maxRuntime = num("max_runtime")?.toInt()?.takeIf { it in 60..240 },
                sort = when (s("sort")?.lowercase()) { "top" -> "vote_average.desc"; "new" -> "primary_release_date.desc"; else -> "popularity.desc" }
                    .let { if (type == "tv" && it == "primary_release_date.desc") "first_air_date.desc" else it },
                source = "ai",
            )
            if (out.size >= max) break
        }
        return out
    }

    /** The first JSON object in [text] (the AI may wrap it in ```json fences or a sentence). */
    fun extractJson(text: String): JsonObject? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { Json.parseToJsonElement(text.substring(start, end + 1)) as? JsonObject }.getOrNull()
    }
}

// ================================================================================================ a day's rows, saved

/** Today's plan, kept so the rows stay put all day (and load instantly). */
data class DayPlan(val dateIso: String, val reroll: Int, val rows: List<RowRecipe>) {
    fun toJson(): JsonObject = buildJsonObject {
        put("date", dateIso)
        put("reroll", reroll)
        put("rows", buildJsonArray { rows.forEach { add(it.toJson()) } })
    }

    companion object {
        fun fromJson(o: JsonObject?): DayPlan? {
            o ?: return null
            val date = (o["date"] as? JsonPrimitive)?.content ?: return null
            val reroll = (o["reroll"] as? JsonPrimitive)?.longOrNull?.toInt() ?: 0
            val rows = (o["rows"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(RowRecipe::fromJson) }.orEmpty()
            return DayPlan(date, reroll, rows)
        }
    }
}

// ================================================================================================ the day's three picks

/** One of the day's three picks: the title, the row it came from, its place on the page and the reason it's here. */
data class DosePick(val found: Found, val recipe: RowRecipe, val slot: Slot, val reason: String) {
    enum class Slot { Tonight, ChangeOfPace, FromTheVault }
    val key: String get() = found.type + ":" + found.tmdbId
}

/**
 * Chooses the three picks at the top of Daily Dose from the day's filled rows: a familiar match (from "Because you
 * watched" or "Picked for you"), a change of pace (a row outside your usual genres), and one from the vault (an
 * older title). Each comes from a different row and no title repeats. The rows are already fixed for the day (and
 * per Shuffle), so the picks are too.
 */
object DailyPicks {
    fun choose(rows: List<Pair<RowRecipe, List<Found>>>, taste: Taste, year: Int): List<DosePick> {
        val usedTitles = HashSet<String>()
        val usedRows = HashSet<String>()
        fun key(f: Found) = f.type + ":" + f.tmdbId

        fun firstFrom(candidates: List<Pair<RowRecipe, List<Found>>>, ok: (Found) -> Boolean = { true }): Pair<RowRecipe, Found>? {
            for ((r, list) in candidates) {
                if (r.id in usedRows) continue
                val usable = list.filter { key(it) !in usedTitles && ok(it) }
                // Prefer titles with a wide picture, for the page.
                val f = usable.firstOrNull { it.backdrop != null } ?: usable.firstOrNull() ?: continue
                return r to f
            }
            return null
        }

        fun take(p: Pair<RowRecipe, Found>?, slot: DosePick.Slot): DosePick? {
            p ?: return null
            usedTitles += key(p.second)
            usedRows += p.first.id
            return DosePick(p.second, p.first, slot, reasonFor(p.first))
        }

        val familiar = rows.sortedBy { (r, _) -> if (r.similarTo != null) 0 else if (r.id == "picked-for-you") 1 else 2 }
        val lead = take(firstFrom(familiar), DosePick.Slot.Tonight)
        val top = taste.topGenres(2).toSet()
        val outside = rows.filter { (r, _) -> r.similarTo == null && r.id != "picked-for-you" && r.tags.isNotEmpty() && r.tags.none { it in top } }
        val pace = take(firstFrom(outside) ?: firstFrom(rows), DosePick.Slot.ChangeOfPace)
        val vault = take(firstFrom(rows) { (it.year ?: Int.MAX_VALUE) <= year - 25 } ?: firstFrom(rows), DosePick.Slot.FromTheVault)
        return listOfNotNull(lead, pace, vault)
    }

    /** One clear reason, from the row's own recipe. */
    fun reasonFor(r: RowRecipe): String = when {
        r.similarTo != null && r.title.startsWith("Because You Watched ") -> "Because you watched " + r.title.removePrefix("Because You Watched ")
        r.id == "picked-for-you" -> r.why
        else -> r.why.ifBlank { r.title }
    }
}
