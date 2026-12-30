package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.core.apps.InstalledAppsRepository
import com.nuvio.tv.launcher.LauncherEntryPoint
import com.nuvio.tv.livetv.ui.HomeCardSizeEntryPoint
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.SportsRepository
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.ui.components.PosterCardDefaults
import com.nuvio.tv.ui.screens.home.HomeTopBarItem.CLOCK
import com.nuvio.tv.ui.screens.home.HomeTopBarItem.NOTIFICATIONS
import com.nuvio.tv.ui.screens.home.HomeTopBarItem.PROFILE
import com.nuvio.tv.ui.screens.home.HomeTopBarItem.SETTINGS
import com.nuvio.tv.ui.screens.home.HomeTopBarItem.WEATHER
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.StableList
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** What both Home's pages and its top bar ask Hilt for. */
class HomeTopBarKeysApp : android.app.Application(), GeneratedComponentManager<Any> {
    private val sports = mockk<SportsRepository> {
        every { events } returns MutableStateFlow(emptyList())
        every { follows } returns MutableStateFlow(SportsFollows())
        every { settings } returns MutableStateFlow(SportsSettings())
    }
    private val component = object : HomeSportsEntryPoint, HomeCardSizeEntryPoint, LauncherEntryPoint, GeneratedComponent {
        override fun sportsRepository() = sports
        override fun layoutPreferences() = mockk<LayoutPreferenceDataStore>(relaxed = true) { every { posterCardWidthDp } returns flowOf(126) }
        override fun installedAppsRepository() = mockk<InstalledAppsRepository>(relaxed = true)
    }
    override fun generatedComponent(): Any = component
}

