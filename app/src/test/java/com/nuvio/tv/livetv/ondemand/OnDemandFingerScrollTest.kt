package com.nuvio.tv.livetv.ondemand

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.components.PosterCardDefaults
import com.nuvio.tv.ui.screens.home.ClassicHomeContent
import com.nuvio.tv.ui.screens.home.GridHomeContent
import com.nuvio.tv.ui.screens.home.GridItem
import com.nuvio.tv.ui.screens.home.HomeRow
import com.nuvio.tv.ui.screens.home.HomeScreenFocusState
import com.nuvio.tv.ui.screens.home.HomeTopBarScroll
import com.nuvio.tv.ui.screens.home.HomeUiState
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.screens.home.ModernCarouselRowBuildCache
import com.nuvio.tv.ui.screens.home.ModernHomeContent
import com.nuvio.tv.ui.screens.home.ModernHomePresentationInput
import com.nuvio.tv.ui.screens.home.ModernHomePresentationState
import com.nuvio.tv.ui.screens.home.ReportHomeContentScrolled
import com.nuvio.tv.ui.screens.home.buildModernHomePresentation
import com.nuvio.tv.ui.testing.Screens
import com.nuvio.tv.ui.testing.assertLooksAsSaved
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Grid's heading on On Demand, with a playlist's name in it. */
private const val PAGE_TITLE = "On Demand - Harbour TV"

