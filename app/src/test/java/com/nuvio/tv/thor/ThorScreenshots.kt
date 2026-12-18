package com.nuvio.tv.thor

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.test.FakeImageLoaderEngine
import com.github.takahirom.roborazzi.captureRoboImage
import com.nuvio.dailydose.Found
import com.nuvio.dailydose.Genres
import com.nuvio.dailydose.RowRecipe
import com.nuvio.dailydose.Seen
import com.nuvio.dailydose.Taste
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.thor.dose.DoseData
import com.nuvio.tv.thor.dose.DoseRow
import com.nuvio.tv.thor.dose.DoseScreen
import com.nuvio.tv.thor.live.Game
import com.nuvio.tv.thor.live.League
import com.nuvio.tv.thor.live.SportsRepository
import com.nuvio.tv.thor.live.SportsScreen
import com.nuvio.tv.thor.live.Team
import com.nuvio.tv.thor.media.AiringEpisode
import com.nuvio.tv.thor.media.Anime
import com.nuvio.tv.thor.media.AnimeData
import com.nuvio.tv.thor.media.AnimeScreen
import com.nuvio.tv.thor.media.RadioNow
import com.nuvio.tv.thor.media.RadioScreen
import com.nuvio.tv.thor.media.RadioTv
import com.nuvio.tv.thor.media.Station
import com.nuvio.tv.thor.ui.redesign.Thor
import kotlinx.coroutines.Dispatchers
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

