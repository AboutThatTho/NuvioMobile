package com.nuvio.tv.ui.screens.discover

import org.junit.Assert.assertFalse
import com.nuvio.tv.domain.model.DiscoverTitle
import com.nuvio.tv.domain.model.DiscoverRatingEntry
import com.nuvio.tv.domain.model.DiscoverRating
import com.nuvio.tv.core.discover.DiscoverTime
import com.nuvio.tv.core.discover.DiscoverWatch
import com.nuvio.tv.core.discover.DiscoverTasteSummary
import com.nuvio.tv.core.discover.DiscoverTastePerson
import com.nuvio.tv.core.discover.DiscoverTasteBar
import androidx.compose.ui.text.TextLayoutResult
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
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
import java.time.LocalDate

/** Discover's page as the remote walks it: the picks, the channels and the country. */
@OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class DiscoverPagesTest {
    @get:Rule val compose = createComposeRule()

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
            actors = List(8) { DiscoverTastePerson(50 + it, "Actor $it") },
            latelyGenre = 35, latelyCountry = "GB"
        ),
        done = 9, total = 9, titlesUsed = 90, watchedCount = 240,
        shaping = List(12) { DiscoverShapingTitle("tt$it", "series", "Shaping $it", poster, DiscoverRating.LOVE) },
        nudge = pick(300)
    )
    private val tasteRow = MutableStateFlow<TasteRowChoice?>(null)
    private val tasteModel = mockk<DiscoverTasteViewModel>(relaxed = true).also { model ->
        every { model.state } returns MutableStateFlow(tasteState)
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

    private fun settle(times: Int = 6) = repeat(times) { compose.mainClock.advanceTimeBy(200); Thread.sleep(30); compose.waitForIdle() }
    private fun press(keys: List<Key>) = keys.forEach { key -> compose.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }; settle(3) }
    private fun press(key: Key) = press(listOf(key))
    private fun named(name: String) = compose.onNodeWithContentDescription(name)

    /** From the row of moods: up to the kind's button, and open it. */
    private fun openKinds() {
        press(Key.DirectionUp)
        compose.onNodeWithText("All").assertIsFocused()
        press(Key.DirectionCenter)
        settle()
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
            }
        }
        settle(10)
    }

    @Test
    fun `the remote walks the picks page and Play opens the title's page`() {
        show()
        compose.onNodeWithText("For you").assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        compose.onNodeWithText("For you").assertIsFocused()
        press(Key.DirectionDown)
        named("Play").assertIsFocused()
        press(listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionRight))
        named("Add to Channel").assertIsFocused()
        press(Key.DirectionRight)
        named("Add to Channel").assertIsFocused()
        press(Key.DirectionDown)
        named("Title 0").assertIsFocused()
        press(listOf(Key.DirectionRight, Key.DirectionRight))
        named("Title 2").assertIsFocused()
        press(Key.DirectionUp)
        named("Play").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals("tmdb:2", opened)
        press(Key.DirectionDown)
        named("Title 2").assertIsFocused()
    }

    @Test
    fun `Add to Channel is there for films and shows, and opens the channels it can go in`() {
        show()
        press(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionRight))
        named("Title 1").assertIsFocused()
        named("Add to Channel").assertExists()
        press(listOf(Key.DirectionLeft, Key.DirectionUp))
        named("Add to Channel").performSemanticsAction(SemanticsActions.OnClick)
        settle()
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
        named("Play").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("Classic TV").assertIsFocused()
        repeat(3) { press(Key.DirectionRight) }
        press(Key.DirectionRight)
        compose.onNodeWithText("Create Your Own Channel").assertIsFocused()
        val own = compose.onNodeWithText("Create Your Own Channel").getUnclippedBoundsInRoot()
        assertTrue("$own", own.right <= 960.dp && own.bottom < named("Play").getUnclippedBoundsInRoot().top)
        press(Key.DirectionDown)
        named("Play").assertIsFocused()
    }

    @Test
    fun `the country can be changed, also when it has nothing to show`() {
        show()
        openKinds()
        compose.onNodeWithText("Regional").performSemanticsAction(SemanticsActions.RequestFocus)
        press(Key.DirectionCenter)
        settle(10)
        compose.onNodeWithText("Regional").assertIsFocused()
        press(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown))
        compose.onNodeWithContentDescription("Title 100").assertIsFocused()
        press(listOf(Key.DirectionUp, Key.DirectionUp, Key.DirectionRight, Key.DirectionRight))
        compose.onNodeWithText("Change Country").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Canada").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
        verify { countryModel.choose("CA") }
        compose.onNodeWithText("Nothing to show for Canada right now").assertExists()
        compose.onNodeWithText("Change Country").assertIsFocused()
    }

    @Test
    fun `the kinds slide out of one button, which takes the name of the one chosen`() {
        show()
        compose.onNodeWithText("Movies").assertDoesNotExist()
        openKinds()
        compose.onNodeWithText("Movies").assertIsFocused()
        listOf("Series", "Anime", "Documentary", "Regional").forEach { press(Key.DirectionRight); compose.onNodeWithText(it).assertIsFocused() }
        press(List(3) { Key.DirectionLeft } + Key.DirectionCenter)
        settle()
        verify(exactly = 1) { picksModel.pressWatch(DiscoverWatch.SERIES) }
        compose.onNodeWithText("Series").assertIsFocused()
        compose.onNodeWithText("All").assertDoesNotExist()
        compose.onNodeWithText("Movies").assertDoesNotExist()
        press(Key.DirectionCenter)
        settle()
        compose.onNodeWithText("All").assertIsFocused()
        compose.runOnIdle { back.onBackPressed() }
        settle()
        compose.onNodeWithText("Series").assertIsFocused()
        compose.onNodeWithText("All").assertDoesNotExist()
        press(listOf(Key.DirectionCenter, Key.DirectionDown))
        settle()
        compose.onNodeWithText("For you").assertIsFocused()
        compose.onNodeWithText("All").assertDoesNotExist()
    }

    @Test
    fun `from Channels the kind's button goes back to its page as it was`() {
        state.update { it.copy(answers = DiscoverAnswers(watch = DiscoverWatch.ANIME)) }
        show()
        press(listOf(Key.DirectionUp, Key.DirectionRight, Key.DirectionCenter))
        settle(10)
        compose.onNodeWithText("Classic TV").assertExists()
        press(listOf(Key.DirectionLeft, Key.DirectionCenter))
        settle(10)
        compose.onNodeWithText("Classic TV").assertDoesNotExist()
        compose.onNodeWithText("Anime").assertIsFocused()
        verify(exactly = 0) { picksModel.pressWatch(any()) }
    }

    @Test
    fun `Channels keeps the focus on its word and stands next to the kind`() {
        show()
        press(listOf(Key.DirectionUp, Key.DirectionRight, Key.DirectionCenter))
        settle(10)
        compose.onNodeWithText("Channels").assertIsFocused()
        compose.onNodeWithText("Classic TV").assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithText("Classic TV").assertIsFocused()
    }

    @Test
    fun `Rate opens out in place, and closes on a choice, on Back and on leaving it`() {
        show()
        press(listOf(Key.DirectionDown, Key.DirectionRight, Key.DirectionRight, Key.DirectionCenter))
        compose.onNodeWithText("I like this").assertIsFocused()
        press(listOf(Key.DirectionRight, Key.DirectionCenter))
        verify { ratings.setRating(match { it.id == "tmdb:0" }, DiscoverRating.LOVE) }
        named("Rate").assertIsFocused()
        compose.onNodeWithText("I like this").assertDoesNotExist()
        press(Key.DirectionCenter)
        compose.onNodeWithText("I like this").assertExists()
        compose.runOnIdle { back.onBackPressed() }
        settle()
        named("Rate").assertIsFocused()
        press(listOf(Key.DirectionCenter, Key.DirectionRight, Key.DirectionRight))
        named("Add to Channel").assertIsFocused()
        compose.onNodeWithText("I like this").assertDoesNotExist()
    }

    @Test
    fun `the length opens below its button and Back returns to it`() {
        show()
        press(Key.DirectionUp)
        named("Any length").performSemanticsAction(SemanticsActions.RequestFocus)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Any length").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Short").assertIsFocused()
        press(Key.DirectionCenter)
        verify { picksModel.pressTime(DiscoverTime.SHORT) }
        named("Any length").assertIsFocused()
    }

    @Test
    fun `Your Taste shows every name whole and its charts clear of the row below`() {
        state.update { it.copy(tab = DiscoverTab.Taste) }
        show()
        listOf("United States", "United Kingdom", "Animation", "Start fresh").forEach { name ->
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onAllNodesWithText(name, useUnmergedTree = true)[0].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse(name, layouts.single().isLineEllipsized(0))
        }
        val decade = compose.onNodeWithText("2010s").getUnclippedBoundsInRoot()
        assertTrue(decade.bottom < compose.onNodeWithText("Shaping your picks").getUnclippedBoundsInRoot().top)
        assertTrue(compose.onNodeWithText("Start fresh").getUnclippedBoundsInRoot().right <= 960.dp)
    }

    @Test
    fun `the channels row only ever shows whole tiles`() {
        ready.value = readyTab(DiscoverReadyTab.DECADES)
        show(onMixes = true)
        fun check() = compose.onAllNodes(isFocusable()).fetchSemanticsNodes().map { it.boundsInRoot to it.size }
            .filter { (seen, size) -> seen.top > 400f * 2 && size.width > 300 && seen.width > 0 }
            .also { assertEquals("$it", 4, it.size) }
            .forEach { (seen, size) -> assertEquals(size.width.toFloat(), seen.width, 1f) }
        check()
        repeat(6) { press(Key.DirectionRight); settle(); check() }
        repeat(6) { press(Key.DirectionLeft); settle(); check() }
    }
}
