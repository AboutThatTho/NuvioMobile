package com.nuvio.tv.ui.screens.library

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.request.SuccessResult
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.performance.PerformanceMode
import com.nuvio.tv.data.mediaserver.ServersUiState
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.components.dealtShare
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.EveryScreen
import com.nuvio.tv.ui.testing.LONG_NAME
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
import java.util.concurrent.TimeUnit

private const val TITLES = 24
private val COLOURS = intArrayOf(0xFF7B3FA0.toInt(), 0xFF1F6F8B.toInt(), 0xFFB5523B.toInt(), 0xFF2E7D4F.toInt(), 0xFF8A6D1F.toInt(), 0xFF3B4BA3.toInt(), 0xFFA33B6B.toInt())

private fun entry(i: Int) = LibraryEntry(
    id = "tt$i", type = if (i % 3 == 0) "series" else "movie", name = if (i == 4) LONG_NAME else "Title $i", poster = "test://poster/$i",
    background = null, logo = null, description = "What Title $i is about, told in a line or two.", releaseInfo = "${2000 + i}", imdbRating = 7.1f,
    genres = if (i % 2 == 0) listOf("Drama", "Mystery") else listOf("Comedy"), addonBaseUrl = null, listKeys = setOf("mdblist:list:7"), listedAt = 1000L - i
)

/** A coloured picture for every poster, without the network. */
@OptIn(DelicateCoilApi::class)
private fun colouredPosters() = SingletonImageLoader.setUnsafe(
    ImageLoader.Builder(ApplicationProvider.getApplicationContext<Application>()).coroutineContext(Dispatchers.Main.immediate).components {
        add(coil3.intercept.Interceptor { chain ->
            if (!chain.request.data.toString().startsWith("test://")) return@Interceptor chain.proceed()
            val colour = COLOURS[(chain.request.data.toString().substringAfterLast('/').toIntOrNull() ?: 0) % COLOURS.size]
            val picture = Bitmap.createBitmap(60, 90, Bitmap.Config.ARGB_8888)
            Canvas(picture).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 60f, 90f, colour, 0xFF101018.toInt(), Shader.TileMode.CLAMP) })
            SuccessResult(picture.asImage(), chain.request, DataSource.MEMORY_CACHE)
        })
    }.build()
)

private fun fixture(): LibraryViewModelTestFixture {
    val meta = mockk<MetaRepository> {
        every { getCachedMeta(any(), any()) } returns null
        every { getMetaFromAllAddons(any(), any(), any()) } answers {
            flowOf(NetworkResult.Success(mockk<Meta>(relaxed = true) {
                every { id } returns secondArg()
                every { runtime } returns "104"
            }))
        }
    }
    return LibraryViewModelTestFixture(meta = meta, context = ApplicationProvider.getApplicationContext()).apply { items.value = (0 until TITLES).map(::entry) }
}

@Composable
private fun Library(fixture: LibraryViewModelTestFixture) = LibraryScreen(
    viewModel = fixture.viewModel,
    serversViewModel = remember { mockk<LibraryServersViewModel>(relaxed = true) {
        every { servers } returns MutableStateFlow(ServersUiState())
        every { shelves } returns MutableStateFlow(null)
        every { focusedShelfKey } returns null
    } },
    onOpenDownloads = {}, onNavigateToDetail = { _, _, _ -> }
)

/** Library on a TV, a phone and a tablet. */
class LibraryOnEveryScreenTest : EveryScreen("library") {
    private val fixture by lazy(::fixture)

    @Before fun posters() = colouredPosters()
    @After fun after() { MobileMode.scaffoldShown = false }

    @Composable override fun Page() {
        remember { MobileMode.scaffoldShown = MobileMode.touchscreen == true }
        Library(fixture)
    }
}

