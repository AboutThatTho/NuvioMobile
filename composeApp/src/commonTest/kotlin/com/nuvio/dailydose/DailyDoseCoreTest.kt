package com.nuvio.dailydose

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Your Daily Dose: the rows change every day, stay put within a day, fit your taste, and only valid AI rows get in. */
class DailyDoseCoreTest {

    private val crimeFan = Taste.from(
        listOf(
            Seen("movie", 769, "Goodfellas", listOf(Genres.CRIME, Genres.DRAMA), 1990, listOf("US"), "en", ageDays = 2.0),
            Seen("movie", 103, "Taxi Driver", listOf(Genres.CRIME, Genres.DRAMA), 1976, listOf("US"), "en", ageDays = 9.0),
            Seen("movie", 949, "Heat", listOf(Genres.CRIME, Genres.THRILLER, Genres.ACTION), 1995, listOf("US"), "en", ageDays = 20.0),
            Seen("tv", 1438, "The Wire", listOf(Genres.CRIME, Genres.DRAMA), 2002, listOf("US"), "en", ageDays = 4.0),
            Seen("movie", 862, "Toy Story", listOf(Genres.ANIMATION, Genres.FAMILY, Genres.COMEDY), 1995, listOf("US"), "en", finished = false, ageDays = 200.0),
        ),
    )

    @Test
    fun tasteLeansOnRecentFinishedTitles() {
        assertEquals(Genres.CRIME, crimeFan.topGenres(1).single())
        assertTrue((crimeFan.genres[Genres.CRIME] ?: 0.0) > 5 * (crimeFan.genres[Genres.ANIMATION] ?: 0.0))
        assertEquals(1990, crimeFan.topDecade())
        assertTrue(crimeFan.hasSeen("movie", 769))
        assertTrue(crimeFan.hasSeen("tv", 1438))
        assertFalse(crimeFan.hasSeen("tv", 769))
        assertEquals("Goodfellas", crimeFan.favourites.first().title)
    }

    @Test
    fun showGenresFoldIntoMovieGenres() {
        val t = Taste.from(listOf(Seen("tv", 1, "The Expanse", listOf(10765, 10759), 2015)))
        assertEquals(setOf(Genres.SCIFI, Genres.ACTION), t.genres.keys)
        assertNull(Genres.toTv(Genres.HORROR))
        assertEquals(10765, Genres.toTv(Genres.SCIFI))
    }

    @Test
    fun sameDaySameRowsNextDayNew() {
        val a = DailyPlanner.plan("2026-12-17", 2026, crimeFan).map { it.id }
        val b = DailyPlanner.plan("2026-12-17", 2026, crimeFan).map { it.id }
        val c = DailyPlanner.plan("2026-12-18", 2026, crimeFan, recentlyShown = a.toSet()).map { it.id }
        assertEquals(a, b)
        assertEquals(9, a.size)
        assertEquals("picked-for-you", a.first())
        // Apart from the two daily fixtures, nothing repeats from yesterday.
        val repeats = c.drop(2).count { it in a }
        assertEquals(0, repeats, "Repeated rows: ${c.filter { it in a }}")
    }

    @Test
    fun rerollGivesDifferentRows() {
        val a = DailyPlanner.plan("2026-12-17", 2026, crimeFan).map { it.id }.toSet()
        val b = DailyPlanner.plan("2026-12-17", 2026, crimeFan, reroll = 1).map { it.id }.toSet()
        assertTrue((a - b).size >= 3, "A reroll should change most rows")
    }

