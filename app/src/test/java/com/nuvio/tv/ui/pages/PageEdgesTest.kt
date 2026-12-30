package com.nuvio.tv.ui.pages

import com.nuvio.tv.livetv.mui.glowRoom
import com.nuvio.tv.livetv.mui.GLOW_ROOM
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.player.StreamListChoice
import com.nuvio.tv.core.player.StreamListFilter
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.mui.MuiPill
import com.nuvio.tv.livetv.mui.MuiSearchModel
import com.nuvio.tv.livetv.mui.MuiSearchTab
import com.nuvio.tv.livetv.mui.MuiSearchFilter
import com.nuvio.tv.livetv.mui.MuiTheme
import com.nuvio.tv.livetv.mui.SectionTitle
import com.nuvio.tv.livetv.mui.tabsFor
import com.nuvio.tv.livetv.ui.SearchScope
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.mobile.menuRoute
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.detail.EpisodesRow
import com.nuvio.tv.ui.screens.detail.SeasonTabs
import com.nuvio.tv.ui.screens.search.RecentSearchesSection
import com.nuvio.tv.ui.screens.search.SearchInputField
import com.nuvio.tv.ui.screens.settings.settingsScrollArrows
import com.nuvio.tv.ui.screens.stream.SourceChipsRow
import com.nuvio.tv.ui.screens.stream.StreamListControls
import com.nuvio.tv.ui.testing.Screens
import com.nuvio.tv.ui.testing.assertSameStart
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Headings, tabs and cards of a page start on one line, and nothing lies under a list's arrows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = Screens.TV, application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageEdgesTest {
    @get:Rule val compose = createComposeRule()

    @After fun after() { MobileMode.touchscreen = null; MobileMode.phoneDevice = false }

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun show(touch: Boolean = false, content: @Composable () -> Unit) {
        if (touch) MobileMode.touchscreen = true
        compose.setContent { NuvioTheme { content() } }
        compose.waitForIdle()
    }

    private fun search(touch: Boolean = false) {
        val settings = LiveTvSettings(showInSidebar = true, onDemandEnabled = true)
        val model = MuiSearchModel("", settings, MuiSearchTab.EVERYTHING, tabsFor(settings), SearchScope(true, true, true), {}, {})
        show(touch) {
            Column {
                SearchInputField(
                    query = "", canMoveToResults = false, voiceFocusRequester = null, searchFocusRequester = FocusRequester(), onSearchFieldFocusChanged = {},
                    onVoiceFocusChanged = {}, onQueryChanged = { _, _ -> }, onSubmit = {}, showVoiceSearch = true, isVoiceListening = false, voiceRmsLevel = 0f,
                    onVoiceSearch = {}, onMoveToResults = {}, onOpenDiscover = {}, showDiscoverButton = false, placeholder = "Search", keyboardController = null,
                    filter = { MuiSearchFilter(model, FocusRequester()) }
                )
                RecentSearchesSection(listOf("waitin"), {}, {}, {}, {}, FocusRequester())
            }
        }
        compose.assertSameStart(text(R.string.cd_voice_search), text(R.string.search_recent_title))
    }

    @Test fun `Search on a TV`() = search()
    @Test @Config(qualifiers = Screens.PHONE) fun `Search on a phone`() = search(touch = true)

    private fun episodes(touch: Boolean = false) {
        val one = Video(id = "tt1:1:1", title = "Pilot", released = null, thumbnail = null, season = 1, episode = 1, overview = "The first.")
        show(touch) {
            Column {
                SeasonTabs(listOf(1, 2), 1, {}, selectedTabFocusRequester = FocusRequester())
                EpisodesRow(listOf(one, one.copy(id = "tt1:1:2", title = "Second", episode = 2)), onEpisodeClick = {}, onToggleEpisodeWatched = {})
            }
        }
        compose.assertSameStart("Season 1", "Pilot")
    }

    @Test fun `episodes on a TV`() = episodes()
    @Test @Config(qualifiers = Screens.PHONE) fun `episodes on a phone`() = episodes(touch = true)
    @Test @Config(qualifiers = Screens.TABLET_SIDEWAYS) fun `episodes on a tablet`() = episodes(touch = true)

    @Test fun `the source list's Filter button starts where its cards do`() {
        val filter = StreamListFilter()
        show {
            Column {
                SourceChipsRow(StreamListControls(StreamListChoice(), emptyList<Any>(), {}) { c, w -> filter.tally(emptyList(), c, w) }) {}
                Box(Modifier.padding(start = 8.dp)) { androidx.compose.material3.Text("A source") }
            }
        }
        compose.assertSameStart(text(R.string.stream_filter_menu), "A source")
    }

    @Test fun `a Sports heading starts where its cards do`() {
        show { MuiTheme { Column { SectionTitle("Live and today"); MuiPill("A game", false, onClick = {}) } } }
        compose.assertSameStart("Live and today", "A game")
    }

    /** A list of solid white rows: anything white beside the arrow would be text under it. */
    @Test fun `a settings list is clear of its arrow`() {
        show {
            Box(Modifier.size(300.dp).background(Color.Black)) {
                val state = rememberLazyListState()
                LazyColumn(Modifier.settingsScrollArrows(state), state) { items(20) { Box(Modifier.fillMaxWidth().height(60.dp).background(Color.White)) } }
            }
        }
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val page = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(page)) }
        val foot = (300 * compose.density.density).toInt()
        assertEquals("the list is there", android.graphics.Color.WHITE, page.getPixel(10, foot / 2))
        val arrow = (24 * compose.density.density).toInt()
        (1..arrow).forEach { assertEquals("$it px from the foot", android.graphics.Color.BLACK, page.getPixel(10, foot - it)) }
    }

    @Test fun `Settings lights More on a phone, even off the menu`() {
        assertEquals(Screen.Settings.route, menuRoute(null, Screen.Settings.route))
        assertEquals("home", menuRoute("home", "home"))
        assertNull(menuRoute(null, "detail"))
    }

    /** A plain placement or gradient isn't mirrored: in Arabic the rows started 28 dp in and lost their first letters. */
    @Test fun `in Arabic a Sports row starts at the page's right edge`() {
        show {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MuiTheme { Box(Modifier.width(400.dp)) { Column(Modifier.glowRoom().padding(start = GLOW_ROOM)) { androidx.compose.material3.Text("A game") } } }
            }
        }
        val word = compose.onNodeWithText("A game").fetchSemanticsNode().boundsInRoot
        val page = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(with(compose.density) { 400.dp.toPx() } + page.left, word.right, 2f)
    }

    /** A page drawn at a size of its own has to keep a finger's 48 dp too (MobileTouchSize). */
    @Test fun `every page with a size of its own keeps the size of a finger`() {
        val without = listOf("src/main/java/com/nuvio/tv", "../music-tv/kotlin").flatMap { java.io.File(it).walkTopDown().filter { f -> f.extension == "kt" } }
            .filter { it.name != "MainActivity.kt" && it.name != "MobileTouchSize.kt" } // MainActivity changes the text size only
            .filter { file -> file.readText().let { Regex("LocalDensity provides").findAll(it).count() > Regex("touchSizeAt\\(").findAll(it).count() } }.map { it.name }
        assertEquals(emptyList<String>(), without)
    }

    /** Glass's cards are see-through white: with an opacity of their own they turn nearly solid white, and light text on them can't be read. */
    @Test fun `no card colour gets another opacity`() {
        val made = listOf("src/main/java/com/nuvio/tv", "../music-tv/kotlin").flatMap { java.io.File(it).walkTopDown().filter { f -> f.extension == "kt" } }
            .filter { Regex("(surfaceRaised|BackgroundCard|SurfaceVariant)\\.copy\\(alpha").containsMatchIn(it.readText()) }.map { it.name }
        assertEquals(emptyList<String>(), made)
    }

    /** Live TV has its own clock setting: a page that asks the device shows 03:00 beside 3:00 AM. */
    @Test fun `no Live TV page asks the device for its clock`() {
        val asks = java.io.File("src/main/java/com/nuvio/tv/livetv").walkTopDown().filter { it.extension == "kt" && it.name != "LiveTvPreferencesProfiles.kt" }
            .filter { file -> file.readText().let { "is24HourFormat" in it || "getTimeInstance" in it || "use24h: Boolean = true" in it } }.map { it.name }.toList()
        assertEquals(emptyList<String>(), asks)
    }

    /** `clearAndSetSemantics` on a button also wipes its press, which is all a phone's tap and a screen reader have. */
    @Test fun `a button given a spoken name keeps its press`() {
        val dead = listOf("src/main/java", "../music-tv/kotlin").flatMap { java.io.File(it).walkTopDown().filter { file -> file.extension == "kt" } }.flatMap { file ->
            Regex("""clearAndSetSemantics \{([^{}]|\{[^{}]*\})*\}""").findAll(file.readText()).map { it.value }.filter { "Role.Button" in it && "onClick" !in it }.map { file.name }
        }
        assertEquals(emptyList<String>(), dead)
    }
}