/** What Library does on a TV: the details follow the highlight, and a new order or filter deals the posters out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryPageTest {
    @get:Rule val compose = createComposeRule()
    private val fixture by lazy(::fixture)

    @Before fun before() { asTelevision(); colouredPosters() }
    @After fun after() = PerformanceMode.set(PerformanceMode.Setting.AUTOMATIC)

    private fun show() {
        val remote = object : InputModeManager {
            override val inputMode = InputMode.Keyboard
            override fun requestInputMode(inputMode: InputMode) = true
        }
        compose.setContent { NuvioTheme { CompositionLocalProvider(LocalInputModeManager provides remote) {
            Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { Library(fixture) }
        } } }
        settle()
    }

    private fun settle() {
        repeat(2) {
            compose.mainClock.advanceTimeBy(1000)
            ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS) // The details wait a moment before they are asked for
        }
    }

    /** Twice: coming into the posters lands on the one last highlighted. */
    private fun highlight(name: String) = repeat(2) {
        poster(name).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
    }
    private fun poster(name: String) = compose.onNode(hasClickAction() and hasContentDescription(name))
    private fun inGrid(name: String) = compose.onAllNodes(hasClickAction() and hasContentDescription(name)).fetchSemanticsNodes().isNotEmpty()
    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun button(name: String) = compose.onNode(hasClickAction() and (hasText(name) or hasContentDescription(name)))
    private fun press(name: String) {
        button(name).performSemanticsAction(SemanticsActions.RequestFocus)
        button(name).performSemanticsAction(SemanticsActions.OnClick)
    }
    private fun back() {
        compose.runOnUiThread { @Suppress("DEPRECATION") org.robolectric.shadows.ShadowDialog.getLatestDialog().onBackPressed() }
        settle()
    }

    /** Opens the menus named and picks the last one, whose animation the test then steps through. */
    private fun pick(vararg path: String) {
        path.dropLast(1).forEach { press(it); settle() }
        // A busy machine can still be building the menu, and nothing waits for it once the clock stands still.
        compose.waitUntil(10_000) { compose.onAllNodes(hasClickAction() and hasText(path.last())).fetchSemanticsNodes().size == 1 }
        compose.mainClock.autoAdvance = false
        press(path.last())
    }

    @Test fun `the details follow the highlight, with what the library lacks filled in`() {
        show()
        highlight("Title 1")
        compose.picture("library title highlighted")
        compose.onNodeWithText("What Title 1 is about, told in a line or two.").assertExists()
        assertTrue("the running time comes from the full details", shows("2001 · 1h 44m"))
        highlight(LONG_NAME)
        compose.picture("library long title")
        compose.onNodeWithText("What Title 4 is about, told in a line or two.").assertExists()
        compose.onNodeWithText("What Title 1 is about, told in a line or two.").assertDoesNotExist()
    }

    @Test fun `a filter gathers the old posters and deals out the new ones`() {
        show()
        highlight("Title 9") // Scrolls the posters up a little
        pick("Filters", "Genre", "Comedy (12)")
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        compose.picture("library gather")
        assertTrue("the old posters are still there on their way back", inGrid("Title 2"))
        for (step in 10..45) {
            compose.mainClock.advanceTimeBy(32)
            compose.picture("library deal $step")
        }
        compose.mainClock.autoAdvance = true
        settle()
        compose.picture("library dealt")
        assertTrue(inGrid("Title 1") && !inGrid("Title 2"))
        button("Filters (1)").assertIsFocused()
        compose.onNodeWithText("Comedy").assertExists()
        val filters = button("Filters (1)").fetchSemanticsNode().boundsInRoot
        assertTrue("the first line of new posters is whole", poster("Title 1").fetchSemanticsNode().let { it.boundsInRoot.top > filters.bottom && it.boundsInRoot.height >= it.size.height })
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `every menu fits`() {
        show()
        for (name in listOf("Favourites", "Filters", "Sort", "More Actions")) {
            button(name).performSemanticsAction(SemanticsActions.RequestFocus)
            settle()
            compose.picture("library button $name")
            press(name)
            settle()
            compose.picture("library menu $name")
            compose.assertNothingCutOff { settle() }
            back()
        }
    }

    @Test fun `Back in a filter's choices goes back to the filters, on the one it came from`() {
        show()
        press("Filters"); settle()
        press("Year"); settle()
        compose.picture("library menu Year")
        compose.onNode(isFocused() and hasText("All")).assertExists()
        back()
        compose.onNode(isFocused() and hasText("Year")).assertExists()
        back()
        button("Filters").assertIsFocused()
    }

    @Test fun `filters in use are shown, and cleared with one press`() {
        show()
        pick("Filters", "Genre", "Drama (12)"); compose.mainClock.autoAdvance = true; settle()
        pick("Filters (1)", "Watched", "Unwatched"); compose.mainClock.autoAdvance = true; settle()
        compose.onNodeWithText("Drama · Unwatched").assertExists()
        press("Filters (2)"); settle()
        compose.picture("library menu Filters in use")
        compose.assertNothingCutOff { settle() }
        back()
        button("Clear Filters").performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        compose.picture("library filters in use")
        compose.assertNothingCutOff { settle() }
        press("Clear Filters")
        settle()
        assertTrue(inGrid("Title 1"))
        button("Filters").assertIsFocused()
    }

    @Test fun `a list with the longest name leaves the buttons their room`() {
        fixture.tabs.value = listOf(fixture.tab.copy(title = LONG_NAME))
        show()
        pick("Filters", "Genre", "Drama (12)"); compose.mainClock.autoAdvance = true; settle()
        compose.picture("library long list")
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `Cloud is in the title's menu`() {
        show()
        press("Favourites"); settle()
        press("Cloud"); settle()
        compose.picture("library cloud")
        button("Cloud").assertIsFocused()
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `a new order puts the highlight on the first poster`() {
        show()
        pick("Sort", "Title Z-A")
        compose.mainClock.autoAdvance = true
        settle()
        poster("Title 9").assertIsFocused()
    }

    @Test fun `Performance Mode changes the posters at once`() {
        PerformanceMode.set(PerformanceMode.Setting.ON)
        show()
        pick("Filters", "Genre", "Comedy (12)")
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        assertTrue(inGrid("Title 1") && !inGrid("Title 2"))
    }

    @Test fun `every card starts on the pile and ends in its place, one after the other`() {
        for (order in listOf(0, 5, 17, 200)) {
            assertEquals(0f, dealtShare(0f, order))
            assertEquals(1f, dealtShare(1f, order))
        }
        assertTrue(dealtShare(0.4f, 1) > dealtShare(0.4f, 6))
    }
}
