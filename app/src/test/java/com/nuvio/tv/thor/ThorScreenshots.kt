package com.nuvio.tv.thor

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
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
import com.nuvio.tv.thor.media.AiringEpisode
import com.nuvio.tv.thor.media.Anime
import com.nuvio.tv.thor.media.AnimeData
import com.nuvio.tv.thor.media.AnimeScreen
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
 * Pictures of Nuvio Launcher Thor's own pages (Daily Dose, Anime, Nuvitar) at 1920 × 1080 (960 × 540 dp), drawn with
 * Nuvio Launcher's theme, sample data and generated placeholder art (no network). Written to app/build/thor-screens/
 * when run with -Droborazzi.test.record=true (.github/workflows/launcher-thor-screens.yml).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi", application = Application::class)
class ThorScreenshots {
    @get:Rule val compose = createComposeRule()

    private val out = "build/thor-screens"

    private fun art(w: Int, h: Int, a: Int, b: Int, light: Int = 0x66FFFFFF): BitmapDrawable {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), a, b, Shader.TileMode.CLAMP) })
        c.drawCircle(w * 0.7f, h * 0.4f, h * 0.45f, Paint().apply { shader = RadialGradient(w * 0.7f, h * 0.4f, h * 0.45f, light, 0x00FFFFFF, Shader.TileMode.CLAMP) })
        c.drawRect(w * 0.55f, h * 0.55f, w * 0.85f, h.toFloat(), Paint().apply { color = 0x33000000 })
        return BitmapDrawable(ApplicationProvider.getApplicationContext<Application>().resources, bmp)
    }

    @OptIn(ExperimentalCoilApi::class, DelicateCoilApi::class)
    @Before
    fun images() {
        val engine = FakeImageLoaderEngine.Builder()
            .intercept({ it is String && it.contains("backdrop-") }, art(1280, 720, 0xFF3A0B05.toInt(), 0xFFE0521C.toInt()).asImage())
            .intercept({ it is String && it.contains("banner-") }, art(1280, 720, 0xFF1D2B53.toInt(), 0xFF7E57C2.toInt()).asImage())
            .intercept({ it is String && it.contains("poster-") }, art(400, 600, 0xFF13203A.toInt(), 0xFF2E86DE.toInt()).asImage())
            .default(art(400, 400, 0xFF20242C.toInt(), 0xFF3A404C.toInt()).asImage())
            .build()
        val context = ApplicationProvider.getApplicationContext<Application>()
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(context).components { add(engine) }.coroutineContext(Dispatchers.Unconfined).build())
    }

    /** The page as it sits in the app: in Nuvio's theme, right of the side menu's collapsed rail. */
    private fun shoot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            com.nuvio.tv.ui.theme.NuvioTheme {
                Row(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                    Box(Modifier.width(54.dp).fillMaxSize())
                    Box(Modifier.fillMaxSize()) { com.nuvio.tv.thor.ui.redesign.ThorPage { content() } }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_200)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(600)
        compose.onRoot().captureRoboImage("$out/$name.png")
    }

    @Test
    fun dailyDose() {
        fun f(id: Int, title: String, year: Int, genres: List<Int>) = Found(id, "movie", title, "https://x/poster-$id.jpg", "https://x/backdrop-$id.jpg", "A night that goes wrong in every way.", 7.6, year, genres)
        val because = RowRecipe("because-movie-1", "Because You Watched The King of Comedy", "More in the same spirit", similarTo = 1)
        val hk = RowRecipe("hk-nights", "Hong Kong Nights", "Neon, rain and missed connections", genres = listOf(Genres.ROMANCE))
        val vault = RowRecipe("bw-mysteries", "Black-and-White Mysteries", "Classic suspense before color", genres = listOf(Genres.MYSTERY))
        DoseData.previewTaste = Taste.from(listOf(Seen("movie", 1, "The King of Comedy", listOf(Genres.COMEDY, Genres.CRIME), 1982, listOf("US"), "en", ageDays = 2.0)))
        DoseData.preview = listOf(
            DoseRow(because, listOf(f(11, "After Hours", 1985, listOf(Genres.COMEDY)), f(12, "Into the Night", 1985, listOf(Genres.COMEDY)), f(13, "Something Wild", 1986, listOf(Genres.COMEDY)))),
            DoseRow(hk, listOf(f(21, "Chungking Express", 1994, listOf(Genres.ROMANCE)), f(22, "Fallen Angels", 1995, listOf(Genres.ROMANCE)), f(23, "In the Mood for Love", 2000, listOf(Genres.ROMANCE)))),
            DoseRow(vault, listOf(f(31, "Rear Window", 1954, listOf(Genres.MYSTERY)), f(32, "Laura", 1944, listOf(Genres.MYSTERY)))),
        )
        shoot("daily-dose") { DoseScreen(rememberNavController()) }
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
    fun nuvitarHome() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        com.nuvio.tv.thor.avatar.AvatarStore.init(context)
        runCatching { com.nuvio.tv.thor.avatar.AvatarStore.saveBody(com.nuvio.tv.thor.avatar.Avatar3DLook(), null) }
        val portrait: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.(com.nuvio.tv.thor.avatar.Avatar3DLook) -> Unit = {
            Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                androidx.tv.material3.Text("Nuvitar portrait\n(drawn by Filament on the TV)", color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f))
            }
        }
        shoot("nuvitar-home") { com.nuvio.tv.thor.avatar.NuvitarHome(null, portrait = portrait, nameOverride = "Ron") }
    }
}
