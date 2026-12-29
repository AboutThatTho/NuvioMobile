package com.nuvio.tv.ui.screens.discover

import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.nuvio.tv.mobile.LocalMobileBarRoom
import com.nuvio.tv.mobile.LocalPhoneNav
import com.nuvio.tv.mobile.MobileBarRoom
import com.nuvio.tv.mobile.mobilePage
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.LaunchedEffect
import org.junit.Assert.assertFalse
import com.nuvio.tv.domain.model.DiscoverTitle
import com.nuvio.tv.domain.model.DiscoverRatingEntry
import com.nuvio.tv.domain.model.DiscoverRating
import com.nuvio.tv.core.discover.DiscoverTime
import com.nuvio.tv.core.discover.DiscoverWatch
import com.nuvio.tv.core.discover.DiscoverTasteSummary
import com.nuvio.tv.core.discover.DiscoverTastePerson
import com.nuvio.tv.core.discover.DiscoverStats
import com.nuvio.tv.core.discover.DiscoverStatsGenre
import com.nuvio.tv.core.discover.DiscoverStatsMonth
import com.nuvio.tv.core.discover.DiscoverStatsSpan
import com.nuvio.tv.core.discover.DiscoverStatsTitle
import com.nuvio.tv.core.discover.DiscoverTasteBar
import androidx.compose.ui.text.TextLayoutResult
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.allowHardware
import com.nuvio.tv.core.discover.DiscoverAnswers
import com.nuvio.tv.core.discover.DiscoverCountryRow
import com.nuvio.tv.core.discover.DiscoverCountryTitle
import com.nuvio.tv.core.discover.DiscoverPickDetail
import com.nuvio.tv.core.discover.DiscoverReadyMixes
import com.nuvio.tv.core.discover.DiscoverReadyTab
import com.nuvio.tv.domain.model.DiscoverMix
import com.nuvio.tv.domain.model.DiscoverPick
import com.nuvio.tv.domain.model.DiscoverProfile
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsState
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsViewModel
import com.nuvio.tv.ui.discover.DiscoverRatingViewModel
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.testing.phoneClock
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate

