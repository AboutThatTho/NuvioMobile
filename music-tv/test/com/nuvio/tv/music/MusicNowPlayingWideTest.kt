package com.nuvio.tv.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.allowHardware
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.Song
import com.nuvio.tv.radio.RadioStation
import com.nuvio.tv.radio.prepareRadio
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.AccountScope
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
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
import java.io.File
import kotlinx.coroutines.flow.flowOf

/** Now Playing on a TV, laid out as on a tablet on its side: the cover and the lyrics side by side, the song and its buttons under both. */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
class MusicNowPlayingWideTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val screen = TabletPill()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
    private val long = "Flower In A Hurricane [From GTAVI: Original Score] (feat. Everyone Who Was There)"
    private var shown by mutableStateOf(true)

    private val art by lazy {
        val file = File.createTempFile("art", ".png")
        val picture = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        Canvas(picture).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 600f, 600f, 0xFF6A357A.toInt(), 0xFFE0903A.toInt(), Shader.TileMode.CLAMP) })
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) }
        "file://${file.path}"
    }
    private fun song(i: Int) = Song(
        "v$i", if (i % 3 == 0) long else "Let It Happen $i", if (i % 3 == 0) "Justice, Tame Impala, SZA, and a Whole Orchestra" else "Tame Impala", art,
        durationText = "7:4$i", albumId = "MPRE$i", albumName = "Currents"
    )

    @Before fun openMusic() {
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext<android.content.Context>()).allowHardware(false).coroutineContext(Dispatchers.Main.immediate).build())
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) {} }
        repeat(100) { if (opening.isActive) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        assertTrue(opening.isCompleted)
        prepareRadio(ApplicationProvider.getApplicationContext())
        mockkObject(MusicLyricsRepository, YtMusicRepository)
        coEvery { YtMusicRepository.resolveVideo(any()) } answers { song(2) } // Not asked online: a late answer took Music Video away again
        every { MusicLyricsRepository.search(any()) } returns flowOf(MusicLyricsRepository.Search(listOf(MusicLyricsRepository.Lyrics("LRCLIB", List(30) { LyricLine(it * 4000L, if (it % 4 == 1) "All this running around, I can't fight it much longer, something's trying to get out" else "It's always around me, all this noise $it") })), done = true))
    }

    @After fun closeMusic() {
        shown = false // It leaves the page before Music closes
        settle()
        MusicRuntime.current?.close(ApplicationProvider.getApplicationContext())
        unmockkAll()
    }

    private fun settle() = repeat(8) { compose.mainClock.advanceTimeBy(100); Thread.sleep(5); compose.waitForIdle() }

    private fun open(song: Song, change: MusicPlayerStore.State.() -> MusicPlayerStore.State = { this }) {
        val state = MusicPlayerStore.State(
            song = song, queue = listOf(song) + (4..14).map(::song), index = 0, isPlaying = true, positionMs = 22_000, durationMs = 225_000,
            videoAvailable = true, videoSong = song(2)
        ).change()
        val field = MusicPlayerStore::class.java.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        fun play() { (field.get(MusicPlayer) as MutableStateFlow<MusicPlayerStore.State>).value = state }
        play()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme { if (shown) MusicTextTheme { CompositionLocalProvider(LocalInputModeManager provides remote) {
                MusicNowPlayingScreen(remember { NowPlayingPanels() }, {}, {}, null, { _, _ -> }, {}, {})
            } } }
        }
        settle()
        play() // The video looked up for it is there now
        settle()
    }

    private fun place(name: String) = compose.onNodeWithText(name).getUnclippedBoundsInRoot()
    private fun light(name: String) { compose.onNodeWithContentDescription(name).performSemanticsAction(SemanticsActions.RequestFocus); settle() }

    /** Presses the remote's [way] and checks that [name] is highlighted then. */
    private fun go(way: Key, name: String) {
        compose.onNode(isFocused()).performKeyInput { pressKey(way) }
        settle()
        val lit = compose.onNode(isFocused()).fetchSemanticsNode().config
        val names = lit.getOrElseNullable(SemanticsProperties.ContentDescription) { null }.orEmpty() + lit.getOrElseNullable(SemanticsProperties.Text) { null }.orEmpty().map { it.text }
        assertTrue("$way should reach $name, not $names", name in names)
    }

    @Test fun `on a TV`() {
        asTelevision()
        open(song(1))
        screen.picture(compose, "tv player")
        val bar = compose.onNodeWithContentDescription("Seek bar").getUnclippedBoundsInRoot()
        assertTrue("The seek bar runs under the lyrics too", bar.right > place("Info").right)
        assertTrue("The song is under the tabs' side of the page", place("Let It Happen 1").top > place("Lyrics").bottom)
        light("Like")
        screen.picture(compose, "tv player like")
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `on a TV, a long name that can't be played`() {
        asTelevision()
        open(song(3)) { copy(isPlaying = false, error = "This track can't be played right now. Check your connection and try again.") }
        screen.picture(compose, "tv long name")
        compose.assertNothingCutOff(skip = { "all this noise" in it }) { settle() } // Lines without room are there, but not drawn
    }

    @Test fun `on a TV, Up Next`() {
        asTelevision()
        open(song(3))
        compose.onNodeWithText("Up Next").performSemanticsAction(SemanticsActions.OnClick)
        settle()
        screen.picture(compose, "tv up next")
        compose.assertNothingCutOff { settle() }
        compose.onNodeWithText("Info").performSemanticsAction(SemanticsActions.OnClick)
        settle()
        screen.picture(compose, "tv info")
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `on a TV, a radio station`() {
        asTelevision()
        open(Song(RadioStation.ID_PREFIX + "1", "Radio Paradise Main Mix", "Eureka, California", art, localUri = "https://a.invalid/stream")) { copy(videoAvailable = false, videoSong = null) }
        screen.picture(compose, "tv radio")
        compose.assertNothingCutOff { settle() }
        light("Pause")
        go(Key.DirectionUp, "Like")
        go(Key.DirectionDown, "Pause")
    }

    @Test @Config(qualifiers = "w768dp-h432dp-land-television-xhdpi") fun `on a TV with everything drawn large`() {
        asTelevision()
        open(song(3))
        screen.picture(compose, "tv large")
        compose.assertNothingCutOff(skip = { "all this noise" in it }) { settle() } // Lines without room are there, but not drawn
    }

    @Test fun `the heart is filled for a song liked on the YouTube account, and takes it out again`() {
        asTelevision()
        val account = MusicRuntime.current!!.musicAccountRepository
        val field = account.javaClass.getDeclaredField("_liked").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val liked = field.get(account) as MutableStateFlow<List<Song>>
        open(song(1))
        compose.onNodeWithContentDescription("Like").assertExists()
        liked.value = listOf(song(1), song(2))
        settle()
        compose.onNodeWithContentDescription("Liked").assertExists()
        light("Liked")
        screen.picture(compose, "tv player liked")
        compose.assertNothingCutOff { settle() }
        mockkObject(account)
        every { account.isSignedIn() } returns true
        MusicLikes.toggle(song(1).copy(localUri = "file:///downloaded"))
        settle()
        compose.onNodeWithContentDescription("Like").assertExists()
        assertEquals(listOf("v2"), liked.value.map { it.videoId })
        assertTrue("It is not liked here instead", MusicRuntime.current!!.musicLibrary.liked.value.isEmpty())
    }

    @Test fun `the remote reaches everything`() {
        asTelevision()
        open(song(1))
        light("Pause")
        go(Key.DirectionUp, "Seek bar")
        go(Key.DirectionUp, "Like")
        listOf("Playlist", "Pin", "Radio", "Music Video").forEach { go(Key.DirectionRight, it) }
        go(Key.DirectionDown, "Seek bar")
        go(Key.DirectionDown, "Pause")
        listOf("Previous", "Next", "Shuffle", "Repeat").forEach { go(Key.DirectionRight, it) }
        light("Like")
        go(Key.DirectionUp, "Info")
        go(Key.DirectionLeft, "Up Next")
        go(Key.DirectionLeft, "Lyrics")
        go(Key.DirectionDown, "Like")
        go(Key.DirectionLeft, "Tame Impala")
        go(Key.DirectionDown, "Seek bar")
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun `on a tablet on its side`() {
        screen.touch()
        open(song(1))
        screen.picture(compose, "tablet player")
        compose.assertTapsFit()
    }
}