/**
 * Pictures of Nuvio TV Thor's four redesigned screens at 1920 × 1080 (960 × 540 dp), with sample data and
 * generated placeholder artwork (no network), so the layout, type and focus can be checked against the design.
 * Written to app/build/thor-screens/ when run with -Droborazzi.test.record=true.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// The app ships Android's Conscrypt; Robolectric's own JVM Conscrypt would load the wrong native library.
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi", application = Application::class)
class ThorScreenshots {
    @get:Rule val compose = createComposeRule()

    private val out = "build/thor-screens"

    /** A picture standing in for real artwork: two colours, a soft light and a shape, so crops and scrims show. */
    private fun art(w: Int, h: Int, a: Int, b: Int, light: Int = 0x66FFFFFF): BitmapDrawable {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), a, b, Shader.TileMode.CLAMP) })
        c.drawCircle(w * 0.7f, h * 0.4f, h * 0.45f, Paint().apply { shader = RadialGradient(w * 0.7f, h * 0.4f, h * 0.45f, light, 0x00FFFFFF, Shader.TileMode.CLAMP) })
        c.drawRect(w * 0.55f, h * 0.55f, w * 0.85f, h.toFloat(), Paint().apply { color = 0x33000000 })
        return BitmapDrawable(ApplicationProvider.getApplicationContext<Application>().resources, bmp)
    }

    /** A stand-in channel logo: its initials in white on transparent. */
    private fun logoArt(text: String): BitmapDrawable {
        val bmp = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt(); textSize = 120f; typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD_ITALIC); textAlign = Paint.Align.CENTER
        }
        c.drawText(text, 160f, 132f, paint)
        return BitmapDrawable(ApplicationProvider.getApplicationContext<Application>().resources, bmp)
    }

    @org.junit.After
    fun resetClock() { com.nuvio.tv.thor.live.LiveClock.fixed = null }

    @OptIn(ExperimentalCoilApi::class, DelicateCoilApi::class)
    @Before
    fun images() {
        val engine = FakeImageLoaderEngine.Builder()
            .intercept({ it is String && it.contains("arena") }, art(1280, 720, 0xFF0B2A5B.toInt(), 0xFFF58426.toInt()).asImage())
            .intercept({ it is String && it.contains("logo-") }, art(200, 200, 0xFFFFFFFF.toInt(), 0xFF999999.toInt(), 0x22000000).asImage())
            .intercept({ it is String && it.contains("backdrop-") }, art(1280, 720, 0xFF3A0B05.toInt(), 0xFFE0521C.toInt()).asImage())
            .intercept({ it is String && it.contains("banner-") }, art(1280, 720, 0xFF1D2B53.toInt(), 0xFF7E57C2.toInt()).asImage())
            .intercept({ it is String && it.contains("poster-") }, art(400, 600, 0xFF13203A.toInt(), 0xFF2E86DE.toInt()).asImage())
            .let { b -> listOf(18 to "KF", 24 to "TN", 42 to "NY", 51 to "CTV", 63 to "Z").fold(b) { acc, (n, t) -> acc.intercept({ it is String && it.endsWith("chmark-$n.png") }, logoArt(t).asImage()) } }
            .intercept({ it is String && it.contains("station-") }, art(300, 300, 0xFFB71C1C.toInt(), 0xFFFFB05E.toInt()).asImage())
            .default(art(400, 400, 0xFF20242C.toInt(), 0xFF3A404C.toInt()).asImage())
            .build()
        val context = ApplicationProvider.getApplicationContext<Application>()
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(context).components { add(engine) }.coroutineContext(Dispatchers.Unconfined).build())
    }

    /** The screen as it sits in the app: right of the sidebar's collapsed rail. */
    private fun shoot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Row(Modifier.fillMaxSize().background(Thor.Ink)) {
                Box(Modifier.width(54.dp).fillMaxSize().background(androidx.compose.ui.graphics.Color.Black))
                Box(Modifier.fillMaxSize()) { content() }
            }
        }
        compose.mainClock.advanceTimeBy(1_200)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(600)
        compose.onRoot().captureRoboImage("$out/$name.png")
    }

    private fun team(name: String, nick: String, short: String, score: String?, color: String, winner: Boolean = false) =
        Team(name, short, "https://x/logo-$short.png", score, color, "30-12", winner, id = short, nick = nick)

    @Test
    fun sports() {
        val nba = League("nba", "NBA", "basketball", "basketball/nba")
        val nhl = League("nhl", "NHL", "hockey", "hockey/nhl")
        val now = System.currentTimeMillis()
        fun game(id: String, league: League, away: Team, home: Team, state: String, detail: String, start: Long = now) =
            Game(id, league, "${away.short} @ ${home.short}", start, state, detail, home, away, listOf("MSG", "ESPN"), "Madison Square Garden")
        SportsRepository.previewWith(
            listOf(
                game("1", nba, team("Boston Celtics", "Celtics", "BOS", "101", "007A33"), team("New York Knicks", "Knicks", "NY", "104", "1D428A", true), "in", "Q4 02:18"),
                game("2", nba, team("Miami Heat", "Heat", "MIA", "68", "98002E"), team("Brooklyn Nets", "Nets", "BKN", "76", "000000", true), "in", "Q3 04:27"),
                game("3", nba, team("Indiana Pacers", "Pacers", "IND", "49", "002D62"), team("Chicago Bulls", "Bulls", "CHI", "52", "CE1141", true), "in", "Q2 01:36"),
                game("4", nba, team("Phoenix Suns", "Suns", "PHX", null, "1D1160"), team("Los Angeles Lakers", "Lakers", "LAL", null, "552583"), "pre", "", now + 3 * 3_600_000L),
                game("5", nhl, team("Boston Bruins", "Bruins", "BOS", null, "FFB81C"), team("New York Rangers", "Rangers", "NYR", null, "0038A8"), "pre", "", now + 2 * 3_600_000L),
            ),
            photos = mapOf("nba:1" to "https://x/arena-msg.jpg"),
        )
        shoot("sports") { SportsScreen(rememberNavController()) }
    }

    @Test
    fun anime() {
        val now = System.currentTimeMillis()
        fun show(t: String, i: Int) = Anime(t, t, "https://x/poster-$i.jpg", banner = "https://x/banner-$i.jpg", score = 80 + i, genres = listOf("Action", "Drama"), year = 2024)
        val dub = listOf("One Piece" to 1120, "Solo Leveling" to 18, "Dandadan" to 9, "Kaiju No. 8" to 6, "Frieren" to 21)
            .mapIndexed { i, (t, ep) -> AiringEpisode(show(t, i), ep, now + (i - 1) * 3_600_000L, "dub", listOf("Crunchyroll")) }
        val progress = WatchProgress(
            contentId = "tt0213338", contentType = "series", name = "Cowboy Bebop", poster = "https://x/poster-9.jpg",
            backdrop = "https://x/backdrop-bebop.jpg", logo = null, videoId = "tt0213338:1:5", season = 1, episode = 5,
            episodeTitle = "Ballad of Fallen Angels", position = 13 * 60_000L, duration = 25 * 60_000L, lastWatched = now,
        )
        AnimeData.preview = AnimeData.Preview(
            dub = dub,
            sub = dub.map { it.copy(kind = "sub") },
            shelves = AnimeData.Shelf.entries.associateWith { s -> (1..8).map { show("${s.name} show $it", it) } },
            resume = AnimeData.Resume(progress, 0.52f, 12 * 60_000L),
            art = AnimeData.Art("https://x/backdrop-bebop.jpg", null),
        )
        shoot("anime") { AnimeScreen(rememberNavController()) }
    }

    @Test
    fun music() {
        fun st(name: String, i: Int, tag: String, region: String = "") =
            Station("id$i", name, "https://x/stream$i", "https://x/station-$i.png", listOf(tag), "USA", "US", 128, "MP3", region)
        val presets = listOf(st("Hot 97", 1, "hip-hop", "New York"), st("WBLS", 2, "r&b"), st("La Mega 97.9", 3, "latin"), st("Jazz FM", 4, "jazz"), st("KEXP", 5, "indie"), st("NTS", 6, "eclectic"))
        val rows = mapOf("local" to presets.reversed(), "top" to presets, "hip hop" to presets.take(3))
        RadioTv.previewWith(RadioNow(presets[0], playing = true, buffering = false, song = "Nas – N.Y. State of Mind"), presets, presets.take(4), rows)
        shoot("music") { RadioScreen() }
    }

    @Test
    fun dailyDose() {
        fun f(id: Int, title: String, year: Int, genres: List<Int>) = Found(id, "movie", title, "https://x/poster-$id.jpg", "https://x/backdrop-$id.jpg", "A night that goes wrong in every way.", 7.6, year, genres)
        val because = RowRecipe("because-movie-1", "Because You Watched The King of Comedy", "More in the same spirit", similarTo = 1)
        val westerns = RowRecipe("hk-nights", "Hong Kong Nights", "Neon, rain and missed connections", genres = listOf(Genres.ROMANCE))
        val vault = RowRecipe("bw-mysteries", "Black-and-White Mysteries", "Classic suspense before color", genres = listOf(Genres.MYSTERY))
        DoseData.previewTaste = Taste.from(listOf(Seen("movie", 1, "The King of Comedy", listOf(Genres.COMEDY, Genres.CRIME), 1982, listOf("US"), "en", ageDays = 2.0)))
        DoseData.preview = listOf(
            DoseRow(because, listOf(f(11, "After Hours", 1985, listOf(Genres.COMEDY)), f(12, "Into the Night", 1985, listOf(Genres.COMEDY)))),
            DoseRow(westerns, listOf(f(21, "Chungking Express", 1994, listOf(Genres.ROMANCE)), f(22, "Fallen Angels", 1995, listOf(Genres.ROMANCE)))),
            DoseRow(vault, listOf(f(31, "Rear Window", 1954, listOf(Genres.MYSTERY)), f(32, "Laura", 1944, listOf(Genres.MYSTERY)))),
        )
        shoot("daily-dose") { DoseScreen(rememberNavController()) }
    }

    // ------------------------------------------------------------------------------------ stage 1 cases

    /** Where the live Filament model goes on the TV (Filament has no JVM build, so the picture marks the spot). */
    private val stagePlaceholder: com.nuvio.tv.thor.avatar.StudioStage = { _, framing, _, _ ->
        Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
            androidx.tv.material3.Text(
                "Live 3D Nuvitar\n(" + framing.name.lowercase() + " view, drawn by Filament on the TV)",
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.55f),
                fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp),
            )
        }
    }

    private fun studio(name: String) {
        val context = ApplicationProvider.getApplicationContext<Application>()
        com.nuvio.tv.thor.avatar.AvatarStore.init(context)
        shoot(name) { com.nuvio.tv.thor.avatar.NuvitarStudio(onClose = {}, stage = stagePlaceholder) }
    }

    @Test fun studio() = studio("studio")

    @Config(qualifiers = "w960dp-h540dp-land-tvdpi")
    @Test fun studio720() = studio("studio-720p")

    @Config(qualifiers = "w960dp-h540dp-land-xxxhdpi")
    @Test fun studio4k() = studio("studio-4k")

    @Test
    fun musicNoPresets() {
        fun st(name: String, i: Int, tags: List<String>, region: String = "") =
            Station("id$i", name, "https://x/stream$i", if (i % 2 == 0) "https://x/station-$i.png" else "", tags, "USA", "US", 320, "MP3", region)
        val explore = listOf(st("Classic Vinyl HD", 1, listOf("1930", "jazz", "swing"), "New York"), st("WBLS", 2, listOf("r&b")), st("Hot 97", 3, listOf("hip-hop")), st("WNYC", 4, listOf("news")), st("Jazz FM", 5, listOf("jazz")), st("KEXP", 6, listOf("indie")))
        RadioTv.previewWith(null, emptyList(), emptyList(), mapOf("local" to explore, "top" to explore))
        shoot("music-no-presets") { RadioScreen() }
    }

    @Test
    fun musicOnePreset() {
        fun st(name: String, i: Int, tags: List<String>) = Station("id$i", name, "https://x/stream$i", "https://x/station-$i.png", tags, "USA", "US", 128, "MP3", "New York")
        val a = st("Hot 97", 1, listOf("hip-hop"))
        RadioTv.previewWith(RadioNow(a, playing = false, buffering = false), listOf(a), listOf(a), mapOf("local" to listOf(a)))
        shoot("music-one-preset-paused") { RadioScreen() }
    }

    @Test
    fun sportsCollegeNoFavourites() {
        val cfb = League("cfb", "College Football", "football", "football/college-football")
        val cbb = League("cbb", "College Basketball", "basketball", "basketball/mens-college-basketball")
        val nhl = League("nhl", "NHL", "hockey", "hockey/nhl")
        val nba = League("nba", "NBA", "basketball", "basketball/nba")
        val now = System.currentTimeMillis()
        fun g(id: String, l: League, a: Team, h: Team, state: String, detail: String) = Game(id, l, "x", now, state, detail, h, a, listOf("ESPN+", "MSGSN"), "UBS Arena")
        SportsRepository.previewWith(
            listOf(
                g("1", nhl, team("Colorado Avalanche", "Avalanche", "COL", "4", "6F263D"), team("New York Islanders", "Islanders", "NYI", "3", "00539B"), "in", "1:33 - 3rd"),
                g("2", nba, team("Minnesota Timberwolves", "Timberwolves", "MIN", "99", "0C2340"), team("Los Angeles Lakers", "Lakers", "LAL", "103", "552583", true), "post", "Final/OT"),
                g("3", cfb, team("Alabama Crimson Tide", "Crimson Tide", "ALA", null, "9E1B32"), team("Georgia Bulldogs", "Bulldogs", "UGA", null, "BA0C2F"), "pre", ""),
                g("4", cbb, team("Duke Blue Devils", "Blue Devils", "DUKE", null, "003087"), team("North Carolina Tar Heels", "Tar Heels", "UNC", null, "7BAFD4"), "pre", ""),
            ),
            photos = mapOf("nhl:1" to "https://x/arena-ubs.jpg"),
        )
        shoot("sports-college-no-favourites") { SportsScreen(rememberNavController()) }
    }

    @Test
    fun animeLongTitlesLoadedLogo() {
        val now = System.currentTimeMillis()
        fun show(t: String, i: Int) = Anime(t, t, "https://x/poster-$i.jpg", banner = "https://x/banner-$i.jpg", score = 80, genres = listOf("Action"), year = 2025)
        val titles = listOf("The Detective Is Already Dead Season 2", "The World's Strongest Rearguard: Labyrinth Country's Novice Seeker", "Sasaki and Peeps Season 2", "GelPiyo 2", "A Returner's Magic Should Be Special")
        val eps = titles.mapIndexed { i, t -> AiringEpisode(show(t, i), 11, now - 3_600_000L, "sub") }
        val progress = WatchProgress(
            contentId = "tt0000001", contentType = "series", name = "Dragon Ball Super: The Tournament of Power Saga", poster = null,
            backdrop = "https://x/backdrop-db.jpg", logo = "https://x/logo-db.png", videoId = "tt0000001:1:6", season = 1, episode = 6,
            episodeTitle = "Battle of Gods", position = 13 * 60_000L, duration = 25 * 60_000L, lastWatched = now,
        )
        AnimeData.preview = AnimeData.Preview(eps, eps, AnimeData.Shelf.entries.associateWith { s -> (1..8).map { show("${s.name} $it", it) } }, AnimeData.Resume(progress, 0.52f, 12 * 60_000L), null)
        shoot("anime-long-titles") { AnimeScreen(rememberNavController()) }
    }

    @Test
    fun nuvitarHome() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        com.nuvio.tv.thor.avatar.AvatarStore.init(context)
        runCatching { com.nuvio.tv.thor.avatar.AvatarStore.saveBody(com.nuvio.tv.thor.avatar.Avatar3DLook(), null) }
        val portrait: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.(com.nuvio.tv.thor.avatar.Avatar3DLook) -> Unit = {
            Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                androidx.tv.material3.Text(
                    "Nuvitar portrait\n(drawn by Filament on the TV)",
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
                    fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp),
                )
            }
        }
        shoot("nuvitar-home") { com.nuvio.tv.thor.avatar.NuvitarHome(null, portrait = portrait, nameOverride = "Ron") }
    }

    // ------------------------------------------------------------ Live TV (sample listings, frozen at 9:12 PM)

    private fun liveSample(guide: Boolean = true) {
        val zone = java.time.ZoneId.systemDefault()
        val day = java.time.LocalDate.of(2026, 12, 17)
        fun at(h: Int, m: Int) = java.time.ZonedDateTime.of(day, java.time.LocalTime.of(h % 24, m), zone).plusDays((h / 24).toLong()).toInstant().toEpochMilli()
        com.nuvio.tv.thor.live.LiveClock.fixed = at(21, 12)
        fun ch(n: Int, name: String, logo: Boolean = true, key: String = name) =
            com.nuvio.tv.thor.live.LiveChannel("p:$key", name, if (logo) "https://x/chmark-$n.png" else null, "Entertainment", n, "https://x/stream", null, emptyMap(), "Preview")
        val kung = ch(18, "Kung Fu Cinema"); val toon = ch(24, "Toonami Nights"); val ny = ch(42, "NY Sports")
        val classic = ch(51, "Classic TV"); val dbz = ch(63, "DBZ 24/7"); val news = ch(71, "AU | SKY NEWS AUSTRALIA", logo = false)
        // Two channels sharing a display number: told apart by their keys, never by "24".
        val west = ch(24, "Toonami West", logo = false, key = "toonami-west")
        fun p(a: Pair<Int, Int>, b: Pair<Int, Int>, t: String, sub: String? = null, cat: String? = null) =
            com.nuvio.tv.thor.live.LiveProgram(at(a.first, a.second), at(b.first, b.second), t, sub, null, cat)
        val programs = if (!guide) emptyMap() else mapOf(
            kung.key to listOf(p(20 to 30, 22 to 0, "The 36th Chamber", null, "Martial arts"), p(22 to 0, 23 to 45, "Five Deadly Venoms", null, "Martial arts")),
            toon.key to listOf(p(20 to 30, 21 to 0, "Outlaw Star", "S1 E3"), p(21 to 0, 21 to 30, "Cowboy Bebop", "S1 E5 · Ballad of Fallen Angels", "Animation"), p(21 to 30, 22 to 0, "Samurai Champloo", "S1 E1 · Tempestuous Temperaments"), p(22 to 0, 22 to 30, "Trigun", "S1 E2")),
            ny.key to listOf(p(20 to 30, 21 to 0, "Courtside", "Pregame"), p(21 to 0, 23 to 0, "Knicks vs. Heat", null, "NBA basketball")),
            classic.key to listOf(p(20 to 30, 21 to 0, "The Munsters", null, "Comedy"), p(21 to 0, 21 to 30, "The Addams Family", null, "Comedy"), p(21 to 30, 22 to 0, "I Love Lucy", null, "Comedy"), p(22 to 30, 23 to 0, "Bewitched", null, "Comedy")),
            dbz.key to listOf(p(20 to 30, 21 to 0, "Dragon Ball Z", "Episode 12"), p(21 to 0, 21 to 30, "Dragon Ball Z", "Episode 13"), p(21 to 30, 22 to 0, "Dragon Ball Z", "Episode 14"), p(23 to 30, 24 to 30, "Dragon Ball Z", "Episode 15")),
            west.key to listOf(p(21 to 0, 21 to 30, "Cowboy Bebop", "S1 E4")),
        )
        com.nuvio.tv.thor.live.LiveRepository.previewWith(
            listOf(kung, toon, ny, classic, dbz, west, news), programs,
            favorites = setOf(toon.key, kung.key), recent = listOf(toon.key, ny.key), last = toon.key,
        )
    }

    private fun live(name: String, tab: Int, guide: Boolean = true) {
        liveSample(guide)
        shoot(name) { com.nuvio.tv.thor.live.LiveTvScreen(rememberNavController(), startTab = tab) }
    }

    @Test fun liveOnNow() = live("live-on-now", 0)
    @Config(qualifiers = "w960dp-h540dp-land-tvdpi")
    @Test fun liveOnNow720() = live("live-on-now-720p", 0)
    @Config(qualifiers = "w960dp-h540dp-land-xxxhdpi")
    @Test fun liveOnNow4k() = live("live-on-now-4k", 0)
    @Test fun liveGuide() = live("live-guide", 1)
    @Config(qualifiers = "w960dp-h540dp-land-tvdpi")
    @Test fun liveGuide720() = live("live-guide-720p", 1)
    @Test fun liveGuideEmpty() = live("live-guide-empty", 1, guide = false)
    @Test fun liveOnNowNoGuide() = live("live-on-now-no-guide", 0, guide = false)
    @Test fun liveMyChannels() = live("live-my-channels", 2)

    @Test
    fun liveNoLineup() {
        com.nuvio.tv.thor.live.LiveRepository.previewWith(emptyList(), emptyMap(), playlists = 0)
        shoot("live-no-lineup") { com.nuvio.tv.thor.live.LiveTvScreen(rememberNavController(), startTab = 0) }
    }

    /** The guide over a playing channel: the picture stays in the top-right window while you browse. */
    private fun liveOverGuide(name: String, guide: Boolean) {
        liveSample(guide)
        val all = com.nuvio.tv.thor.live.LiveRepository.channels.value
        com.nuvio.tv.thor.live.LiveZap.current.value = all[1]
        com.nuvio.tv.thor.live.LiveZap.guideOpen.value = true
        shoot(name) {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                // Stand-in for the player's picture, where the real player puts it.
                val w = com.nuvio.tv.thor.live.LivePreview.width(maxWidth)
                coil3.compose.AsyncImage(
                    "https://x/backdrop-picture.png", null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd)
                        .padding(top = com.nuvio.tv.thor.live.LivePreview.PAD, end = com.nuvio.tv.thor.live.LivePreview.PAD)
                        .size(w, w * 9f / 16f),
                )
                com.nuvio.tv.thor.live.LiveGuideOverlay()
            }
        }
        com.nuvio.tv.thor.live.LiveZap.guideOpen.value = false
        com.nuvio.tv.thor.live.LiveZap.current.value = null
    }

    @Test fun liveGuideOverPlayer() = liveOverGuide("live-guide-over-player", guide = true)
    @Config(qualifiers = "w960dp-h540dp-land-tvdpi")
    @Test fun liveGuideOverPlayer720() = liveOverGuide("live-guide-over-player-720p", guide = true)
    @Test fun liveGuideOverPlayerNoGuide() = liveOverGuide("live-guide-over-player-no-guide", guide = false)

    @Test
    fun liveQuickSwitch() {
        liveSample()
        val all = com.nuvio.tv.thor.live.LiveRepository.channels.value
        shoot("live-quick-switch") {
            Box(Modifier.fillMaxSize()) {
                coil3.compose.AsyncImage("https://x/backdrop-movie.png", null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                com.nuvio.tv.thor.live.QuickSwitchContent(all[0], listOf(all[2], all[1], all[3], all[4]), 1, com.nuvio.tv.thor.live.LiveClock.now())
            }
        }
    }

    // The screen as it was, for side-by-side comparison.
    @Test fun liveBeforeChannels() { liveSample(); shoot("live-before-channels") { com.nuvio.tv.thor.live.before.LiveTvScreenBefore(rememberNavController(), 0) } }
    @Config(qualifiers = "w960dp-h540dp-land-tvdpi")
    @Test fun liveBeforeChannels720() { liveSample(); shoot("live-before-channels-720p") { com.nuvio.tv.thor.live.before.LiveTvScreenBefore(rememberNavController(), 0) } }
    @Test fun liveBeforeGuide() { liveSample(); shoot("live-before-guide") { com.nuvio.tv.thor.live.before.LiveTvScreenBefore(rememberNavController(), 1) } }
    @Config(qualifiers = "w960dp-h540dp-land-tvdpi")
    @Test fun liveBeforeGuide720() { liveSample(); shoot("live-before-guide-720p") { com.nuvio.tv.thor.live.before.LiveTvScreenBefore(rememberNavController(), 1) } }
}