/** Discover's page as the remote walks it: the picks, the channels and the country. */
@OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class DiscoverPagesTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val tablet = TabletPill()
    private var onTablet = false

    private fun art(name: String, w: Int, h: Int, a: Int, b: Int): String {
        val file = File.createTempFile(name, ".png")
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(IntArray(w * h) { if ((it % w / 40 + it / w / 40) % 2 == 0) a else b }, 0, w, 0, 0, w, h)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
        return "file://${file.path}"
    }
    private val backdrop = art("back", 1280, 720, 0xFF35607A.toInt(), 0xFF2A4C62.toInt())
    private val poster = art("poster", 342, 513, 0xFF8A4B2D.toInt(), 0xFF6E3A22.toInt())

    private fun pick(id: Int, tv: Boolean = true) = DiscoverPick(
        id, tv, "Title $id", poster, backdrop, released = "2019-01-01", rating = 8.1f, votes = 500,
        overview = "A long line about what happens to everyone in this one, enough of it to need a second line on the page and then to be cut."
    )

    private val picks = List(12) { pick(it, tv = it != 1) }
    private val state = MutableStateFlow(
        DiscoverScreenState(row = picks, rowLoading = false, hero = DiscoverShownPick(picks[0], DiscoverPickDetail(3, 48, true, "TV-14")))
    )
    private var lastFocus = DISCOVER_FOCUS_FOR_YOU
    private var opened: String? = null

    private val picksModel = mockk<DiscoverViewModel>(relaxed = true).also { model ->
        every { model.state } returns state
        every { model.savedRows } returns MutableStateFlow(emptySet())
        every { model.profiles } returns MutableStateFlow(listOf(UserProfile(1, "Sam", "#3B82F6"), UserProfile(2, "Alex", "#EF4444")))
        every { model.activeProfileId } returns MutableStateFlow(1)
        every { model.profilePictures } returns MutableStateFlow(emptyMap())
        every { model.focusPending } returns null
        every { model.focusKey } answers { lastFocus }
        every { model.focusKey = any() } answers { lastFocus = firstArg() }
        every { model.focusPick(any()) } answers { state.update { it.copy(hero = DiscoverShownPick(firstArg())) } }
        every { model.focusTab(any()) } answers { state.update { it.copy(tab = firstArg()) } }
        every { model.pressWatch(any()) } answers { state.update { it.copy(answers = it.answers.pressWatch(firstArg())) } }
    }
    private val country = MutableStateFlow(
        DiscoverCountryState(
            country = "US", on = true, box = "US", loading = false,
            rows = mapOf(
                DiscoverCountryRow.TOP to List(10) { DiscoverCountryTitle(pick(100 + it), rank = it + 1, watched = it == 2) },
                DiscoverCountryRow.MADE to List(6) { DiscoverCountryTitle(pick(200 + it)) }
            )
        )
    )
    private val countryModel = mockk<DiscoverCountryViewModel>(relaxed = true).also { model ->
        every { model.state } returns country
        every { model.focusTitle(any()) } answers { country.update { it.copy(focused = firstArg<DiscoverCountryTitle>().pick.key) } }
        every { model.choose(any()) } answers { country.update { DiscoverCountryState(country = firstArg(), on = true, box = "US", loading = false) } }
    }
    private val ready = MutableStateFlow(readyTab(DiscoverReadyTab.CLASSIC))
    private fun readyTab(tab: DiscoverReadyTab) = DiscoverReadyState(
        tab = tab,
        tiles = DiscoverReadyMixes.tab(tab, false, LocalDate.of(2026, 12, 20), "US").map { DiscoverReadyTileState(it, backdrop, listOf("Cheers", "Taxi", "Frasier", "Wings"), true) }
    )
    private val readyModel = mockk<DiscoverReadyMixesViewModel>(relaxed = true).also { model ->
        every { model.state } returns ready
        every { model.focusTab(any()) } answers { ready.value = readyTab(firstArg()) }
        every { model.focusMix(any()) } answers { ready.update { it.copy(focused = firstArg()) } }
    }
    private val addModel = mockk<DiscoverAddToMixViewModel>(relaxed = true).also { every { it.mixes } returns MutableStateFlow(listOf(DiscoverMix("m", "Sunday"))) }

    private val tasteState = DiscoverTasteState(
        profile = DiscoverProfile(ratings = List(12) { DiscoverTitle("tmdb:$it", "series", "Title $it", poster) }.associate { it.id to DiscoverRatingEntry(it, DiscoverRating.LOVE, 1L) }),
        summary = DiscoverTasteSummary(
            genres = listOf(DiscoverTasteBar("35", .8f), DiscoverTasteBar("16", .5f), DiscoverTasteBar("18", .4f)),
            decades = listOf(DiscoverTasteBar("1980", .1f), DiscoverTasteBar("1990", .3f), DiscoverTasteBar("2000", .5f), DiscoverTasteBar("2010", .9f), DiscoverTasteBar("2020", .7f)),
            countries = listOf(DiscoverTasteBar("US", .9f), DiscoverTasteBar("GB", .3f), DiscoverTasteBar("CA", .1f)),
            directors = List(8) { DiscoverTastePerson(it, "Director $it") },
            actors = List(8) { DiscoverTastePerson(50 + it, "Actor $it") }
        ),
        done = 9, total = 9, titlesUsed = 90, watchedCount = 240,
        shaping = List(12) { DiscoverShapingTitle("tt$it", "series", "Shaping $it", poster, DiscoverRating.LOVE) },
        nudge = pick(300)
    )
    private val taste = MutableStateFlow(tasteState)
    private val shows = List(4) { DiscoverStatsTitle("s$it", "series", if (it == 3) "Only Murders in the Building" else "Show $it", poster, backdrop, 142 - it * 40) }
    private val stats = MutableStateFlow<DiscoverStats?>(
        DiscoverStats(
            titles = 44, episodes = 386, showMinutes = 10_800, filmMinutes = 2_040,
            genres = listOf(35 to 35, 18 to 19, 99 to 10, 10751 to 9, 28 to 7, 16 to 6, null to 14).map { (genre, percent) -> DiscoverStatsGenre(genre, percent, percent / 100f, percent, shows) },
            mostWatched = shows,
            decades = listOf(1960, 1980, 1990, 2000, 2010, 2020).mapIndexed { index, decade -> DiscoverTasteBar("$decade", (index + 1) / 6f) },
            countries = tasteState.summary.countries,
            month = DiscoverStatsMonth(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 23), DayOfWeek.MONDAY, List(23) { if (it == 19) 7 else if (it % 7 == 0) 0 else it % 7 })
        )
    )
    private val span = MutableStateFlow(DiscoverStatsSpan.ALL)
    private val tasteRow = MutableStateFlow<TasteRowChoice?>(null)
    private val tasteModel = mockk<DiscoverTasteViewModel>(relaxed = true).also { model ->
        every { model.state } returns taste
        every { model.stats } returns stats
        every { model.statsSpan } returns span
        every { model.showSpan(any()) } answers { span.value = firstArg() }
        every { model.rowShown } returns tasteRow
        every { model.showRow(any()) } answers { tasteRow.value = TasteRowChoice(0, firstArg()) }
    }

    /** hiltViewModel() finds these already made. */
    private val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }.also { owner ->
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                listOf(countryModel, readyModel, addModel, tasteModel).first { modelClass.isInstance(it) } as T
        }
        val made = ViewModelProvider(owner, factory)
        made[DiscoverCountryViewModel::class.java]
        made[DiscoverReadyMixesViewModel::class.java]
        made[DiscoverAddToMixViewModel::class.java]
        made[DiscoverTasteViewModel::class.java]
    }

    private val ratings = mockk<DiscoverRatingViewModel>(relaxed = true)

    private fun settle(times: Int = 6) = repeat(times) { compose.mainClock.advanceTimeBy(200); Thread.sleep(5); compose.waitForIdle() }
    private fun press(keys: List<Key>) = keys.forEach { key -> compose.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }; settle(3) }
    private fun press(key: Key) = press(listOf(key))
    private fun named(name: String) = compose.onNodeWithContentDescription(name)

    /** From the row of moods: up past the title's buttons to the page's main tabs. */
    private fun toKinds() {
        press(listOf(Key.DirectionUp, Key.DirectionUp))
        compose.onNodeWithText("All").assertIsFocused()
    }

    /** The window's own Back: a key sent to the page alone doesn't reach it. */
    private lateinit var back: androidx.activity.OnBackPressedDispatcher

    private fun show(onMixes: Boolean = false) {
        val posters = mockk<PosterOptionsViewModel>(relaxed = true)
        every { posters.controller.state } returns MutableStateFlow(PosterOptionsState())
        coEvery { posters.controller.isInLibrary(any()) } returns false
        every { ratings.profile } returns MutableStateFlow(DiscoverProfile())
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext<android.content.Context>()).allowHardware(false).coroutineContext(Dispatchers.Main.immediate).build()) // Robolectric cannot decode two pictures at once
        compose.setContent {
            NuvioTheme {
                back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    val page = @androidx.compose.runtime.Composable {
                    DiscoverScreen(
                        onOpenTitle = { id, _ -> opened = id },
                        onOpenPicker = {},
                        onOpenPerson = { _, _, _ -> },
                        onOpenSlice = {},
                        onAsk = {},
                        startOnMixes = onMixes,
                        viewModel = picksModel,
                        posterOptions = posters,
                        ratings = ratings
                    )
                    }
                    if (fromSearch) FromSearch(page) else if (onTablet) tablet.Page(page) else page()
                }
            }
        }
        settle(10)
    }

    @Test
    fun `on a TV with Modern Sidebar the tabs stand beside the menu's pill`() {
        onTablet = true
        show()
        tablet.assertClear(compose, "tv-discover", top = "Movies")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun `on a tablet the tabs stand beside the menu's pill`() {
        tablet.touch()
        onTablet = true
        show()
        tablet.assertClear(compose, "discover", top = "Movies")
        openChannels()
        tablet.assertClear(compose, "discover-channels", top = "Movies")
        compose.onNodeWithText("Regional").performClick()
        settle(10)
        tablet.assertClear(compose, "discover-regional", top = "Movies")
    }

    @Test
    @Config(qualifiers = "w914dp-h411dp-land-xhdpi")
    fun `on a phone held sideways the names of the buttons stay clear of the tabs under them`() {
        tablet.touch()
        onTablet = true
        show()
        tablet.picture(compose, "sideways-discover")
        val tabs = compose.onNodeWithText("For You").getUnclippedBoundsInRoot().top
        val names = named("Library").getUnclippedBoundsInRoot().bottom + 20.dp // The gap and one line: a name itself is hidden from tests
        assertTrue("names end at $names, tabs start at $tabs", tabs - names >= 6.dp)
    }

    private var fromSearch = false
    private var onPhone = false

    /** [page] opened from Search, as the app does it: with the Back button. */
    @androidx.compose.runtime.Composable
    private fun FromSearch(page: @androidx.compose.runtime.Composable () -> Unit) {
        val nav = rememberNavController()
        val frame: @androidx.compose.runtime.Composable (@androidx.compose.runtime.Composable () -> Unit) -> Unit = { if (onPhone) it() else tablet.Page(it) }
        CompositionLocalProvider(LocalPhoneNav provides nav, LocalMobileBarRoom provides if (onPhone) MobileBarRoom(PHONE_BAR, top = 40.dp) else null) {
            frame {
                NavHost(nav, "home") {
                    listOf("home", "search").forEach { route -> mobilePage(route) { Box(Modifier.fillMaxSize()) } }
                    mobilePage("discover") { CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { page() } }
                }
            }
        }
        LaunchedEffect(Unit) { nav.navigate("search"); nav.navigate("discover") }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun `on a tablet Your Taste opened from Search has the menu, Back and the tabs on one line`() {
        tablet.touch()
        onTablet = true
        fromSearch = true
        taste.update { it.copy(summary = it.summary.copy(backdrops = listOf(art("bright", 1280, 720, 0xFFFFFFFF.toInt(), 0xFFE8E8E8.toInt())))) }
        state.update { it.copy(tab = DiscoverTab.Taste) }
        show()
        tablet.assertClear(compose, "discover-taste", top = "Movies")
        fun at(node: androidx.compose.ui.test.SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot
        val back = at(compose.onNodeWithContentDescription("Back", useUnmergedTree = true))
        val all = at(compose.onNodeWithText("All"))
        val title = at(compose.onNodeWithText("Your Taste"))
        assertTrue("$back $all $title", back.left >= tablet.pill.right && all.left >= back.right && title.top >= all.bottom + 8f)
        assertEquals(all.center.y, back.center.y, 3f)
        compose.onNodeWithText("Your Thumbs (12)").performClick()
        settle(10)
        tablet.assertClear(compose, "discover-thumbs")
        compose.assertTapsFit()
    }

    private fun openChannels() {
        compose.onNodeWithText("Channels").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
    }

    @Test
    fun `the remote walks the picks page and Play opens the title's page`() {
        show()
        compose.onNodeWithText("For You").assertIsFocused()
        val moods = compose.onNodeWithText("For You").getUnclippedBoundsInRoot()
        assertTrue("$moods", moods.top >= named("Play").getUnclippedBoundsInRoot().bottom && moods.bottom <= named("Title 0").getUnclippedBoundsInRoot().top)
        toKinds()
        press(Key.DirectionDown)
        named("Play").assertIsFocused()
        press(listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionRight))
        named("Add to Channel").assertIsFocused()
        press(Key.DirectionRight)
        named("Add to Channel").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("For You").assertIsFocused()
        press(Key.DirectionDown)
        named("Title 0").assertIsFocused()
        press(listOf(Key.DirectionRight, Key.DirectionRight))
        named("Title 2").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("For You").assertIsFocused()
        press(Key.DirectionUp)
        named("Play").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals("tmdb:2", opened)
        press(listOf(Key.DirectionDown, Key.DirectionDown))
        named("Title 2").assertIsFocused()
    }

    @Test
    fun `Add to Channel is there for films and shows, and opens the channels it can go in`() {
        show()
        press(listOf(Key.DirectionDown, Key.DirectionRight))
        named("Title 1").assertIsFocused()
        named("Add to Channel").assertExists()
        press(listOf(Key.DirectionLeft, Key.DirectionUp))
        named("Add to Channel").performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.picture("discover channel")
        press(Key.DirectionDown)
        compose.onNodeWithText("New Custom Channel").assertExists()
        press(Key.Back)
        named("Add to Channel").assertExists()
    }

    @Test
    fun `a word sits in the middle of its pill`() {
        show()
        val pill = compose.onNodeWithText("Channels").getUnclippedBoundsInRoot()
        val text = compose.onAllNodesWithText("Channels", useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
        assertTrue("$text in $pill", text.height < pill.height)
        assertEquals((text.top - pill.top).value, (pill.bottom - text.bottom).value, 0.6f)
        assertEquals((text.left - pill.left).value, (pill.right - text.right).value, 0.6f)
    }

    @Test
    fun `the channels page shows its names whole and making your own is on its row of tabs`() {
        show(onMixes = true)
        press(Key.DirectionUp)
        compose.onNodeWithText("Classic TV").assertIsFocused()
        repeat(3) { press(Key.DirectionRight) }
        press(Key.DirectionRight)
        compose.onNodeWithText("Create Your Own Channel").assertIsFocused()
        val own = compose.onNodeWithText("Create Your Own Channel").getUnclippedBoundsInRoot()
        assertTrue("$own", own.right <= 960.dp && own.top > named("Play").getUnclippedBoundsInRoot().bottom)
        press(Key.DirectionUp)
        named("Play").assertIsFocused()
    }

    @Test
    fun `the country can be changed, also when it has nothing to show`() {
        show()
        toKinds()
        compose.onNodeWithText("Regional").performSemanticsAction(SemanticsActions.RequestFocus)
        press(Key.DirectionCenter)
        settle(10)
        compose.onNodeWithText("Regional").assertIsFocused()
        press(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown))
        compose.onNodeWithContentDescription("Title 100").assertIsFocused()
        press(listOf(Key.DirectionUp, Key.DirectionRight, Key.DirectionRight))
        compose.onNodeWithText("Change Country").assertIsFocused()
        press(Key.DirectionCenter)
        compose.picture("discover country")
        press(List(7) { Key.DirectionDown }) // It drops up from its button, down to Canada in the list
        compose.picture("discover country down")
        compose.onNodeWithText("Canada").assertIsFocused()
        press(Key.DirectionCenter)
        settle(10)
        verify { countryModel.choose("CA") }
        compose.onNodeWithText("Nothing to show for Canada right now").assertExists()
        compose.onNodeWithText("Change Country").assertIsFocused()
    }

    @Test
    fun `the kinds are the page's main tabs, and choosing one stays on it`() {
        show()
        toKinds()
        listOf("Movies", "Series", "Anime", "Documentary", "Regional", "Channels").forEach { press(Key.DirectionRight); compose.onNodeWithText(it).assertIsFocused() }
        press(List(4) { Key.DirectionLeft } + Key.DirectionCenter)
        settle()
        verify(exactly = 1) { picksModel.pressWatch(DiscoverWatch.SERIES) }
        compose.onNodeWithText("Series").assertIsFocused().assertIsSelected()
        compose.onNodeWithText("All").assertIsNotSelected()
        press(listOf(Key.DirectionDown, Key.DirectionDown))
        compose.onNodeWithText("For You").assertIsFocused()
        press(listOf(Key.DirectionUp, Key.DirectionUp))
        compose.onNodeWithText("Series").assertIsFocused()
    }

    @Test
    fun `from Channels a kind goes back to its page as it was`() {
        state.update { it.copy(answers = DiscoverAnswers(watch = DiscoverWatch.ANIME)) }
        show()
        press(listOf(Key.DirectionUp, Key.DirectionUp) + List(3) { Key.DirectionRight } + Key.DirectionCenter)
        settle(10)
        compose.onNodeWithText("Classic TV").assertExists()
        press(List(3) { Key.DirectionLeft } + Key.DirectionCenter)
        settle(10)
        compose.onNodeWithText("Classic TV").assertDoesNotExist()
        compose.onNodeWithText("Anime").assertIsFocused()
        verify(exactly = 0) { picksModel.pressWatch(any()) }
    }

    @Test
    fun `Channels keeps the focus on its word and stands after the kinds`() {
        show()
        press(listOf(Key.DirectionUp, Key.DirectionUp) + List(6) { Key.DirectionRight } + Key.DirectionCenter)
        settle(10)
        compose.onNodeWithText("Channels").assertIsFocused()
        compose.onNodeWithText("Classic TV").assertExists()
        press(Key.DirectionDown)
        named("Play").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Classic TV").assertIsFocused()
    }

    @Test
    fun `Rate opens out in place, and closes on a choice, on Back and on leaving it`() {
        show()
        press(listOf(Key.DirectionUp, Key.DirectionRight, Key.DirectionRight, Key.DirectionCenter))
        compose.onNodeWithText("I Like This").assertIsFocused()
        press(listOf(Key.DirectionRight, Key.DirectionCenter))
        verify { ratings.setRating(match { it.id == "tmdb:0" }, DiscoverRating.LOVE) }
        named("Rate").assertIsFocused()
        compose.onNodeWithText("I Like This").assertDoesNotExist()
        press(Key.DirectionCenter)
        compose.onNodeWithText("I Like This").assertExists()
        compose.runOnIdle { back.onBackPressed() }
        settle()
        named("Rate").assertIsFocused()
        press(listOf(Key.DirectionCenter, Key.DirectionRight, Key.DirectionRight))
        named("Add to Channel").assertIsFocused()
        compose.onNodeWithText("I Like This").assertDoesNotExist()
    }

    @Test
    fun `the length opens below its button and Back returns to it`() {
        show()
        press(Key.DirectionUp)
        named("Any length").performSemanticsAction(SemanticsActions.RequestFocus)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Any length").assertIsFocused()
        compose.picture("discover length")
        press(Key.DirectionDown)
        compose.onNodeWithText("Short").assertIsFocused()
        press(Key.DirectionCenter)
        verify { picksModel.pressTime(DiscoverTime.SHORT) }
        named("Any length").assertIsFocused()
    }

    private fun wholeText(vararg names: String) = names.forEach { name ->
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onAllNodesWithText(name, useUnmergedTree = true)[0].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(name, layouts.single().run { hasVisualOverflow || isLineEllipsized(lineCount - 1) })
    }

    private fun showTaste() {
        state.update { it.copy(tab = DiscoverTab.Taste) }
        show()
        compose.onNodeWithText("Titles").performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
    }

    @Test
    fun `Your Taste opens on what shapes the picks, and Down walks to the way to the stats`() {
        showTaste()
        wholeText("Your Taste", "COMEDY • ANIMATION • 2010S • 2020S", "Directors & Creators", "Your Thumbs (12)", "Not For Me", "Haven't Seen It", "Press Down")
        compose.onNodeWithText("Start Fresh").assertDoesNotExist()
        val poster = named("Shaping 0").getUnclippedBoundsInRoot()
        val seen = compose.onNodeWithText("Not For Me").getUnclippedBoundsInRoot()
        val bar = compose.onNodeWithText("Your Stats").getUnclippedBoundsInRoot()
        assertTrue("$poster $seen $bar", poster.height > 110.dp && poster.bottom < seen.top && seen.bottom < bar.top && bar.bottom <= 540.dp)
        press(List(3) { Key.DirectionRight })
        compose.onNodeWithText("Your Thumbs (12)").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithText("Actors").assertIsFocused()
        press(listOf(Key.DirectionLeft, Key.DirectionLeft, Key.DirectionDown))
        named("Shaping 0").performSemanticsAction(SemanticsActions.RequestFocus)
        press(Key.DirectionDown)
        compose.onNodeWithText("Not For Me").assertIsFocused()
        press(listOf(Key.DirectionDown, Key.DirectionDown))
        compose.onNodeWithText("Your Stats").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Taste DNA").assertExists()
        compose.onNodeWithText("Your Thumbs (12)").assertDoesNotExist()
    }

    private fun openThumbs() {
        showTaste()
        compose.onNodeWithText("Your Thumbs (12)").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
    }

    @Test
    fun `Start Fresh is inside Your Thumbs, asks first, and leaves the highlight on Your Taste`() {
        every { tasteModel.startFresh() } answers { taste.update { it.copy(profile = DiscoverProfile()) } }
        openThumbs()
        press(Key.DirectionUp)
        compose.onNodeWithText("Start Fresh").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Cancel").assertIsFocused()
        compose.picture("discover start fresh")
        press(Key.DirectionCenter)
        verify(exactly = 0) { tasteModel.startFresh() }
        compose.onNodeWithText("Start Fresh").assertIsFocused()
        press(listOf(Key.DirectionCenter, Key.DirectionRight, Key.DirectionCenter))
        settle(10)
        verify(exactly = 1) { tasteModel.startFresh() }
        compose.onNodeWithText("Titles").assertExists()
        named("Your Taste").assertIsFocused()
    }

    @Test
    fun `nothing on Your Thumbs is cut off or covered when it is highlighted`() {
        openThumbs()
        tablet.picture(compose, "tv-thumbs")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `Your Stats walks its genres and what each offers, and goes back to the bar it came from`() {
        showTaste()
        compose.onNodeWithText("Your Stats").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
        compose.onNode(hasText("Comedy") and isFocusable()).assertIsFocused()
        wholeText("Everything Else", "Documentary", "Busiest day: Sunday, Dec 20", "19 of 23 days active", "United Kingdom", "What your titles are made of", "Not For You", "1960s", "Only Murders in the Building")
        assertTrue(compose.onNodeWithText("United Kingdom").getUnclippedBoundsInRoot().bottom <= 540.dp)
        press(listOf(Key.DirectionDown, Key.DirectionRight))
        compose.onNodeWithText("See More").assertIsFocused()
        press(listOf(Key.DirectionRight, Key.DirectionCenter))
        verify { tasteModel.toggleLeaveOut(18) }
        press(listOf(Key.DirectionLeft, Key.DirectionLeft))
        compose.onNode(hasText("Drama") and isFocusable()).assertIsFocused()
        press(List(8) { Key.DirectionDown })
        compose.onNode(hasText("Everything Else") and isFocusable()).assertIsFocused()
        compose.onNodeWithText("See More").assertDoesNotExist()
        press(List(7) { Key.DirectionUp })
        compose.onNodeWithText("All Time").assertIsFocused()
        press(listOf(Key.DirectionRight, Key.DirectionCenter))
        verify { tasteModel.showSpan(DiscoverStatsSpan.MONTH) }
        press(listOf(Key.DirectionRight, Key.DirectionRight))
        compose.onNodeWithText("Shaping Your Picks").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNode(hasText("Loved") and isFocusable()).assertIsFocused()
        press(listOf(Key.DirectionUp, Key.DirectionUp))
        settle()
        compose.onNodeWithText("Your Stats").assertIsFocused()
        compose.onNodeWithText("Your Thumbs (12)").assertExists()
    }

    @Test
    fun `Back from the stats lands on the bar, and a rated last title hands the highlight on`() {
        showTaste()
        compose.onNodeWithText("Your Stats").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
        compose.runOnIdle { back.onBackPressed() }
        settle(10)
        compose.onNodeWithText("Your Stats").assertIsFocused()
        press(Key.DirectionUp)
        every { tasteModel.rate(any(), any()) } answers { taste.update { it.copy(nudge = null) } }
        compose.onNodeWithText("Love This").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
        compose.onNodeWithText("Love This").assertDoesNotExist()
        compose.onNodeWithText("Titles").assertIsFocused()
    }

    @Test
    fun `stats with nothing in them say so`() {
        stats.value = DiscoverStats()
        showTaste()
        compose.onNodeWithText("Your Stats").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
        compose.onNodeWithText("Nothing watched in this time yet").assertExists()
        compose.onNodeWithText("All Time").assertIsFocused()
    }

    @Test
    fun `the channels row always shows the highlighted tile whole`() {
        ready.value = readyTab(DiscoverReadyTab.DECADES)
        show(onMixes = true)
        fun check() = compose.onNode(isFocused()).fetchSemanticsNode().let {
            assertTrue("${it.boundsInRoot}", it.boundsInRoot.top > 400f * 2)
            assertEquals(it.size.width.toFloat(), it.boundsInRoot.width, 1f)
        }
        check()
        repeat(6) { press(Key.DirectionRight); settle(); check() }
        repeat(6) { press(Key.DirectionLeft); settle(); check() }
    }

    @Test
    fun `channels without internet say so and Retry gives way to Play`() {
        val whole = readyTab(DiscoverReadyTab.DECADES)
        ready.value = whole.copy(tiles = whole.tiles.map { it.copy(names = emptyList(), art = null) })
        every { readyModel.retry() } answers { ready.value = whole }
        every { readyModel.focusTab(any()) } answers {} // As it does for the tab that is on already
        show(onMixes = true)
        compose.onNodeWithText("Couldn't load Channels").assertIsDisplayed()
        press(Key.DirectionUp); settle(); press(Key.DirectionUp); settle()
        compose.onNodeWithText("Retry").assertIsFocused()
        tablet.picture(compose, "tv-channels-offline")
        press(Key.DirectionCenter); settle(10)
        compose.onNodeWithText("Couldn't load Channels").assertDoesNotExist()
        compose.onNodeWithContentDescription("Play").assertIsFocused()
    }

    @Test
    fun `nothing on the picks page is cut off or covered when it is highlighted`() {
        show()
        tablet.picture(compose, "tv-picks")
        compose.assertNothingCutOff { settle() }
    }

    private fun showSurprise(fromLibrary: Boolean) {
        state.update { it.copy(surprise = true, libraryOffered = true, fromLibrary = fromLibrary, fromCountryOffered = true) }
        lastFocus = DISCOVER_FOCUS_THREE_MORE
        show()
    }

    @Test
    fun `Surprise Me goes over to the saved titles and back without losing the highlight`() {
        every { picksModel.pressFromLibrary() } answers { state.update { it.copy(fromLibrary = !it.fromLibrary) } }
        showSurprise(fromLibrary = false)
        compose.onNodeWithText("Three More").assertIsFocused()
        compose.picture("surprise first")
        press(Key.DirectionRight)
        compose.onNodeWithText("From My Library").assertIsFocused().assertIsNotSelected()
        compose.picture("surprise library focused")
        press(Key.DirectionCenter)
        settle()
        compose.onNodeWithText("From My Library").assertIsFocused().assertIsSelected()
        compose.onNodeWithText("Lighter").assertDoesNotExist()
        compose.picture("surprise library on")
        press(Key.DirectionUp)
        named("Play").assertIsFocused()
        compose.picture("surprise library on, not focused")
        press(listOf(Key.DirectionDown, Key.DirectionCenter))
        settle()
        compose.onNodeWithText("From My Library").assertIsFocused().assertIsNotSelected()
        compose.onNodeWithText("Lighter").assertExists()
        press(List(10) { Key.DirectionRight })
        compose.picture("surprise last")
    }

    @Test
    fun `Surprise Me offers the library only with something saved`() {
        state.update { it.copy(surprise = true) }
        show()
        compose.onNodeWithText("From My Library").assertDoesNotExist()
    }

    @Test
    fun `nothing on Surprise Me is cut off or covered when it is highlighted`() {
        showSurprise(fromLibrary = false)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `nor with the saved titles on`() {
        showSurprise(fromLibrary = true)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun `Surprise Me's library choice fits an upright phone`() {
        tablet.touch()
        onPhone = true
        fromSearch = true
        showSurprise(fromLibrary = true)
        tablet.picture(compose, "phone-surprise-library")
        compose.onNodeWithText("From My Library").assertIsSelected()
        wholeText("Three More", "From My Library")
    }

    @Test
    fun `nothing on the channels page is cut off or covered when it is highlighted`() {
        show(onMixes = true)
        tablet.picture(compose, "tv-channels")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `nothing on Your Taste is cut off or covered when it is highlighted`() {
        state.update { it.copy(tab = DiscoverTab.Taste) }
        show()
        tablet.picture(compose, "tv-taste")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `nothing on Your Stats is cut off or covered when it is highlighted`() {
        showTaste()
        compose.onNodeWithText("Your Stats").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
        compose.assertNothingCutOff { settle() }
    }

    /** Every card of Your Stats on a tablet's one page, with nothing to scroll to and nothing under the menu's pill. */
    private fun statsFitTablet(top: String?) {
        tablet.touch()
        onTablet = top != null
        showTaste()
        compose.onNodeWithText("Your Stats").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
        compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).assertCountEquals(0)
        val page = compose.onAllNodes(isRoot()).onLast().getUnclippedBoundsInRoot()
        listOf("Taste DNA", "December Rhythm", "Most Watched", "Decades", "From", "Canada", "Not For You").forEach {
            val at = compose.onNodeWithText(it).getUnclippedBoundsInRoot()
            assertTrue("$it at $at", at.bottom <= page.bottom && at.right <= page.right)
        }
        if (top != null) tablet.assertClear(compose, "stats", top)
    }

    @Test
    @Config(qualifiers = "sw800dp-w800dp-h1130dp-port-xhdpi")
    fun `Your Stats fits on one page on a tablet held upright`() = statsFitTablet(top = null)

    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h720dp-land-xhdpi")
    fun `Your Stats fits on one page on a tablet held sideways`() = statsFitTablet(top = "All Time")

    /** An upright phone's Discover, opened from Search: under the clock, over the bottom bar. */
    private fun phonePages(name: String) {
        tablet.touch()
        fromSearch = true
        onPhone = true
        taste.update { it.copy(summary = it.summary.copy(backdrops = listOf(backdrop))) }
        show()
        compose.onNodeWithContentDescription("Back", useUnmergedTree = true).assertDoesNotExist()
        tablet.picture(compose, "$name-picks")
        val page = compose.onAllNodes(isRoot()).onLast().getUnclippedBoundsInRoot().bottom - PHONE_BAR
        assertTrue(named("Play").getUnclippedBoundsInRoot().top > page * .45f)
        compose.assertTapsFit()
        // Rate's three choices stand whole in a menu, and the button after it stays where it was.
        val channel = named("Add to Channel").getUnclippedBoundsInRoot()
        named("Rate").performClick()
        settle(10)
        tablet.picture(compose, "$name-rate")
        listOf("Not For Me", "I Like This", "Love This").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        compose.assertTapsFit()
        assertEquals(channel, named("Add to Channel").getUnclippedBoundsInRoot())
        compose.onNodeWithText("Love This").performClick()
        settle(10)
        compose.onNodeWithText("Love This").assertDoesNotExist()
        verify { ratings.setRating(any(), DiscoverRating.LOVE) }
        compose.onNodeWithText("Regional").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
        tablet.picture(compose, "$name-regional")
        compose.assertTapsFit()
        compose.onAllNodes(hasScrollToNodeAction() and hasAnyDescendant(hasText("Top 10", substring = true))).onLast().performScrollToNode(hasText("Change Country"))
        settle()
        compose.onNodeWithText("Change Country").performClick()
        settle(10)
        compose.phoneClock(100)
        settle(10)
        tablet.picture(compose, "$name-country")
        assertTrue(compose.onNodeWithText("Choose a Country").fetchSemanticsNode().boundsInRoot.top > 100f)
        compose.assertTapsFit()
        compose.onNodeWithText("Argentina").performClick()
        settle(10)
        compose.onNodeWithText("Choose a Country").assertDoesNotExist()
        openChannels()
        tablet.picture(compose, "$name-channels")
        // The kinds of channel are a menu there, over its button.
        compose.onNodeWithText("Moods").assertDoesNotExist()
        compose.onNodeWithText("Classic TV").performClick()
        settle(10)
        tablet.picture(compose, "$name-channels-menu")
        compose.onNodeWithText("Moods").assertExists()
        compose.onNodeWithText("Around the World").performClick()
        settle(10)
        state.update { it.copy(tab = DiscoverTab.Taste) }
        compose.runOnUiThread { back.onBackPressed() }
        settle(10)
        compose.onNodeWithContentDescription("Back", useUnmergedTree = true).assertDoesNotExist()
        tablet.picture(compose, "$name-taste")
        compose.onNodeWithText("Your Thumbs (12)").performClick()
        settle(10)
        tablet.picture(compose, "$name-thumbs")
        compose.runOnUiThread { back.onBackPressed() }
        settle(10)
        val stats = compose.onNodeWithText("Your Stats").getUnclippedBoundsInRoot()
        wholeText("Watch time, genres, most watched and your month")
        if (name != "small") assertTrue("$stats ends at the page's end, $page", stats.bottom > page - 24.dp)
        compose.onNodeWithText("Your Stats").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
        tablet.picture(compose, "$name-stats")
    }

    @Test
    @Config(qualifiers = "w411dp-h924dp-port-xhdpi")
    fun `an upright phone has no Back button on Discover and Your Stats at the bottom of Your Taste`() = phonePages("phone")

    // It scrolls to Your Stats: the picture keeps some room.
    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun `a small phone too`() = phonePages("small")

    @Test
    @Config(qualifiers = "sw800dp-w800dp-h1280dp-port-xhdpi")
    fun `and a tablet held upright`() = phonePages("tablet")
}

private val PHONE_BAR = 84.dp
