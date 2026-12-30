package com.nuvio.tv.music

import android.Manifest
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.MoodGenreSection
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import com.nuvio.tv.radio.RadioTab
import com.nuvio.tv.radio.prepareRadio
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.NuTubeSearchState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Where the remote's arrows go on Music's pages, under the real top bar. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MusicRemoteTest {
    @get:Rule val compose = createComposeRule()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
    private val tab = FocusRequester()

    private fun song(i: Int) = Song("v$i", "Song $i", "Artist $i", "https://a.invalid/$i", durationText = "3:0$i", albumName = "Record $i")
    private val songs = (1..9).map(::song)
    private fun card(i: Int) = ShelfItem("Album $i", "Artist $i", "https://a.invalid/$i", null, "MPRE$i")
    private fun track(i: Int) = ShelfItem("Track $i", "Artist $i", "https://a.invalid/$i", "t$i", null)
    private val albums = HomeShelf("New Albums", (1..8).map(::card), "For you")
    private val tracks = HomeShelf("Trending", (1..9).map(::track), layout = ShelfLayout.LIST)
    private val moods = (1..12).map { MoodGenre("Mood $it", "mood$it", null, "https://a.invalid/$it", null) }
    private val curation = MusicCuration(
        quickPicks = songs.take(6),
        dailyMixes = (1..4).map { MusicCuratedMix("m$it", "Daily Mix $it", listOf("Artist $it"), listOf(song(it))) },
        discoverWeekly = MusicCuratedMix("dw", "Discover Weekly", listOf("Ivy Coast"), listOf(song(9))),
        releaseRadar = (1..6).map { MusicRelease("Release $it", "Artist $it", 2026, null, "MPRE$it", null) },
        fansAlsoLike = (1..6).map { MusicRelatedArtist("Relative $it", "UC$it", null) }
    )

    @Before fun openMusic() {
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) {} }
        repeat(100) { if (opening.isActive) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        assertTrue(opening.isCompleted)
        prepareRadio(ApplicationProvider.getApplicationContext())
    }

    @After fun closeMusic() { MusicRuntime.current?.close(ApplicationProvider.getApplicationContext()); unmockkAll() }

    private fun settle() = repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); compose.waitForIdle() }

    private fun open(on: MusicTab, title: String? = null, down: FocusRequester? = null, search: NuTubeSearchState = NuTubeSearchState(), page: @Composable () -> Unit) {
        asTelevision()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme { MusicTextTheme { CompositionLocalProvider(LocalInputModeManager provides remote) {
                Column(Modifier.fillMaxSize()) {
                    MusicTopNavigation(
                        on, {}, MusicPlayerStore.State(song = song(7), isPlaying = true), "John", null, false, {}, {}, {}, {}, {}, {}, remember { MusicBarButtons() }, tab,
                        search = search, pageTitle = title, downTarget = down
                    )
                    Box(Modifier.weight(1f).fillMaxWidth().musicPageEdges { (on != MusicTab.SEARCH && tab.tryRequestFocus()) || search.iconFocus.tryRequestFocus() }) { page() }
                }
            } } }
        }
        settle()
    }

    private fun name(node: SemanticsNode): String = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
        ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty().ifBlank { "?" }

    private fun lit(): SemanticsNode? = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()
    private fun at(node: SemanticsNode?) = node?.boundsInRoot?.let { "${name(node).take(40)}@${(it.center.x / 2).toInt()},${(it.center.y / 2).toInt()}" } ?: "NOTHING"

    private fun press(way: Key) {
        (if (lit() != null) compose.onNode(isFocused()) else compose.onRoot()).performKeyInput { pressKey(way) }
        settle()
    }

    /** Presses [way] and checks that [name] is highlighted then. */
    private fun go(way: Key, name: String) {
        val from = at(lit())
        press(way)
        assertTrue("$way from $from should reach $name, not ${at(lit())}", lit()?.let(::name).orEmpty().contains(name))
    }
    private fun light(name: String) { compose.onNode(hasClickAction() and (hasContentDescription(name) or hasText(name))).performSemanticsAction(SemanticsActions.RequestFocus); settle() }

    /** From everything on the page, Left and Right stay on it, and Up leaves it only for the tab you're on (or Search, on its pages). */
    private fun walk(tabName: String) {
        val bar = 60 * compose.density.density
        val problems = linkedSetOf<String>()
        val ids = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .filter { it.boundsInRoot.height > 0 && it.boundsInRoot.top > bar && it.config.getOrNull(SemanticsActions.RequestFocus) != null }.map { it.id }
        assertTrue("Nothing to check", ids.isNotEmpty())
        for (id in ids) for (way in listOf(left, right, up)) {
            if (runCatching { compose.onNode(SemanticsMatcher("id") { it.id == id }).performSemanticsAction(SemanticsActions.RequestFocus) }.isFailure) break // Scrolled away
            settle()
            val from = at(lit())
            press(way)
            val now = lit()
            if (now == null || now.boundsInRoot.top < bar && (way != up || name(now) != tabName)) problems += "$way from $from goes to ${at(now)}"
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun `the arrows stay on the page - home`() { open(MusicTab.HOME) { MusicHomeScreen(MusicHomeState(loading = false, shelves = listOf(albums, tracks), curation = curation), onShelfItemClick = { _, _ -> }, onHeroDetails = {}, onLoadMore = {}, onRetry = {}, moods = moods, recentSongs = songs, likedCount = 3) }; walk("Home") }
    @Test fun `the arrows stay on the page - new`() { open(MusicTab.DISCOVER) { MusicNewScreen(MusicExploreState(loading = false, releases = listOf(albums), charts = listOf(tracks)), {}, { _, _ -> }, {}) }; walk("Discover") }
    @Test fun `the arrows stay on the page - discover`() { open(MusicTab.DISCOVER) { MusicDiscoverScreen(curation, false, false, {}, {}, {}, {}, {}, null) }; walk("Discover") }
    @Test fun `the arrows stay on the page - moods`() { open(MusicTab.SEARCH, "Search") { MusicMoodBrowser(listOf(MoodGenreSection("Moods", moods), MoodGenreSection("Genres", moods)), {}) }; walk("Search") }
    @Test fun `the arrows stay on the page - results`() {
        val filter = FocusRequester(); val box = NuTubeSearchState()
        open(MusicTab.SEARCH, "ivy", filter, box) { MusicSearchScreen(MusicSearchState(query = "ivy", submitted = true, rows = listOf(SearchResult.TopTrack(song(2))) + songs.map { SearchResult.Track(it) }), {}, {}, {}, {}, {}, {}, filterFocus = filter, searchFocus = box.iconFocus) }
        walk("Search")
    }
    private fun detail(type: BrowseType, about: String) = open(MusicTab.LIBRARY) { MusicDetailScreen(MusicDetailState(open = true, browseId = "MPRE1", title = "Title", subtitle = "Artist 1", type = type, songs = songs, description = about, sections = listOf(albums)), {}, {}, {}, {}, { _, _ -> }, {}) }
    @Test fun `the arrows stay on the page - album`() { detail(BrowseType.ALBUM, ""); walk("Library") }
    @Test fun `the arrows stay on the page - artist`() { detail(BrowseType.ARTIST, "They formed in a garage behind a laundromat and have since recorded everything on their own. ".repeat(6)); walk("Library") }
    @Test fun `the arrows stay on the page - local playlist`() { open(MusicTab.LIBRARY) { MusicLocalPlaylistScreen(StoredPlaylist("p", "Mine", songs.map { it.toStored() }), {}, {}, {}, {}) }; walk("Library") }
    @Test fun `the arrows stay on the page - liked`() { open(MusicTab.HOME) { MusicLikedSongsScreen(songs, emptyList(), {}, { _, _ -> }, remember { MusicPageArt() }) }; walk("Home") }
    @Test fun `the arrows stay on the page - library`() { open(MusicTab.LIBRARY) { MusicLibraryScreen(songs, songs, (1..6).map { StoredPlaylist("p$it", "Playlist $it", songs.map { s -> s.toStored() }) }, null, emptyList(), emptyList(), emptyList(), {}, false, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}) }; walk("Library") }
    @Test fun `the arrows stay on the page - local`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_EXTERNAL_STORAGE)
        fun put(field: String, value: Any) { LocalMusicRepository.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(LocalMusicRepository).let { @Suppress("UNCHECKED_CAST") (it as MutableStateFlow<Any>).value = value } }
        mockkObject(MusicSecurePreferencesStore.Companion) // Android's key store isn't here.
        every { MusicSecurePreferencesStore.create(any(), any()) } answers { app.getSharedPreferences(secondArg(), 0) }
        put("_tracks", songs); put("_scanned", true)
        open(MusicTab.LOCAL) { MusicLocalScreen({ _, _ -> }) }; walk("Local")
    }
    @Test fun `the arrows stay on the page - radio`() { open(MusicTab.RADIO) { RadioTab(onPlayed = {}) }; walk("Radio") }

    private val left = Key.DirectionLeft
    private val right = Key.DirectionRight
    private val up = Key.DirectionUp
    private val down = Key.DirectionDown

    @Test fun `Liked Songs`() {
        open(MusicTab.LIBRARY) { MusicLikedSongsScreen(songs, emptyList(), {}, { _, _ -> }, remember { MusicPageArt() }) }
        light("Back")
        go(down, "Play")
        go(left, "Play")
        compose.picture("liked play")
        listOf("Shuffle", "Download All").forEach { go(right, it); go(down, "Song 1"); compose.picture("liked first song"); go(up, "Sorted by"); go(up, "Play"); go(right, "Shuffle"); if (it != "Shuffle") go(right, it) }
        compose.picture("liked download")
        go(right, "Search in This List")
        go(right, "Search in This List")
        compose.picture("liked search")
        go(down, "Song 1")
        go(down, "Song 2")
        go(up, "Song 1")
        go(up, "Sorted by")
        compose.picture("liked sort")
        go(right, "Sorted by")
        listOf("Downloaded", "This TV", "YouTube Music", "All").forEach { go(left, it) }
        go(down, "Song 1")
        go(up, "Sorted by")
        go(up, "Play")
        go(up, "Back")
        go(up, "Library")
    }

    @Test fun `your own playlist`() {
        open(MusicTab.LIBRARY) { MusicLocalPlaylistScreen(StoredPlaylist("p", "Mine", songs.map { it.toStored() }), {}, {}, {}, {}) }
        listOf("Shuffle", "Download All", "Delete Playlist", "Delete Playlist").forEach { go(right, it) }
        compose.picture("playlist delete")
        go(down, "Song 1")
        go(up, "Play") // Never Delete Playlist
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `an artist`() {
        detail(BrowseType.ARTIST, "They formed in a garage behind a laundromat and have since recorded everything on their own. ".repeat(6))
        compose.picture("artist open")
        go(up, "Read more")
        go(left, "Read more")
        go(right, "Read more")
        go(down, "Play")
        go(right, "Shuffle"); go(right, "Download All"); go(right, "Pin"); go(right, "Pin")
        compose.picture("artist pin")
        go(down, "Song 1")
        go(up, "Play"); go(up, "Read more"); go(up, "Back"); go(up, "Library")
    }

    @Test fun `Discover and its rows`() {
        open(MusicTab.DISCOVER) { MusicDiscoverScreen(curation, false, false, {}, {}, {}, {}, {}, null) }
        light("Discover")
        go(down, "Discover Weekly"); go(right, "New"); go(right, "Daily Mix 1"); go(right, "Daily Mix 1")
        go(up, "Discover")
        go(down, "Discover Weekly"); go(down, "Daily Mix 2"); go(down, "Release 1")
        (2..6).forEach { go(right, "Release $it") }
        go(right, "Release 6")
        (5 downTo 1).forEach { go(left, "Release $it") }
        go(left, "Release 1")
    }

    @Test fun `search results`() {
        val filter = FocusRequester(); val box = NuTubeSearchState()
        open(MusicTab.SEARCH, "ivy", filter, box) { MusicSearchScreen(MusicSearchState(query = "ivy", submitted = true, rows = listOf(SearchResult.TopTrack(song(2))) + songs.map { SearchResult.Track(it) }), {}, {}, {}, {}, {}, {}, filterFocus = filter, searchFocus = box.iconFocus) }
        light("Radio Stations")
        go(right, "Radio Stations")
        go(up, "Search")
        go(down, "All")
        go(down, "TOP RESULT"); go(down, "Song 1"); go(up, "Show All"); go(right, "Show All"); go(left, "Show All"); go(down, "Song 1"); go(up, "Show All"); go(up, "TOP RESULT")
    }

    @Test fun `Library's buttons name themselves under them`() {
        open(MusicTab.LIBRARY) { MusicLibraryScreen(songs, songs, emptyList(), null, emptyList(), emptyList(), emptyList(), {}, false, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}) }
        light("New Playlist")
        compose.picture("library new playlist")
        val button = lit()!!.boundsInRoot
        go(right, "New Playlist")
        assertTrue("It keeps its size", button.width < button.height * 1.2f)
        go(up, "Library")
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `Back goes to the card a page was opened from`() {
        var pages by mutableStateOf(listOf("home"))
        lateinit var places: MusicPagePlaces
        open(MusicTab.HOME) {
            places = rememberMusicPagePlaces()
            var back by remember { mutableStateOf(false) }
            LaunchedEffect(pages) { back = places.update(pages); if (back) places.goBack() }
            places.Show(pages.last()) {
                LazyColumn(Modifier.fillMaxSize()) { items(30) { i -> MusicButton("${pages.last()} $i", { pages = pages + "page" }) } }
            }
        }
        light("home 0")
        (1..20).forEach { go(down, "home $it") }
        press(Key.DirectionCenter)
        assertTrue(pages.last() == "page")
        light("page 0")
        go(down, "page 1")
        pages = listOf("home")
        repeat(3) { settle() }
        assertTrue("Back should reach home 20, not ${at(lit())}", name(lit()!!) == "home 20")
    }

    /** The keys go past [com.nuvio.tv.launcher.PipWindow] first, as in the app. */
    @Test fun `letting go after stopping the music presses nothing`() {
        asTelevision()
        compose.mainClock.autoAdvance = false
        var playing by mutableStateOf(true)
        val pressed = mutableListOf<String>()
        compose.setContent {
            NuvioTheme { MusicTextTheme { CompositionLocalProvider(LocalInputModeManager provides remote) {
                Column(Modifier.fillMaxSize().onPreviewKeyEvent { com.nuvio.tv.launcher.PipWindow.onKey(it.nativeKeyEvent) }) {
                    MusicTopNavigation(
                        MusicTab.HOME, {}, MusicPlayerStore.State(song = song(7).takeIf { playing }, isPlaying = playing), "John", null, false,
                        { pressed += "player" }, { playing = false }, { pressed += "account" }, { pressed += "settings" }, { pressed += "party" }, {},
                        remember { MusicBarButtons() }, tab, search = NuTubeSearchState()
                    )
                }
            } } }
        }
        settle()
        light("Song 7")
        compose.onNode(isFocused()).performKeyInput { keyDown(Key.DirectionCenter); advanceEventTime(1_200) }
        settle()
        assertTrue(!playing)
        light("Party")
        compose.onNode(isFocused()).performKeyInput { keyUp(Key.DirectionCenter) }
        settle()
        assertTrue("$pressed", pressed.isEmpty())
        press(Key.DirectionCenter)
        assertTrue("$pressed", pressed == listOf("party"))
    }
}
