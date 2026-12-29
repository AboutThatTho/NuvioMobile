package com.nuvio.tv.ui.screens.home

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.allowHardware
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.core.apps.AppsRowSize
import com.nuvio.tv.core.apps.INSTALLED_APPS_CATALOG_KEY
import com.nuvio.tv.core.apps.InstalledApp
import com.nuvio.tv.core.apps.InstalledAppsViewModel
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.home.HomeLiveRowsViewModel
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.player.LivePlaybackState
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.ui.screens.ambient.AmbientSlide
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.StableList
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The Full Hero Carousel with the Apps row, which has no hero of its own, first under it or under Continue Watching. */
@OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class CarouselKeepingRowTest {
    @get:Rule val compose = createComposeRule()

    private val peek = HeroPeek()

    private fun art(name: String, a: Int, b: Int): String {
        val file = File.createTempFile(name, ".png")
        file.outputStream().use { picture(1280, 720, a, b).compress(Bitmap.CompressFormat.PNG, 90, it) }
        return "file://${file.path}"
    }

    private fun picture(w: Int, h: Int, a: Int, b: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
        setPixels(IntArray(w * h) { if ((it % w / 80 + it / w / 80) % 2 == 0) a else b }, 0, w, 0, 0, w, h)
    }

    private fun settle(times: Int = 12) = repeat(times) { compose.mainClock.advanceTimeBy(200); Thread.sleep(10); compose.waitForIdle() }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun top(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true)[0].getUnclippedBoundsInRoot().top.value

    /** The highlighted card, in dp. */
    private fun highlighted() = compose.onNode(isFocused(), useUnmergedTree = true).getUnclippedBoundsInRoot()

    /** [title] is over the rows, not only on its card. */
    private fun heroShown(title: String) = compose.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().any { it.positionInRoot.y / 2f in 0f..240f }

    private fun hero(title: String, backdrop: String?) =
        HeroPreview(title, null, null, null, yearText = null, imdbText = null, genres = StableList(), poster = null, backdrop = backdrop, imageUrl = null)

    private fun shows(key: String, title: String, index: Int, backdrop: String) = HeroCarouselRow(key, title, index, StableList(List(6) {
        val progress = WatchProgress("$key$it", "series", "$title $it", null, null, null, "v$it", 1, 2, "Episode", 10, 100, 1)
        ModernCarouselItem("$key$it", "$title $it", null, null, hero("$title $it", backdrop), ModernPayload.ContinueWatching(ContinueWatchingItem.InProgress(progress)))
    }))

    private fun apps(index: Int) = HeroCarouselRow(INSTALLED_APPS_CATALOG_KEY, "Apps", index, StableList(List(10) {
        ModernCarouselItem("app$it", "App $it", null, null, hero("App $it", null), ModernPayload.InstalledApp(InstalledApp("app.$it", "App $it", isTvApp = true)))
    }))

    private fun appsSize(value: AppsRowSize) = AppsRowSize.set(ApplicationProvider.getApplicationContext<android.content.Context>(), value)

    @After fun usualSizeAgain() = appsSize(AppsRowSize.BALANCED)

    /** A channel's card takes no highlight by touch. */
    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private fun home(vararg rows: HeroCarouselRow) {
        val viewModel = mockk<HeroLandingViewModel>(relaxed = true)
        val heroArt = art("hero", 0xFF40C020.toInt(), 0xFF208010.toInt())
        every { viewModel.enabled } returns MutableStateFlow(true)
        every { viewModel.settled } returns MutableStateFlow(true)
        every { viewModel.slides } returns MutableStateFlow(List(3) { AmbientSlide("$it", "Title $it", heroArt, null, listOf("Comedy"), itemId = "$it", apiType = "series", catalogName = "AI For You", year = "2019") })
        every { viewModel.landing } returns true
        every { viewModel.slideIndex } returns 0
        every { viewModel.peek } returns peek
        val appsViewModel = mockk<InstalledAppsViewModel>(relaxed = true)
        coEvery { appsViewModel.image(any(), any()) } returns picture(320, 180, 0xFFE05030.toInt(), 0xFFB03010.toInt())
        val channels = List(8) { LiveTvViewModel.HomeRowEntry(LiveChannel("c$it", "s", "Playlist", "Channel $it", null, null, null, "g", "Group", it, "http://localhost/$it"), null, null) }
        val liveRows = mockk<HomeLiveRowsViewModel>(relaxed = true)
        every { liveRows.rows } returns MutableStateFlow(listOf(HomeLiveRow("fav", HomeLiveRow.KIND_CHANNELS, "", title = "Favorites")))
        every { liveRows.names } returns MutableStateFlow(emptyMap())
        every { liveRows.channelEntries } returns MutableStateFlow(mapOf("fav" to channels))
        every { liveRows.now } returns MutableStateFlow(0L)
        every { liveRows.playbackState } returns MutableStateFlow(LivePlaybackState())
        every { liveRows.use24h } returns MutableStateFlow(false)
        val store = ViewModelStore()
        val viewModels = ViewModelProvider(store, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = (if (modelClass == InstalledAppsViewModel::class.java) appsViewModel else liveRows) as T
        })
        viewModels[InstalledAppsViewModel::class.java]
        viewModels[HomeLiveRowsViewModel::class.java]
        val owner = object : ViewModelStoreOwner { override val viewModelStore = store }
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext<android.content.Context>()).allowHardware(false).build())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme { CompositionLocalProvider(LocalContentFocusRequester provides remember { FocusRequester() }, LocalViewModelStoreOwner provides owner, LocalInputModeManager provides remote) {
                HeroLandingHost(onOpen = { _, _ -> }, scrollToTopTrigger = 0, viewModel = viewModel) {
                    ModernHomeContent(
                        uiState = HomeUiState(isLoading = false),
                        modernPresentation = ModernHomePresentationState(rows = StableList(rows.toList()), lookups = buildCarouselRowLookups(rows.toList())),
                        focusState = HomeScreenFocusState(),
                        enrichingItemId = mutableStateOf(null),
                        enrichedPreviews = mutableStateOf(emptyMap()),
                        failedEnrichmentIds = mutableStateOf(emptySet()),
                        onNavigateToDetail = { _, _, _ -> },
                        onContinueWatchingClick = {},
                        onRequestTrailerPreview = { _, _, _, _ -> },
                        onLoadMoreCatalog = { _, _, _ -> },
                        onRemoveContinueWatching = { _, _, _, _ -> },
                        onSaveFocusState = { _, _, _, _, _, _, _, _ -> }
                    )
                }
            } }
        }
        settle(20)
    }

    @Test
    fun `apps first under the carousel - Down only moves the highlight, and the rows after it slide up`() {
        val blue = art("watching", 0xFF2040C0.toInt(), 0xFF102080.toInt())
        home(apps(0), shows(MODERN_CONTINUE_WATCHING_ROW_KEY, "Watching", 1, blue), shows(MODERN_UPCOMING_ROW_KEY, "Upcoming", 2, blue))
        val play = top("Play")
        val title = top("Apps")

        press(Key.DirectionDown)
        assertEquals("the carousel stays", play, top("Play"), 0.6f)
        assertEquals("and so does the row", title, top("Apps"), 0.6f)
        val card = highlighted()
        assertTrue("an app is highlighted: $card", card.top.value > title && card.bottom.value <= 540f)
        press(Key.DirectionRight)
        assertEquals(play, top("Play"), 0.6f)

        press(Key.DirectionDown)
        assertTrue("past the carousel", peek.pastHero())
        press(Key.DirectionUp)
        assertEquals("back as it was", play, top("Play"), 0.6f)
        assertEquals(title, top("Apps"), 0.6f)
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        assertEquals(title, top("Apps"), 0.6f)
    }

    @Test
    fun `apps under Continue Watching keep its hero, and both rows stay when they fit`() {
        val blue = art("watching", 0xFF2040C0.toInt(), 0xFF102080.toInt())
        appsSize(AppsRowSize.SMALL)
        home(shows(MODERN_CONTINUE_WATCHING_ROW_KEY, "Watching", 0, blue), apps(1), shows(MODERN_UPCOMING_ROW_KEY, "Upcoming", 2, blue))
        press(Key.DirectionDown)
        assertTrue(peek.pastHero())
        val title = top("Watching")
        press(Key.DirectionDown)
        assertEquals("nothing scrolls", title, top("Watching"), 0.6f)
        assertTrue("its hero stays", heroShown("Watching 0"))
        assertTrue("the app is whole: ${highlighted()}", highlighted().bottom.value <= 540f)
        press(Key.DirectionDown)
        assertTrue(heroShown("Upcoming 0"))
        press(Key.DirectionUp)
        assertEquals("both rows again", title, top("Watching"), 0.6f)
        assertTrue(heroShown("Watching 0"))
    }

    @Test
    fun `apps too tall to fit under Continue Watching scroll to the top, with its hero still there`() {
        val blue = art("watching", 0xFF2040C0.toInt(), 0xFF102080.toInt())
        home(shows(MODERN_CONTINUE_WATCHING_ROW_KEY, "Watching", 0, blue), apps(1), shows(MODERN_UPCOMING_ROW_KEY, "Upcoming", 2, blue))
        press(Key.DirectionDown)
        val title = top("Watching")
        press(Key.DirectionDown)
        assertEquals(title, top("Apps"), 8f)
        assertTrue(heroShown("Watching 0"))
    }

    @Test
    fun `a Live TV row first under the carousel keeps it too`() {
        val blue = art("watching", 0xFF2040C0.toInt(), 0xFF102080.toInt())
        home(HeroCarouselRow("livetv_fav", "Favorites", 0, StableList()), shows(MODERN_CONTINUE_WATCHING_ROW_KEY, "Watching", 1, blue))
        val play = top("Play")
        val title = top("Favorites")
        press(Key.DirectionDown)
        assertEquals(play, top("Play"), 0.6f)
        assertEquals(title, top("Favorites"), 0.6f)
        val card = highlighted()
        assertTrue("a channel is highlighted: $card", card.top.value > title && card.bottom.value <= 540f)
        press(Key.DirectionDown)
        assertTrue("past the carousel", peek.pastHero())
        press(Key.DirectionUp)
        assertEquals(title, top("Favorites"), 0.6f)
    }
}