/** The remote gets into Home's top bar and out again, in every order its items can be put in, on every Home layout. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television", application = HomeTopBarKeysApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeTopBarKeysTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var inBar = false
    private var inPage = false

    @Suppress("UNCHECKED_CAST")
    private val weather = HomeWeather::class.java.getDeclaredField("_now").apply { isAccessible = true }.get(HomeWeather) as MutableStateFlow<HomeWeather.Now?>

    @Before fun setUp() {
        System.setProperty("https.proxyHost", "127.0.0.1")
        System.setProperty("https.proxyPort", "1")
        weather.value = HomeWeather.Now(33, Icons.Default.Cloud)
        LauncherClockVisibility.setShown(context, LauncherClockVisibility.Spot.NOTIFICATIONS_BUTTON, true)
        LauncherClockVisibility.setShown(context, LauncherClockVisibility.Spot.PROFILE_AS_SETTINGS, false)
    }

    @After fun tearDown() {
        System.clearProperty("https.proxyHost")
        System.clearProperty("https.proxyPort")
        weather.value = null
        context.getSharedPreferences("launcher_clock", Context.MODE_PRIVATE).edit().clear().commit()
        HomeTopBarOrder.reload(context)
        LauncherClockVisibility.reload(context)
    }

    private fun settle(times: Int = 2) {
        compose.mainClock.autoAdvance = false
        repeat(times) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun press(key: Key) { compose.onRoot().performKeyInput { pressKey(key) }; settle() }

    private fun watching(row: String) = List(8) {
        ContinueWatchingItem.InProgress(WatchProgress("$row$it", "series", "$row $it", null, null, null, "v$it", 1, 2, "Episode", 10, 100, 1))
    }
    private fun modernRow(key: String, title: String, index: Int) = HeroCarouselRow(key, title, index, StableList(watching(title).map {
        val hero = HeroPreview(it.progress.name, null, null, null, yearText = null, imdbText = null, genres = StableList(), poster = null, backdrop = null, imageUrl = null)
        ModernCarouselItem(it.progress.contentId, it.progress.name, null, null, hero, ModernPayload.ContinueWatching(it))
    }))
    private val heroes = List(3) {
        MetaPreview("h$it", ContentType.MOVIE, name = "Hero $it", poster = null, posterShape = PosterShape.POSTER, background = null, logo = null, description = null, releaseInfo = null, imdbRating = null, genres = emptyList())
    }

    @Composable
    private fun Page(layout: HomeLayout, hero: Boolean) {
        val state = HomeUiState(
            isLoading = false, homeLayout = layout, heroSectionEnabled = hero, heroItems = if (hero) heroes else emptyList(),
            continueWatchingItems = watching("Watching"), upcomingItems = watching("Upcoming"),
            gridItems = if (hero) listOf(GridItem.Hero(heroes)) else emptyList()
        )
        when (layout) {
            HomeLayout.CLASSIC -> ClassicHomeContent(
                state, PosterCardDefaults.Style, HomeScreenFocusState(), emptyMap(), emptyMap(),
                onNavigateToDetail = { _, _, _ -> }, onContinueWatchingClick = {}, onContinueWatchingDetails = {},
                onNavigateToCatalogSeeAll = { _, _, _ -> }, onRemoveContinueWatching = { _, _, _, _ -> },
                onRequestTrailerPreview = {}, onSaveFocusState = { _, _, _, _, _, _, _, _ -> }
            )
            HomeLayout.GRID -> GridHomeContent(
                state, HomeScreenFocusState(),
                onNavigateToDetail = { _, _, _ -> }, onContinueWatchingClick = {}, onContinueWatchingDetails = {},
                onNavigateToCatalogSeeAll = { _, _, _ -> }, onRemoveContinueWatching = { _, _, _, _ -> }, onSaveGridFocusState = { _, _, _ -> }
            )
            HomeLayout.MODERN -> ModernHomeContent(
                uiState = state, modernPresentation = ModernHomePresentationState(rows = StableList(listOf(modernRow(MODERN_CONTINUE_WATCHING_ROW_KEY, "Watching", 0), modernRow(MODERN_UPCOMING_ROW_KEY, "Upcoming", 1)))),
                focusState = HomeScreenFocusState(), enrichingItemId = remember { mutableStateOf(null) }, enrichedPreviews = remember { mutableStateOf(emptyMap()) },
                failedEnrichmentIds = remember { mutableStateOf(emptySet()) }, onNavigateToDetail = { _, _, _ -> }, onContinueWatchingClick = {},
                onRequestTrailerPreview = { _, _, _, _ -> }, onLoadMoreCatalog = { _, _, _ -> }, onRemoveContinueWatching = { _, _, _, _ -> },
                onSaveFocusState = { _, _, _, _, _, _, _, _ -> }
            )
        }
    }

    private val buttons = listOf("Notifications", "Christopher", "Settings").map { hasContentDescription(it) and hasClickAction() }

    /** Down from every button in every order, with the row under the bar at its start and then scrolled along. */
    private fun check(layout: HomeLayout, hero: Boolean) {
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalContentFocusRequester provides remember { FocusRequester() }, LocalHomeProfile provides HomeProfile("Christopher", "#1E88E5", null) {}) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().onFocusChanged { inPage = it.hasFocus }) { Page(layout, hero) }
                        HomeTopBarHeader({}, {}, Modifier.align(Alignment.TopEnd).onFocusChanged { inBar = it.hasFocus })
                    }
                }
            }
        }
        settle(20)
        val stuck = mutableListOf<String>()
        val moved = listOf(CLOCK, WEATHER, NOTIFICATIONS, PROFILE, SETTINGS)
        for (right in listOf(0, 4)) {
            orders(moved).forEach { order ->
                HomeTopBarOrder.set(context, order + (HomeTopBarItem.entries - order.toSet()))
                settle()
                buttons.forEachIndexed { i, button ->
                    compose.onNode(button).performSemanticsAction(SemanticsActions.RequestFocus)
                    settle()
                    if (!inBar) stuck += "not in the bar: $order $i"
                    press(Key.DirectionDown)
                    if (inBar || !inPage) stuck += "stuck: right=$right $order button $i"
                }
            }
            repeat(4) { press(Key.DirectionRight) }
            settle(5)
        }
        // And back in: Up from the top of the page.
        repeat(3) { if (!inBar) press(Key.DirectionUp) }
        if (!inBar) stuck += "Up doesn't reach the bar"
        assertEquals(emptyList<String>(), stuck)
    }

    private fun <T> orders(items: List<T>): List<List<T>> =
        if (items.size <= 1) listOf(items) else items.flatMap { first -> orders(items - first).map { listOf(first) + it } }

    @Test fun `Classic with its hero`() = check(HomeLayout.CLASSIC, hero = true)
    @Test fun `Classic without a hero`() = check(HomeLayout.CLASSIC, hero = false)
    @Test fun `Grid with its hero`() = check(HomeLayout.GRID, hero = true)
    @Test fun `Grid without a hero`() = check(HomeLayout.GRID, hero = false)
    @Test fun `Modern with its hero`() = check(HomeLayout.MODERN, hero = true)
    @Test fun `Modern without a hero`() = check(HomeLayout.MODERN, hero = false)

    /** After the first setup a new Home fades in over the old one, whose bar leaves last. */
    @Test fun `the bar stays in reach when an older one leaves after it came`() {
        HomeTopBarFocus.bars = 0 // A page another test left open is still counted
        var homes by mutableStateOf(listOf(1))
        compose.setContent {
            NuvioTheme { homes.forEach { home -> androidx.compose.runtime.key(home) { HomeTopBarHeader({}, {}) } } }
        }
        settle()
        homes = listOf(1, 2); settle()
        homes = listOf(2); settle()
        assertEquals(true, HomeTopBarFocus.attached)
        homes = emptyList(); settle()
        assertEquals(false, HomeTopBarFocus.attached)
    }
}