    @Test
    fun aCrimeFanGetsMostlyCrimeAndAFewStretches() {
        // Over a month, most rows fit the taste, but other kinds of rows show up too.
        var fits = 0
        var total = 0
        val kinds = HashSet<String>()
        // The apps remember the last five days' rows, so they don't come straight back.
        val history = ArrayDeque<Set<String>>()
        for (day in 1..28) {
            val rows = DailyPlanner.plan("2027-01-${day.toString().padStart(2, '0')}", 2027, crimeFan, recentlyShown = history.flatten().toSet()).drop(2)
            history.addLast(rows.map { it.id }.toSet())
            if (history.size > 5) history.removeFirst()
            rows.forEach { r ->
                total++
                // Rows about this viewer's genres, or open to everyone (hidden gems, short films…), fit.
                if (r.tags.isEmpty() || r.tags.any { it in setOf(Genres.CRIME, Genres.THRILLER, Genres.MYSTERY, Genres.DRAMA, Genres.ACTION) }) fits++
                kinds += r.id
            }
        }
        assertTrue(fits.toDouble() / total > 0.65, "Only $fits of $total rows fit a crime fan")
        assertTrue(kinds.size > 30, "Only ${kinds.size} different rows in a month")
    }

    @Test
    fun newViewersStillGetAFullDay() {
        val rows = DailyPlanner.plan("2026-12-17", 2026, Taste())
        assertEquals(9, rows.size)
        assertTrue(rows.none { it.similarTo != null }) // no "Because you watched" yet
        assertEquals("Popular favorites to get you started", rows.first().why)
    }

    @Test
    fun becauseYouWatchedUsesARecentFavourite() {
        val rows = DailyPlanner.plan("2026-12-17", 2026, crimeFan)
        val because = rows[1]
        assertTrue(because.title.startsWith("Because You Watched "))
        assertNotNull(because.similarTo)
        assertTrue(because.similarTo in setOf(769, 103, 949, 1438))
    }

    @Test
    fun becauseYouWatchedMovesOnFromYesterday() {
        val today = DailyPlanner.plan("2026-12-17", 2026, crimeFan)[1].id
        val tomorrow = DailyPlanner.plan("2026-12-18", 2026, crimeFan, recentlyShown = setOf(today))[1].id
        assertTrue(today != tomorrow, "Same 'Because you watched' two days running: $today")
    }

    @Test
    fun notForMeKeepsARowAway() {
        val today = DailyPlanner.plan("2026-12-17", 2026, crimeFan).map { it.id }
        val target = today[3]
        val again = DailyPlanner.plan("2026-12-17", 2026, crimeFan, feedback = Feedback(disliked = setOf(target))).map { it.id }
        assertFalse(target in again)
    }

    @Test
    fun decadeRowNamesTheDecade() {
        assertEquals("Crime from the '90s", DailyPlanner.decadeRow(crimeFan, 1990)?.title)
        assertEquals("Crime from the 2000s", DailyPlanner.decadeRow(crimeFan, 2000)?.title)
    }

    @Test
    fun discoverQueriesAreRight() {
        val heist = RowBook.all(2026).first { it.id == "heists-gone-wrong" }
        val p = heist.discoverParams(listOf(10051, 9748))!!
        assertEquals("80", p["with_genres"])
        assertEquals("10051|9748", p["with_keywords"])
        assertEquals("250", p["vote_count.gte"])
        val nyc = RowBook.all(2026).first { it.id == "nyc-crime-80s-90s" }.discoverParams()!!
        assertEquals("1980-01-01", nyc["primary_release_date.gte"])
        assertEquals("1999-12-31", nyc["primary_release_date.lte"])
        val tv = RowRecipe("x", "Sci-fi shows", "", type = "tv", genres = listOf(Genres.SCIFI), yearFrom = 2010).discoverParams()!!
        assertEquals("10765", tv["with_genres"])
        assertEquals("2010-01-01", tv["first_air_date.gte"])
        assertNull(RowRecipe("y", "Horror shows", "", type = "tv", genres = listOf(Genres.HORROR)).discoverParams())
        val any = RowRecipe("z", "Either", "", anyGenres = listOf(Genres.CRIME, Genres.THRILLER)).discoverParams()!!
        assertEquals("80|53", any["with_genres"])
    }