/** Every On Demand group is reached by finger, in each Home layout: a finger moves no highlight, so the rows on screen ask for the next ones. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-mdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnDemandFingerScrollTest {
    @get:Rule(order = 0)
    val phone = TestRule { base, description ->
        object : Statement() {
            override fun evaluate() {
                val touch = !description.methodName.contains("remote")
                InstrumentationRegistry.getInstrumentation().setInTouchMode(touch)
                MobileMode.touchscreen = touch
                MobileMode.phoneDevice = touch
                try { base.evaluate() } finally { MobileMode.touchscreen = null; MobileMode.phoneDevice = false }
            }
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val groups = (1..22).map { VodCategory("p", VodKind.MOVIE, "$it", "Group $it", 30) }
    private var loaded by mutableStateOf(groups.take(4))
    private val reports = ArrayList<Pair<String, String>>()

    private fun row(group: VodCategory) = VodHomeIds.row(group.uid, group.name, group.kind, List(12) {
        MetaPreview("${group.uid}:$it", ContentType.MOVIE, name = "Title $it", poster = null, posterShape = PosterShape.POSTER,
            background = null, logo = null, description = null, releaseInfo = null, imdbRating = null, genres = emptyList())
    }, hasMore = true, page = 1)

    private fun settle(times: Int = 8) {
        compose.mainClock.autoAdvance = false
        repeat(times) { Thread.sleep(10); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }
    /** A group's name is on screen (Classic and Grid add the kind after it). */
    private fun shown(group: String) = compose.onAllNodes(hasText(group) or hasText("$group - Movie"), useUnmergedTree = true).fetchSemanticsNodes(false).isNotEmpty()
    private fun picture(name: String) {
        val folder = System.getenv("ON_DEMAND_SHOTS") ?: return
        val root = compose.onAllNodes(isRoot()).fetchSemanticsNodes().last().root as ViewRootForTest
        compose.runOnUiThread {
            val bitmap = Bitmap.createBitmap(root.view.width, root.view.height, Bitmap.Config.ARGB_8888)
            root.view.draw(Canvas(bitmap))
            File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    private fun show(layout: HomeLayout, bar: Boolean = false) {
        // Reads the rows the page asks for, as the view model does.
        val onRowsShown: (String, String) -> Unit = { first, last ->
            reports += first to last
            val asked = vodHomeWindow(groups, VodKind.MOVIE, first, 4, last)
            loaded = groups.filter { it in loaded || it in asked }
        }
        compose.setContent { NuvioTheme { CompositionLocalProvider(LocalContentFocusRequester provides remember { FocusRequester() }) { Box(Modifier.fillMaxSize()) {
            if (bar) OnDemandTopBar(null, VodKind.MOVIE, {}, false, {}, {}, {}, {},
                remember { FocusRequester() }, remember { FocusRequester() }, remember { FocusRequester() }, Modifier.align(Alignment.TopEnd).zIndex(1f))
            OnDemandUnderTopBar(bar, headingsFirst = layout != HomeLayout.MODERN) {
            val rows: List<CatalogRow> = remember(loaded) { loaded.map(::row) }
            val homeRows = remember(rows) { rows.map { HomeRow.Catalog(it) } }
            val base = HomeUiState(isLoading = false, catalogRows = rows, homeRows = homeRows, homeLayout = layout, heroSectionEnabled = false)
            when (layout) {
                HomeLayout.CLASSIC -> ClassicHomeContent(
                    uiState = base, posterCardStyle = PosterCardDefaults.Style, focusState = HomeScreenFocusState(),
                    trailerPreviewUrls = emptyMap(), trailerPreviewAudioUrls = emptyMap(), onNavigateToDetail = { _, _, _ -> },
                    onContinueWatchingClick = {}, onContinueWatchingDetails = {}, onNavigateToCatalogSeeAll = { _, _, _ -> },
                    onRemoveContinueWatching = { _, _, _, _ -> }, onRequestTrailerPreview = {},
                    onSaveFocusState = { _, _, _, _, _, _, _, _ -> }, onRowsShown = onRowsShown
                )
                HomeLayout.GRID -> GridHomeContent(
                    uiState = base.copy(gridItems = rows.flatMap { r ->
                        listOf(GridItem.SectionDivider(r.catalogName, r.catalogId, r.addonBaseUrl, r.addonId, r.apiType)) +
                            r.items.map { GridItem.Content(it, r.addonBaseUrl, r.catalogId, r.catalogName, r.addonId) } +
                            GridItem.SeeAll(r.catalogId, r.addonId, r.addonBaseUrl, r.apiType)
                    }),
                    gridFocusState = HomeScreenFocusState(), onNavigateToDetail = { _, _, _ -> }, onContinueWatchingClick = {},
                    onContinueWatchingDetails = {}, onNavigateToCatalogSeeAll = { _, _, _ -> }, onRemoveContinueWatching = { _, _, _, _ -> },
                    onSaveGridFocusState = { _, _, _ -> }, onRowsShown = onRowsShown,
                    stickyTitle = PAGE_TITLE, headingWhenScrolled = bar
                )
                HomeLayout.MODERN -> {
                    val context = LocalContext.current
                    val cache = remember { ModernCarouselRowBuildCache() }
                    val presentation by produceState(ModernHomePresentationState(), rows) {
                        value = buildModernHomePresentation(ModernHomePresentationInput(homeRows = homeRows, catalogRows = rows,
                            continueWatchingItems = emptyList(), upcomingItems = emptyList(), useLandscapePosters = false, showCatalogTypeSuffix = false,
                            showFullReleaseDate = false, showImdbRatings = false, localeTag = "en"), cache, context)
                    }
                    ModernHomeContent(
                        uiState = base, modernPresentation = presentation, focusState = HomeScreenFocusState(),
                        enrichingItemId = remember { mutableStateOf(null) }, enrichedPreviews = remember { mutableStateOf(emptyMap()) },
                        failedEnrichmentIds = remember { mutableStateOf(emptySet()) }, onNavigateToDetail = { _, _, _ -> },
                        onContinueWatchingClick = {}, onRequestTrailerPreview = { _, _, _, _ -> }, onLoadMoreCatalog = { _, _, _ -> },
                        onRemoveContinueWatching = { _, _, _, _ -> }, onSaveFocusState = { _, _, _, _, _, _, _, _ -> }, onRowsShown = onRowsShown
                    )
                }
            }
            }
        } } } }
        settle(15)
    }

    private fun reachesTheLastGroup(layout: HomeLayout) {
        show(layout)
        picture("$layout-top")
        assertTrue("the first group", shown("Group 1"))
        assertTrue("not everything at once: ${loaded.size}", loaded.size < groups.size)
        var swipes = 0
        while (!shown("Group 22") && swipes++ < 60) {
            compose.onRoot().performTouchInput { swipe(Offset(200f, 800f), Offset(200f, 250f), 250) }
            settle()
        }
        picture("$layout-end")
        assertEquals(groups.map { it.name }, loaded.map { it.name })
        assertTrue("the last group is on screen", shown("Group 22"))
    }

    @Test fun `a finger reaches every group in Classic`() = reachesTheLastGroup(HomeLayout.CLASSIC)
    @Test fun `a finger reaches every group in Grid`() = reachesTheLastGroup(HomeLayout.GRID)
    @Test fun `a finger reaches every group in Modern`() = reachesTheLastGroup(HomeLayout.MODERN)

    private val barNames = listOf("Movies", "Series", "Downloads", "Tidy View", "Search", "On Demand Settings")
    /** Where it is drawn, also off the screen. */
    private fun SemanticsNode.place() = Rect(positionInRoot, size.toSize())
    private fun barButtons() = barNames.map { name ->
        compose.onAllNodes(hasClickAction() and (hasText(name) or hasContentDescription(name))).fetchSemanticsNodes().first().place()
    }
    /** The posters and the rows' titles. */
    private fun rowThings() = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { node ->
        val words = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        words.none { it in barNames }
    }.map { it.place() } + compose.onAllNodes(hasText("Group ", substring = true) or hasText(PAGE_TITLE), useUnmergedTree = true).fetchSemanticsNodes().map { it.place() }

    /** Sideways a phone has no height for a line of its own: the buttons make way while the page is scrolled, as Home's do. */
    private fun nothingUnderTheButtons(layout: HomeLayout) {
        show(layout, bar = true)
        fun drag(from: Float, to: Float) {
            compose.onRoot().performTouchInput { swipe(Offset(width / 2f, height * from), Offset(width / 2f, height * to), 400) }
            settle(12)
        }
        fun clear(where: String) {
            val buttons = barButtons().filter { it.bottom > 0f } // Gone, they are above the screen
            val under = rowThings().filter { thing -> buttons.any { it.overlaps(thing) } }
            assertTrue("$layout, $where: $under under the buttons at $buttons", under.isEmpty())
        }
        clear("at the top")
        assertTrue("the buttons are on the screen", barButtons().all { it.top >= 0f })
        val strip = barButtons().maxOf { it.bottom }
        var reached = 0
        repeat(6) { i ->
            drag(.8f, .45f)
            clear("after ${i + 1} swipes")
            if (rowThings().any { it.bottom > 0f && it.top < strip }) reached++
        }
        assertTrue("no poster came up to where the buttons were", reached > 0)
        val scrolled = runCatching { compose.assertLooksAsSaved("on demand sideways $layout scrolled") }
        repeat(10) { drag(.3f, .9f) }
        assertTrue("back at the top the buttons are back", barButtons().all { it.top >= 0f })
        clear("back at the top")
        val top = runCatching { compose.assertLooksAsSaved("on demand sideways $layout top") }
        scrolled.getOrThrow(); top.getOrThrow()
    }

    @Test @Config(qualifiers = Screens.PHONE_SIDEWAYS) fun `sideways nothing is under the buttons in Classic`() = nothingUnderTheButtons(HomeLayout.CLASSIC)
    @Test @Config(qualifiers = Screens.PHONE_SIDEWAYS) fun `sideways nothing is under the buttons in Grid`() = nothingUnderTheButtons(HomeLayout.GRID)
    @Test @Config(qualifiers = Screens.PHONE_SIDEWAYS) fun `sideways nothing is under the buttons in Modern`() = nothingUnderTheButtons(HomeLayout.MODERN)

    /** On a TV the buttons stay: Classic and Grid start under them, or their headings were behind them. */
    private fun startsUnderTheButtons(layout: HomeLayout) {
        show(layout, bar = true)
        val strip = barButtons().maxOf { it.bottom }
        val headings = compose.onAllNodes(hasText("Group ", substring = true) or hasText(PAGE_TITLE), useUnmergedTree = true).fetchSemanticsNodes().map { it.place() }
        assertTrue("$layout: no headings", headings.isNotEmpty())
        assertTrue("$layout: $headings behind the buttons, which end at $strip", headings.all { it.top >= strip })
    }

    @Test @Config(qualifiers = Screens.TV) fun `with a remote the headings start under the buttons in Classic`() = startsUnderTheButtons(HomeLayout.CLASSIC)
    @Test @Config(qualifiers = Screens.TV) fun `with a remote the headings start under the buttons in Grid`() = startsUnderTheButtons(HomeLayout.GRID)

    @Test fun `a page that leaves late doesn't bring the buttons back over a scrolled one`() {
        var old by mutableStateOf(true)
        compose.setContent { if (old) ReportHomeContentScrolled(false); ReportHomeContentScrolled(true) }
        compose.waitForIdle()
        old = false
        compose.waitForIdle()
        assertTrue(HomeTopBarScroll.contentScrolled)
    }

    @Test fun `with a remote the page keeps following the highlight`() {
        show(HomeLayout.CLASSIC)
        picture("remote")
        assertTrue("nothing reported: $reports", reports.isEmpty())
    }
}
