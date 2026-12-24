package com.nuvio.tv.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.Song
import com.nuvio.tv.radio.RadioSongLike
import com.nuvio.tv.radio.RadioStation
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.AccountScope
import io.mockk.coEvery
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

private const val ARTIST = "https://a.invalid/artist"

/** Now Playing with the artist's picture behind it: when it shows, and that the player stays whole over it. */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MusicArtistBackdropTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
    private val song = Song("v1", "Song", "The Artist", null, artistId = "UCartist", albumId = "MPRE1", albumName = "Album")
    private val station = RadioStation("s1", "Station", "https://a.invalid/1", null, "Netherlands", "NL", listOf("pop")).toSong()

    @Before fun openMusic() {
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) {} }
        repeat(100) { if (opening.isActive) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        assertTrue(opening.isCompleted)
        // The artist's picture is plain red and any other black, so whatever red is on screen is the artist's.
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(context).coroutineContext(Dispatchers.Main.immediate).components {
            add(Interceptor { chain ->
                val colour = if (chain.request.data == ARTIST) Color.RED else Color.BLACK
                val picture = Bitmap.createBitmap(192, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }
                SuccessResult(picture.asImage(), chain.request, DataSource.MEMORY)
            })
        }.build())
        mockkObject(YtMusicRepository)
        coEvery { YtMusicRepository.findArtistPageId(any()) } answers { Result.success("UCartist".takeIf { firstArg<String>() == "The Artist" }) }
        coEvery { YtMusicRepository.artistLanding("UCartist") } returns
            Result.success(ArtistPage(emptyList(), null, emptyList(), thumbnailUrl = ARTIST))
    }

    @After fun closeMusic() {
        // The player lets go of Music as it leaves the screen, so it leaves first.
        open = false
        settle()
        unmockkObject(YtMusicRepository)
        MusicRuntime.current?.close(context)
        SingletonImageLoader.reset()
    }

    private lateinit var view: View
    private var open by mutableStateOf(true)

    private fun screen(): Bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }

    private fun play(playing: Song) {
        @Suppress("UNCHECKED_CAST")
        val state = MusicPlayer.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(MusicPlayer) as MutableStateFlow<MusicPlayerStore.State>
        state.value = MusicPlayerStore.State(song = playing, isPlaying = true, durationMs = 200_000, positionMs = 60_000)
    }

    private fun show(playing: Song) {
        asTelevision()
        play(playing)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            view = LocalView.current
            if (open) NuvioTheme { MusicTextTheme { CompositionLocalProvider(LocalInputModeManager provides remote) {
                MusicNowPlayingScreen(NowPlayingPanels(), {}, {}, null, { _, _ -> }, {}, {})
            } } }
        }
        settle()
    }

    private fun settle() = repeat(20) { Thread.sleep(15); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }

    /** How much redder than green the empty strip between the player's halves is. */
    private fun red(): Int {
        val pixel = screen().let { it.getPixel(it.width * 95 / 100, it.height * 45 / 100) }
        return Color.red(pixel) - Color.green(pixel)
    }

    private fun assertPicture(shown: Boolean) = red().let { assertTrue("red by $it", if (shown) it > 50 else it < 30) }

    @Test fun `a song's artist is behind its player, and nothing is cut off`() {
        MusicSettings.setArtistBackground(true)
        show(song)
        assertPicture(true)
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `until it is switched on, the player keeps its plain background`() {
        show(song)
        assertPicture(false)
    }

    @Test fun `an artist without a page leaves the plain background`() {
        MusicSettings.setArtistBackground(true)
        show(song.copy(artistId = null, artist = "Nobody"))
        assertPicture(false)
    }

    @Test fun `radio shows the artist on air, and its own background between songs`() {
        MusicSettings.setArtistBackground(true)
        RadioSongLike.noteOnAir(station.videoId, "The Artist feat. Somebody - Song")
        show(station)
        assertPicture(true)
        RadioSongLike.noteOnAir(station.videoId, "The News")
        settle()
        assertPicture(false)
    }

    @Test fun `a credit line is looked up whole, then by its first name`() {
        assertEquals(listOf("Simon & Garfunkel", "Simon"), artistNames("Simon & Garfunkel"))
        assertEquals(listOf("Drake feat. Rihanna", "Drake"), artistNames("Drake feat. Rihanna"))
        assertEquals(listOf("Alex Warren"), artistNames(" Alex Warren "))
        assertEquals(emptyList<String>(), artistNames(""))
    }
}