    @Test
    fun everyBuiltInRowCanBeAskedFor() {
        RowBook.all(2026).forEach { r ->
            assertNotNull(r.discoverParams(), "${r.id} has no query")
            assertTrue(r.title.length in 3..60, "${r.id} title length")
            assertTrue(r.why.isNotBlank(), "${r.id} needs a reason")
        }
        assertEquals(RowBook.all(2026).size, RowBook.all(2026).map { it.id }.toSet().size, "Row ids must be unique")
    }

    @Test
    fun rowsDropSeenTitlesAndNeedEnough() {
        val r = RowRecipe("r", "Crime", "", genres = listOf(Genres.CRIME))
        fun f(id: Int, poster: String? = "/p.jpg") = Found(id, "movie", "T$id", poster, null, "", 7.5, 1995, listOf(Genres.CRIME))
        val many = (1..12).map { f(it) } + f(769) + f(99, poster = null)
        val kept = r.keep(many, crimeFan)
        assertEquals(12, kept.size)
        assertTrue(kept.none { it.tmdbId == 769 || it.tmdbId == 99 })
        assertTrue(r.keep((1..5).map { f(it) }, crimeFan).isEmpty())
    }

    @Test
    fun aiRowsAreCheckedBeforeTheyGetIn() {
        val answer = """
            Sure! Here are some rows:
            ```json
            {"rows":[
              {"title":"Heists Where Everything Goes Wrong","why":"Plans fall apart","type":"movie","genres":["Crime","Thriller"],"keywords":["heist","robbery"],"year_from":1990,"year_to":2010,"min_rating":7,"sort":"top"},
              {"title":"Neon Nights","why":"80s style","genres":["Synthwave"],"keywords":[],"country":"usa"},
              {"title":"Korean Revenge","genres":["thriller"],"language":"KO","year_from":2030,"year_to":2001,"min_rating":12},
              {"title":"Spooky Shows","type":"tv","genres":["Horror"]},
              {"title":"X","genres":["Drama"]},
              {"title":"Heists Where Everything Goes Wrong","genres":["Crime"]}
            ]}
            ```
        """.trimIndent()
        val rows = DoseAi.parse(answer, 2026)
        assertEquals(listOf("Heists Where Everything Goes Wrong", "Korean Revenge"), rows.map { it.title })
        val heist = rows[0]
        assertEquals(listOf(Genres.CRIME, Genres.THRILLER), heist.genres)
        assertEquals("vote_average.desc", heist.sort)
        assertEquals("ai", heist.source)
        val korean = rows[1]
        assertEquals("ko", korean.language)
        assertEquals(2001, korean.yearFrom)
        assertEquals(2026, korean.yearTo)
        assertEquals(8.0, korean.minRating)
        assertTrue(DoseAi.parse("no json here", 2026).isEmpty())
    }

    @Test
    fun aiRowsLeadAfterTheFixtures() {
        val ai = DoseAi.parse("""{"rows":[{"title":"Rainy Day Mysteries","genres":["Mystery"]}]}""", 2026)
        val rows = DailyPlanner.plan("2026-12-17", 2026, crimeFan, extra = ai)
        assertEquals("Rainy Day Mysteries", rows[2].title)
    }

    @Test
    fun theAiPromptSharesOnlyASummary() {
        val p = DoseAi.prompt(crimeFan, "2026-12-17", 2026, avoid = listOf("Made Men"))
        assertTrue("Crime" in p)
        assertTrue("Goodfellas" in p)
        assertTrue("Made Men" in p)
        assertFalse("769" in p) // no ids or history details
    }

    @Test
    fun aDaySurvivesBeingSaved() {
        val plan = DayPlan("2026-12-17", 1, DailyPlanner.plan("2026-12-17", 2026, crimeFan, reroll = 1))
        val back = DayPlan.fromJson(Json.parseToJsonElement(plan.toJson().toString()) as JsonObject)
        assertEquals(plan, back)
    }

