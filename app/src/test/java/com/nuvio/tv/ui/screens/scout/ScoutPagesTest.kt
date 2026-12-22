package com.nuvio.tv.ui.screens.scout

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
import androidx.compose.ui.test.onRoot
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
import com.nuvio.tv.core.scout.ScoutAnswers
import com.nuvio.tv.core.scout.ScoutCountryRow
import com.nuvio.tv.core.scout.ScoutCountryTitle
import com.nuvio.tv.core.scout.ScoutPickDetail
import com.nuvio.tv.core.scout.ScoutReadyMixes
import com.nuvio.tv.core.scout.ScoutReadyTab
import com.nuvio.tv.domain.model.ScoutMix
import com.nuvio.tv.domain.model.ScoutPick
import com.nuvio.tv.domain.model.ScoutProfile
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsState
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsViewModel
import com.nuvio.tv.ui.scout.ScoutRatingViewModel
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

/** Scout's page as the remote walks it: the picks, the channels and the country. */
@OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi", application = android.app.Application::class)
class ScoutPagesTest {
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

    private fun pick(id: Int, tv: Boolean = true) = ScoutPick(
        id, tv, "Title $id", poster, backdrop, released = "2019-01-01", rating = 8.1f, votes = 500,
        overview = "A long line about what happens to everyone in this one, enough of it to need a second line on the page and then to be cut."
    )

    private val picks = List(12) { pick(it, tv = it != 1) }
    private val state = MutableStateFlow(
        ScoutScreenState(row = picks, rowLoading = false, hero = ScoutShownPick(picks[0], ScoutPickDetail(3, 48, true, "TV-14")))
    )
    private var lastFocus = SCOUT_FOCUS_FOR_YOU
    private var opened: String? = null

    private val picksModel = mockk<ScoutViewModel>(relaxed = true).also { model ->
        every { model.state } returns state
        every { model.savedRows } returns MutableStateFlow(emptySet())
        every { model.profiles } returns MutableStateFlow(listOf(UserProfile(1, "Sam", "#3B82F6"), UserProfile(2, "Alex", "#EF4444")))
        every { model.activeProfileId } returns MutableStateFlow(1)
        every { model.profilePictures } returns MutableStateFlow(emptyMap())
        every { model.focusPending } returns null
        every { model.focusKey } answers { lastFocus }
        every { model.focusKey = any() } answers { lastFocus = firstArg() }
        every { model.focusPick(any()) } answers { state.update { it.copy(hero = ScoutShownPick(firstArg())) } }
        every { model.focusTab(any()) } answers { state.update { it.copy(tab = firstArg()) } }
    }
    private val country = MutableStateFlow(
        ScoutCountryState(
            country = "US", on = true, box = "US", loading = false,
            rows = mapOf(
                ScoutCountryRow.TOP to List(10) { ScoutCountryTitle(pick(100 + it), rank = it + 1, watched = it == 2) },
                ScoutCountryRow.MADE to List(6) { ScoutCountryTitle(pick(200 + it)) }
            )
        )
    )
    private val countryModel = mockk<ScoutCountryViewModel>(relaxed = true).also { model ->
        every { model.state } returns country
        every { model.focusTitle(any()) } answers { country.update { it.copy(focused = firstArg<ScoutCountryTitle>().pick.key) } }
        every { model.choose(any()) } answers { country.update { ScoutCountryState(country = firstArg(), on = true, box = "US", loading = false) } }
    }
    private val ready = MutableStateFlow(readyTab(ScoutReadyTab.CLASSIC))
    private fun readyTab(tab: ScoutReadyTab) = ScoutReadyState(
        tab = tab,
        tiles = ScoutReadyMixes.tab(tab, false, LocalDate.of(2026, 12, 20), "US").map { ScoutReadyTileState(it, backdrop, listOf("Cheers", "Taxi", "Frasier", "Wings"), true) }
    )
    private val readyModel = mockk<ScoutReadyMixesViewModel>(relaxed = true).also { model ->
        every { model.state } returns ready
        every { model.focusTab(any()) } answers { ready.value = readyTab(firstArg()) }
        every { model.focusMix(any()) } answers { ready.update { it.copy(focused = firstArg()) } }
    }
    private val addModel = mockk<ScoutAddToMixViewModel>(relaxed = true).also { every { it.mixes } returns MutableStateFlow(listOf(ScoutMix("m", "Sunday"))) }

    /** hiltViewModel() finds these already made. */
    private val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }.also { owner ->
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                listOf(countryModel, readyModel, addModel).first { modelClass.isInstance(it) } as T
        }
        val made = ViewModelProvider(owner, factory)
        made[ScoutCountryViewModel::class.java]
        made[ScoutReadyMixesViewModel::class.java]
        made[ScoutAddToMixViewModel::class.java]
    }

    private fun settle(times: Int = 6) = repeat(times) { compose.mainClock.advanceTimeBy(200); Thread.sleep(30); compose.waitForIdle() }
    private fun press(keys: List<Key>) = keys.forEach { key -> compose.onRoot().performKeyInput { pressKey(key) }; settle(3) }
    private fun press(key: Key) = press(listOf(key))
    private fun named(name: String) = compose.onNodeWithContentDescription(name)

    private fun show(onMixes: Boolean = false) {
        val posters = mockk<PosterOptionsViewModel>(relaxed = true)
        every { posters.controller.state } returns MutableStateFlow(PosterOptionsState())
        coEvery { posters.controller.isInLibrary(any()) } returns false
        val ratings = mockk<ScoutRatingViewModel>(relaxed = true)
        every { ratings.profile } returns MutableStateFlow(ScoutProfile())
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext<android.content.Context>()).allowHardware(false).coroutineContext(Dispatchers.Main.immediate).build()) // Robolectric cannot decode two pictures at once
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    ScoutScreen(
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
        named("Add to Custom Channel").assertIsFocused()
        press(Key.DirectionRight)
        named("Add to Custom Channel").assertIsFocused()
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
    fun `Add to Custom Channel is there for films and shows, and opens the channels it can go in`() {
        show()
        press(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionRight))
        named("Title 1").assertIsFocused()
        named("Add to Custom Channel").assertExists()
        press(listOf(Key.DirectionLeft, Key.DirectionUp))
        named("Add to Custom Channel").performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertTrue(compose.onAllNodesWithText("Add Title 0 to a Custom Channel").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `a word sits in the middle of its pill`() {
        show()
        val pill = compose.onNodeWithText("Documentary").getUnclippedBoundsInRoot()
        val text = compose.onAllNodesWithText("Documentary", useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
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
        named("United States").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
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
}
