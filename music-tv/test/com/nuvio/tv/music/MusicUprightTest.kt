package com.nuvio.tv.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.DisplayCutoutCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.allowHardware
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.OnTvParty
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.mobile.LocalStatusBarRoom
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.mobile.NearbyTv
import com.nuvio.tv.mobile.PhoneTvLink
import com.nuvio.tv.mobile.PhoneTvPages
import com.nuvio.tv.mobile.PhoneTvState
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.radio.RadioStation
import com.nuvio.tv.radio.prepareRadio
import com.nuvio.tv.ui.components.MenuBar
import com.nuvio.tv.ui.components.SynopsisOverlay
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.AccountScope
import io.mockk.every
import com.nuvio.tv.radio.RadioTab
import com.nuvio.tv.radio.RadioLibrary
import com.nuvio.tv.radio.RadioBrowserApi
import io.mockk.coEvery
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** Music on an upright phone: Now Playing as a phone's player, and a list's page with one line at the top. */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h924dp-port-xhdpi", application = LayoutTestApp::class)
open class MusicUprightTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val touch = TabletPill(byFinger = true)
    protected open val size = "phone"

    private val long = "Flower In A Hurricane [From GTAVI: Original Score] (feat. Everyone Who Was There)"
    private var closed = 0
    private var shown by mutableStateOf(true)

    private fun art(from: Long, to: Long): String {
        val file = File.createTempFile("art", ".png")
        val picture = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        Canvas(picture).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 600f, 600f, from.toInt(), to.toInt(), Shader.TileMode.CLAMP) })
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) }
        return "file://${file.path}"
    }
    private val arts by lazy { listOf(art(0xFF6A357A, 0xFFE0903A), art(0xFF35607A, 0xFF1B2B3A), art(0xFF7A3535, 0xFF2A1010)) }
    private fun song(i: Int) = Song(
        "v$i", if (i % 3 == 0) long else "Let It Happen $i", if (i % 3 == 0) "Justice, Tame Impala, SZA, and a Whole Orchestra" else "Tame Impala", arts[i % 3],
        durationText = "7:4$i", albumId = "MPRE$i", albumName = if (i % 3 == 0) long else "Currents"
    )

    @Before fun openMusic() {
        touch.touch()
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext<android.content.Context>()).allowHardware(false).coroutineContext(Dispatchers.Main.immediate).build())
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) {} }
        repeat(100) { if (opening.isActive) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        assertTrue(opening.isCompleted)
        prepareRadio(ApplicationProvider.getApplicationContext())
        mockkObject(MusicLyricsRepository)
        every { MusicLyricsRepository.search(any()) } returns flowOf(MusicLyricsRepository.Search(listOf(MusicLyricsRepository.Lyrics("LRCLIB", List(30) { LyricLine(it * 4000L, if (it % 4 == 1) "All this running around, I can't fight it much longer, something's trying to get out" else "It's always around me, all this noise $it") })), done = true))
    }

    @Test fun `the title and top buttons are where nuTube has them`() {
        compose.setContent {
            NuvioTheme { MusicTextTheme { MusicTopNavigation(
                MusicTab.HOME, {}, MusicPlayerStore.State(), null, null, false, {}, {}, {}, {}, {}, {}, MusicBarButtons(), remember { FocusRequester() }, inBar = true
            ) } }
        }
        settle()
        val (party, account, gear) = listOf(R.string.music_sidebar_party, R.string.music_p2_sign_in_to_youtube_music, R.string.music_settings_content_description).map {
            compose.onAllNodesWithContentDescription(ApplicationProvider.getApplicationContext<android.content.Context>().getString(it)).onFirst().getUnclippedBoundsInRoot()
        }
        assertEquals(8f, (account.left - party.right).value, 0.5f)
        assertEquals(8f, (gear.left - account.right).value, 0.5f)
        assertEquals(com.nuvio.tv.mobile.PHONE_LINE.value / 2, ((gear.top + gear.bottom) / 2).value, 0.5f)
        assertEquals(com.nuvio.tv.mobile.NUTUBE_EDGE.value, compose.onAllNodesWithText("Music").onFirst().getUnclippedBoundsInRoot().left.value, 0.5f)
    }

    @After fun closeMusic() {
        shown = false // It leaves the page before Music closes
        settle(3)
        MusicRuntime.current?.close(ApplicationProvider.getApplicationContext())
        unmockkAll()
    }

    private fun playing(song: Song, change: MusicPlayerStore.State.() -> MusicPlayerStore.State = { this }) {
        val field = MusicPlayerStore::class.java.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(MusicPlayer) as MutableStateFlow<MusicPlayerStore.State>).value = MusicPlayerStore.State(
            song = song, queue = listOf(song) + (4..14).map(::song), index = 0, isPlaying = true, positionMs = 22_000, durationMs = 225_000,
            videoAvailable = true, videoSong = song(2)
        ).change()
    }

    private fun settle(times: Int = 10) = repeat(times) { compose.mainClock.advanceTimeBy(100); Thread.sleep(10); compose.waitForIdle() }

    private fun show(content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { if (shown) content() } }
        settle()
    }

    /** Now Playing as Music opens it, in a window of its own, under a status bar with the camera's hole in it. */
    private fun nowPlaying() {
        show {
            MusicNowPlayingDialog(onClose = { closed++ }) { panels ->
                var settings by remember { mutableStateOf(false) }
                MusicNowPlayingScreen(
                    panels, { closed++ }, { settings = true },
                    if (settings) { { bar: MenuBar -> MusicSettingsScreen(bar, { settings = false }, {}) } } else null, { _, _ -> }, {}, {}
                )
            }
        }
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, STATUS_BAR, 0, 0)).setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
            .setDisplayCutout(DisplayCutoutCompat(Rect(0, STATUS_BAR, 0, 0), listOf(Rect(380, 10, 440, 70)))).build()
        compose.runOnUiThread { roots().forEach { ViewCompat.dispatchApplyWindowInsets(it, insets) } }
        settle()
    }

    private fun roots(): List<View> = compose.onAllNodes(isRoot()).fetchSemanticsNodes().map { (it.root as ViewRootForTest).view.rootView }

    private fun look(name: String) {
        touch.picture(compose, "$size $name")
        compose.assertTapsFit()
    }

    private fun tap(label: String) { compose.onNodeWithContentDescription(label).performClick(); settle() }
    private fun SemanticsNodeInteraction.place() = getUnclippedBoundsInRoot()

    @Test fun `the player is clear of the camera, with its buttons at the bottom`() {
        playing(song(1))
        nowPlaying()
        playing(song(1)) // The video looked up for it is there now
        settle()
        look("player")
        compose.onNodeWithContentDescription("Music Video").assertExists()
        val screen = compose.onAllNodes(isRoot()).fetchSemanticsNodes().last().size
        assertTrue(compose.onNodeWithContentDescription("Close").place().top >= (STATUS_BAR / 2).dp)
        assertTrue(compose.onNodeWithText("PLAYING FROM YOUTUBE").place().top >= (STATUS_BAR / 2).dp)
        val play = compose.onNodeWithContentDescription("Pause").place()
        assertEquals("Play is in the middle", screen.width / 4f, (play.left + play.right).value / 2, 1.5f)
        assertTrue("Play is in the lower part", play.top.value > screen.height / 2 * 0.6f)
        tap("Close")
        assertEquals(1, closed)
    }

    @Config(qualifiers = "w924dp-h411dp-land-xhdpi")
    @Test fun `held sideways, the player's top buttons are clear of the clock`() {
        playing(song(1))
        nowPlaying()
        look("sideways")
        assertTrue(compose.onNodeWithContentDescription("Close").place().top >= (STATUS_BAR / 2).dp)
    }

    @Test fun `a long name, paused, without a video`() {
        playing(song(3)) { copy(isPlaying = false, videoAvailable = false, shuffle = true, repeatMode = RepeatMode.ONE) }
        nowPlaying()
        look("long name")
    }

    @Test fun `a song that can't be played says so`() {
        playing(song(1)) { copy(error = "This track can't be played right now. Check your connection and try again.") }
        nowPlaying()
        look("error")
    }

    @Test fun `lyrics, Up Next and Info take the artwork's place`() {
        playing(song(1))
        nowPlaying()
        tap("Lyrics")
        look("lyrics")
        tap("Up Next")
        look("up next")
        tap("Up Next")
        assertEquals(0, compose.onAllNodesWithText("Justice, Tame Impala, SZA, and a Whole Orchestra").fetchSemanticsNodes().size)
    }

    @Test fun `More has the rest`() {
        playing(song(1))
        nowPlaying()
        tap("More")
        settle()
        touch.picture(compose, "$size more") // The dimmed page behind it takes a tap too, everywhere
        compose.onNodeWithText("Canvas Lyrics").performClick()
        settle(15)
        look("canvas")
        tap("Close") // Back to the player first
        assertEquals(0, closed)
        tap("More")
        settle()
        compose.onNodeWithText("Info").performClick()
        settle(15)
        look("info")
    }

    @Test fun `quick settings open round More`() {
        playing(song(1))
        nowPlaying()
        tap("More")
        settle()
        compose.onNodeWithText("Music Settings").performClick()
        settle(15)
        touch.picture(compose, "$size settings")
        assertTrue(compose.onAllNodesWithText("All Settings", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun `Add to Playlist opens over the page`() {
        listOf("Road Trip", long, "Last One").forEach { MusicLibrary.createPlaylist(it) }
        playing(song(1))
        nowPlaying()
        tap("Add to Playlist")
        touch.picture(compose, "$size playlist")
        assertTrue(compose.onNodeWithText("Last One").place().bottom.value <= compose.onAllNodes(isRoot()).fetchSemanticsNodes().last().size.height / 2f)
    }

    @Test fun `a radio station`() {
        playing(RadioStation("s1", "Radio Nacional de España Clásica Internacional", "https://a.invalid/1", arts[1], "Spain", "ES", listOf("news"), "MP3", 128, "https://a.invalid").toSong()) { copy(videoAvailable = false) }
        nowPlaying()
        look("radio")
        tap("More")
        settle()
        touch.picture(compose, "$size radio more")
    }

    private fun page(back: Boolean = true, content: @Composable (MusicPageArt) -> Unit) = show {
        MusicTextTheme {
            val art = remember { MusicPageArt() }
            val state = MusicPlayer.state.value
            Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                MusicPageBackdrop(art)
                Column(Modifier.fillMaxSize().padding(top = 40.dp)) {
                    MusicTopNavigation(MusicTab.LIBRARY, {}, state, "Someone", null, false, {}, {}, {}, {}, {}, {}, MusicBarButtons(), remember { FocusRequester() }, onBack = art.back.takeIf { back })
                    Box(Modifier.weight(1f)) { content(art) }
                    MusicMiniPlayer(state, {}, {})
                }
            }
        }
    }

    @Test fun `Liked Songs has Back in the top line and what plays at the bottom`() {
        playing(song(1))
        page { MusicLikedSongsScreen((1..9).map(::song), listOf(song(2)), { closed++ }, { _, _ -> }, it) }
        look("liked")
        listOf("TV", "YouTube Music", "This TV", "Sorted by Recently Added", "1").forEach { assertEquals(it, 0, compose.onAllNodesWithText(it).fetchSemanticsNodes().size) }
        assertTrue("The songs start at the page's margin", compose.onAllNodesWithText("Let It Happen 1").onFirst().place().left <= compose.onNodeWithText("Play").place().left)
        listOf("Shuffle", "Download All", "Search in This List", "Sort", "Sources").forEach {
            assertEquals("$it is beside Play", compose.onNodeWithText("Play").place().run { top + bottom }.value, compose.onNodeWithContentDescription(it).place().run { top + bottom }.value, 2f)
        }
        tap("Sort")
        settle()
        touch.picture(compose, "$size liked sort")
        compose.onNodeWithText("Title A–Z").performClick()
        settle(15)
        tap("Sources")
        settle()
        touch.picture(compose, "$size liked sources")
        compose.onNodeWithText("This Device").performClick()
        settle(15)
        look("liked this device")
        assertEquals("Only what is on this phone", 0, compose.onAllNodesWithText("Let It Happen 2").fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().size)
        tap("Back")
        assertEquals(1, closed)
    }

    @Test fun `a playlist's songs start at the page's margin`() {
        playing(song(1))
        page { MusicLocalPlaylistScreen(StoredPlaylist("p", long, (1..9).map { song(it).toStored() }), {}, {}, {}, {}, pageArt = it) }
        look("playlist page")
    }

    @Test fun `an album and the tabs of a page that isn't left with Back`() {
        playing(song(3)) { copy(isPlaying = false) }
        page(back = false) { MusicDetailScreen(MusicDetailState(open = true, title = long, subtitle = "Artist 1", type = com.music.bitchord.data.model.BrowseType.ALBUM, songs = (1..9).map(::song)), {}, {}, {}, {}, { _, _ -> }, {}, pageArt = it) }
        look("album")
    }

    private val likedOnSpotify = (1..9).map { Song("sp:$it", "Song $it", if (it == 6) long else "Artist ${it % 4}", "https://a.invalid/$it", albumName = if (it == 5) long else "Album ${it % 5}") }

    @Test fun `the library's artists and albums from Spotify's songs`() {
        page { MusicLibraryScreen(likedOnSpotify, emptyList(), emptyList(), null, emptyList(), emptyList(), emptyList(), {}, false, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}) }
        for (chip in listOf("Artists", "Albums")) {
            compose.onNodeWithText(chip).performClick()
            repeat(20) { Thread.sleep(20); settle() } // They are sorted out beside the main thread.
            compose.onNodeWithText(long).assertExists()
            look("library $chip")
        }
    }

    @Test fun `the library's top is two lines, with the rest in menus`() {
        var tab = MusicTab.LIBRARY
        var added = 0
        show { MusicTextTheme { Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(top = 40.dp)) {
            MusicTopNavigation(tab, { tab = it }, MusicPlayerStore.State(), "Someone", null, false, {}, {}, {}, {}, {}, {}, MusicBarButtons(), remember { FocusRequester() })
            MusicLibraryScreen(likedOnSpotify, emptyList(), emptyList(), null, emptyList(), emptyList(), emptyList(), {}, false, {}, {}, { added++ }, {}, {}, {}, {}, { _, _ -> }, {}, {})
        } } }
        repeat(20) { Thread.sleep(20); settle() }
        look("library top")
        assertEquals("Playlists is beside More", compose.onNodeWithText("Playlists").place().run { top + bottom }.value, compose.onNodeWithContentDescription("More").place().run { top + bottom }.value, 2f)
        tap("More")
        settle(15)
        touch.picture(compose, "$size library more")
        compose.onNodeWithText("Show as List").performClick()
        settle(15)
        tap("More")
        settle(15)
        compose.onNodeWithText("New Playlist").performClick()
        settle(15)
        assertEquals(1, added)
        look("library list")
        compose.onNodeWithText("Library").performClick()
        settle(15)
        touch.picture(compose, "$size library pages")
        compose.onNodeWithText("Radio").performClick()
        settle()
        assertEquals(MusicTab.RADIO, tab)
    }

    @Test fun `Local's buttons, two and More`() {
        mockkObject(MusicDriveUploader) // Its sign-in is kept with a key only a real phone has
        every { MusicDriveUploader.init(any()) } returns Unit
        page(back = false) { MusicLocalScreen(onPlay = { _, _ -> }) }
        look("local")
        tap("More")
        settle(15)
        touch.picture(compose, "$size local more")
    }

    @Test fun `Radio's top`() {
        val stations = (1..9).map { RadioStation("s$it", "Station $it", "https://a.invalid/$it", null, "Spain", "ES", listOf("news", "pop", "classical", "oldies"), "MP3", 128, "https://a.invalid") }
        mockkObject(RadioBrowserApi)
        coEvery { RadioBrowserApi.popular(any()) } returns stations
        coEvery { RadioBrowserApi.allInCountry(any()) } returns stations
        coEvery { RadioBrowserApi.topCountries(any()) } returns emptyList()
        RadioLibrary.setCountry("ES")
        playing(stations[0].toSong())
        page(back = false) { RadioTab() }
        look("radio page")
    }

    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `the library's top in German`() {
        page(back = false) { MusicLibraryScreen(likedOnSpotify, emptyList(), emptyList(), null, emptyList(), emptyList(), emptyList(), {}, false, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}) }
        look("library german")
    }

    @Test fun `your own songs by an artist`() {
        val artist = byArtist(likedOnSpotify).first { it.name == "Artist 1" }
        val (songs, sections) = libraryPage(artist.pageId, likedOnSpotify, "Albums")
        page { MusicDetailScreen(MusicDetailState(open = true, browseId = artist.pageId, title = artist.name, type = artist.type, songs = songs, sections = sections), {}, {}, {}, {}, { _, _ -> }, {}, pageArt = it) }
        look("own artist")
    }

    private val story = "Tame Impala (Kevin Parker) has officially released his fourth studio album, The Slow Rush.\n\n" + List(6) {
        "Featuring the tracks Lost In Yesterday, Borderline & It Might Be Time. The Slow Rush was recorded between Los Angeles and Parker's studio in his hometown of Fremantle, Australia."
    }.joinToString("\n\n")

    private fun detail(type: BrowseType, title: String, art: String) = page {
        MusicDetailScreen(
            MusicDetailState(open = true, browseId = "UC1", title = title, type = type, description = story, thumbnailUrl = art, songs = (1..9).map(::song)),
            {}, {}, {}, {}, { _, _ -> }, {}, pageArt = it
        )
    }

    private fun buttonsOnOneLine() = listOf("Shuffle", "Download All", "Pin").forEach {
        assertEquals("$it is beside Play", compose.onNodeWithText("Play").place().run { top + bottom }.value, compose.onNodeWithContentDescription(it).place().run { top + bottom }.value, 2f)
    }

    /** The story over the whole screen, at its start and its end. */
    private fun readMore(name: String) {
        compose.onNodeWithContentDescription("Read more").performClick()
        settle()
        val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, STATUS_BAR, 0, 0)).setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48)).build()
        compose.runOnUiThread { roots().forEach { ViewCompat.dispatchApplyWindowInsets(it, insets) } }
        settle()
        touch.picture(compose, "$size $name")
        val first = compose.onNodeWithText("Tame Impala (Kevin Parker) has officially released his fourth studio album, The Slow Rush.").place()
        val screen = compose.onAllNodes(isRoot()).fetchSemanticsNodes().last().size.width / 2f
        assertTrue("The text goes across the screen", (first.right - first.left).value > screen * 0.85f)
        compose.onAllNodes(hasScrollAction()).onLast().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 9000f) }
        settle()
        touch.picture(compose, "$size $name end")
        compose.onAllNodesWithContentDescription("Back").onLast().performClick()
        settle()
        assertEquals(0, compose.onAllNodesWithText("Featuring", substring = true).fetchSemanticsNodes().count { it.root != compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().root })
    }

    @Test fun `an artist's buttons are on one line and the story fills the screen`() {
        playing(song(1))
        detail(BrowseType.ARTIST, "Tame Impala", video(600, 600))
        look("artist")
        buttonsOnOneLine()
        readMore("artist story")
    }

    @Test fun `an album's story, with a long name`() {
        playing(song(1))
        detail(BrowseType.ALBUM, long, arts[0])
        look("album story page")
        buttonsOnOneLine()
        readMore("album story")
    }

    @Test fun `a description without a picture starts under Back`() {
        show { SynopsisOverlay(long, story) { closed++ } }
        touch.picture(compose, "$size story plain")
        assertTrue(compose.onAllNodesWithText(long).onLast().place().top >= compose.onNodeWithContentDescription("Back").place().bottom)
        tap("Back")
        assertEquals(1, closed)
    }

    /** A picture with a grid and a disc, to see what of it shows; [bars]: black ones above and under it, as some videos have. */
    private fun video(width: Int, height: Int, bars: Int = 0): String {
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(picture).apply {
            drawColor(0xFF000000.toInt())
            clipRect(0, bars, width, height - bars)
            drawColor(0xFFB06A3A.toInt())
            val line = Paint().apply { color = 0xFFFFFFFF.toInt(); strokeWidth = 3f }
            for (x in 0..width step 60) drawLine(x.toFloat(), 0f, x.toFloat(), height.toFloat(), line)
            for (y in 0..height step 60) drawLine(0f, y.toFloat(), width.toFloat(), y.toFloat(), line)
            drawCircle(width / 2f, height / 2f, height / 5f, Paint().apply { color = 0xFF2A7AC0.toInt() })
        }
        val file = File.createTempFile("video", ".png")
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) }
        return "file://${file.path}"
    }

    private fun home(name: String, title: String, art: String) {
        playing(song(1))
        show {
            CompositionLocalProvider(LocalStatusBarRoom provides { STATUS_BAR }) {
                MusicTextTheme {
                    val hero = remember { MusicHeroState() }
                    val state = MusicPlayer.state.value
                    Box(Modifier.fillMaxSize().padding(top = (STATUS_BAR / 2).dp).pageBackground(NuvioTheme.colors.Page)) {
                        MusicHeroBackdrop(hero)
                        Column(Modifier.fillMaxSize()) {
                            MusicTopNavigation(MusicTab.HOME, {}, state, "Someone", null, false, {}, {}, {}, {}, {}, {}, MusicBarButtons(), remember { FocusRequester() })
                            Box(Modifier.weight(1f)) {
                                val shelf = HomeShelf("More From Twisted Sister", listOf(ShelfItem(title, "Twisted Sister", art, "v1", null), ShelfItem("Another", "Someone", art, "v2", null)))
                                MusicHomeScreen(MusicHomeState(loading = false, shelves = listOf(shelf)), onShelfItemClick = { _, _ -> }, onHeroDetails = {}, onLoadMore = {}, onRetry = {}, hero = hero, recentSongs = (1..6).map(::song))
                            }
                            MusicMiniPlayer(state, {}, {})
                        }
                    }
                }
            }
        }
        settle(20)
        look(name)
    }

    @Test fun `home's picture fills the top, a wide one`() = home("home wide", "We're Not Gonna Take It", video(1280, 720))
    @Test fun `home's picture without a video's black bars`() = home("home bars", "We're Not Gonna Take It", video(480, 360, bars = 45))
    @Test fun `home's picture, a square cover and a long name`() = home("home square", long, video(600, 600))

    private fun swipeUp() { compose.onAllNodes(hasScrollAction()).onLast().performTouchInput { swipeUp() }; settle(20) }

    private fun party(name: String) {
        MobileMode.phoneDevice = true
        val field = MusicPartyManagerStore::class.java.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") val party = field.get(MusicPartyManager) as MutableStateFlow<MusicPartyState>
        party.value = MusicPartyState(error = "No network address")
        show { MusicTextTheme { Box(Modifier.fillMaxSize().padding(top = (STATUS_BAR / 2).dp)) { MusicPartyScreen { closed++ } } } }
        look("party start $name")
        swipeUp()
        compose.onNodeWithText(ApplicationProvider.getApplicationContext<android.content.Context>().getString(R.string.music_party_start_button)).assertIsDisplayed()
        look("party start $name end")
        assertEquals("Nothing about a TV", 0, compose.onAllNodesWithText("TV", substring = true).fetchSemanticsNodes().size)
        playing(song(3))
        party.value = MusicPartyState(true, "http://192.168.100.100:45678/party/0123456789/", additions = 12, requireApproval = true, pending = (1..5).map { PartyPendingRequest("$it", song(it), "g", "Maximilian") })
        settle()
        look("party on $name")
        swipeUp()
        look("party on $name down")
        repeat(4) { swipeUp() }
        look("party on $name end")
    }

    @Test fun `the phone's own party`() = party("")
    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `the phone's own party in German`() = party("german")

    @Test fun `Party opens this phone's own page, and the TV's only while connected to it`() {
        MobileMode.phoneDevice = true
        var opened = 0
        val tv = MutableStateFlow(PhoneTvState(tvs = listOf(NearbyTv("1", "Nvidia Shield", "10.0.0.2", 1), NearbyTv("2", "Nvidia Shield (2)", "10.0.0.3", 1))))
        mockkObject(PhoneTvLink)
        every { PhoneTvLink.state } returns tv
        show { MusicTextTheme { Box(Modifier.padding(top = 40.dp)) {
            var settings by remember { mutableStateOf(false) }
            MusicTopNavigation(
                MusicTab.HOME, {}, MusicPlayerStore.State(), "Someone", null, false, {}, {}, {}, { settings = true }, { opened++ }, {}, MusicBarButtons(), remember { FocusRequester() },
                settings = if (settings) { { bar -> MusicSettingsScreen(bar, { settings = false }, {}) { MusicPartyAndAccount(false, "Someone", { settings = false; opened++ }) { settings = false } } } } else null
            )
        } } }
        assertEquals("Its own button only while one is on", 0, compose.onAllNodesWithContentDescription("Party").fetchSemanticsNodes().size)
        tap("Music Settings")
        settle(15)
        touch.picture(compose, "$size top settings")
        compose.onNodeWithText("Someone").assertExists()
        compose.onNodeWithText("Party").performClick()
        settle()
        assertEquals(1, opened)
        assertFalse(PhoneTvPages.isOpen)
        tv.value = tv.value.copy(connected = true, tv = tv.value.tvs.first(), now = TvState(party = OnTvParty(running = true)))
        settle()
        tap("Party")
        assertEquals(1, opened)
        assertTrue(PhoneTvPages.isOpen && PhoneTvPages.party)
        PhoneTvPages.close()
    }

    private companion object { const val STATUS_BAR = 104 }
}

/** The same on a small phone. */
@Config(sdk = [34], qualifiers = "w360dp-h640dp-port-xhdpi", application = LayoutTestApp::class)
class MusicUprightSmallTest : MusicUprightTest() { override val size = "small" }

/** The same on a tablet held upright. */
@Config(sdk = [34], qualifiers = "w800dp-h1280dp-port-xhdpi", application = LayoutTestApp::class)
class MusicUprightTabletTest : MusicUprightTest() { override val size = "tablet" }