    // ------------------------------------------------------------------------------------ the day's three picks

    private fun film(id: Int, year: Int, backdrop: String? = "/b$id.jpg", genres: List<Int> = listOf(Genres.CRIME)) =
        Found(id, "movie", "Film $id", "/p$id.jpg", backdrop, "", 7.5, year, genres)

    private val because = RowRecipe("because-movie-769", "Because You Watched Goodfellas", "More in the same spirit", similarTo = 769)
    private val picked = RowRecipe("picked-for-you", "Picked for You Today", "Because you watch a lot of Crime and Drama", anyGenres = listOf(Genres.CRIME))
    private val westerns = RowRecipe("westerns", "Westerns Worth the Ride", "Dust, grit and a long way from town", genres = listOf(Genres.WESTERN))
    private val mafia = RowRecipe("mafia", "Made Men", "The mob, from the inside", genres = listOf(Genres.CRIME))

    @Test
    fun threePicksFromThreeRowsWithReasons() {
        val rows = listOf(
            picked to listOf(film(1, 2015), film(2, 2019)),
            mafia to listOf(film(3, 1972), film(4, 1990)),
            because to listOf(film(5, 1995), film(6, 1983)),
            westerns to listOf(film(7, 1968, genres = listOf(Genres.WESTERN)), film(8, 2007, genres = listOf(Genres.WESTERN))),
        )
        val picks = DailyPicks.choose(rows, crimeFan, 2026)
        assertEquals(3, picks.size)
        assertEquals(listOf(DosePick.Slot.Tonight, DosePick.Slot.ChangeOfPace, DosePick.Slot.FromTheVault), picks.map { it.slot })
        // The familiar match comes from "Because you watched", and says so.
        assertEquals("because-movie-769", picks[0].recipe.id)
        assertEquals("Because you watched Goodfellas", picks[0].reason)
        // The change of pace is outside the usual genres.
        assertEquals("westerns", picks[1].recipe.id)
        // The vault pick is an older title, from a row not used yet.
        assertTrue((picks[2].found.year ?: 9999) <= 2001)
        assertEquals(3, picks.map { it.recipe.id }.toSet().size)
        assertEquals(3, picks.map { it.key }.toSet().size)
    }

    @Test
    fun picksNeverRepeatATitleAcrossRows() {
        val same = film(42, 1980)
        val rows = listOf(because to listOf(same), mafia to listOf(same, film(43, 1999)), picked to listOf(same, film(44, 2020)))
        val picks = DailyPicks.choose(rows, crimeFan, 2026)
        assertEquals(picks.map { it.key }.distinct(), picks.map { it.key })
        assertEquals(3, picks.size)
    }

    @Test
    fun fewRowsGiveFewerPicksNotDuplicates() {
        assertTrue(DailyPicks.choose(emptyList(), crimeFan, 2026).isEmpty())
        val one = DailyPicks.choose(listOf(mafia to listOf(film(1, 1990), film(2, 1991))), crimeFan, 2026)
        assertEquals(1, one.size) // one row: one pick, never the same row twice
    }

    @Test
    fun picksPreferTitlesWithAWidePicture() {
        val rows = listOf(because to listOf(film(1, 2000, backdrop = null), film(2, 2001)))
        assertEquals(2, DailyPicks.choose(rows, crimeFan, 2026).first().found.tmdbId)
    }

    @Test
    fun aNewViewerStillGetsPicks() {
        val rows = listOf(picked to listOf(film(1, 2020)), westerns to listOf(film(2, 1960, genres = listOf(Genres.WESTERN))), mafia to listOf(film(3, 1975)))
        val picks = DailyPicks.choose(rows, Taste.from(emptyList()), 2026)
        assertEquals(3, picks.size)
        assertEquals("picked-for-you", picks.first().recipe.id)
    }
}
