package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.nuvio.tv.core.apps.InstalledApp
import com.nuvio.tv.core.apps.InstalledAppsViewModel
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.livetv.mui.MuiTopLine
import com.nuvio.tv.livetv.mui.MuiTheme
import com.nuvio.tv.livetv.mui.muiPageFrame
import com.nuvio.tv.livetv.ondemand.OnDemandSeeAll
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.PosterCardDefaults
import com.nuvio.tv.ui.screens.apps.AppsScreen
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.screens.library.LibraryViewMode
import com.nuvio.tv.ui.screens.library.LibraryViewModeRow
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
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

/** A tablet held sideways: nothing of a page lies under the menu's pill, and its top row, Back button included, is level with it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MenuPillRoomTest {
    @get:Rule(order = 0) val tablet = TabletPill()
    @get:Rule(order = 1) val compose = createComposeRule()

    @Before fun touch() = tablet.touch()

    private fun show(content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { content() } }
        settle()
    }
    private fun settle() = repeat(15) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }

    @Composable
    private fun Library() = Column(Modifier.fillMaxSize().padding(horizontal = NuvioTheme.spacing.xxxl, vertical = NuvioTheme.spacing.xl)) {
        LibraryViewModeRow(
            LibraryViewMode.entries, LibraryViewMode.Saved, remember { FocusRequester() }, {},
            trailing = { NuvioTab("Downloads", selected = false, onClick = {}) }, modifier = Modifier.besideMenuPill(NuvioTheme.spacing.xl)
        )
    }

    @Composable
    private fun Calendar() = MuiTheme {
        Column(Modifier.fillMaxSize().muiPageFrame()) { MuiTopLine(tabs = { NuvioTab("Saved", selected = true, onClick = {}) }, buttons = {}) }
    }

    @Test
    fun `Library's tabs`() {
        show { tablet.Page { Library() } }
        tablet.assertClear(compose, "library", top = "Saved")
    }

    @Test
    fun `On Demand's See All`() {
        show {
            tablet.Page {
                OnDemandSeeAll(
                    CatalogRow("a", "A", "https://example.com", "top", "Science Fiction and Fantasy", ContentType.MOVIE, items = emptyList()),
                    PosterCardDefaults.Style, true, {}, {}, {}, {}, sortLabel = "A-Z"
                )
            }
        }
        tablet.assertClear(compose, "see-all", top = "Science Fiction and Fantasy")
    }

    @Test
    fun `Apps, with and without the note of hidden ones`() {
        val apps = MutableStateFlow(List(20) { InstalledApp("app$it", "App $it", true) })
        val model = mockk<InstalledAppsViewModel>(relaxed = true) { every { pageApps } returns apps; every { this@mockk.apps } returns apps; coEvery { image(any(), any()) } returns null }
        show { tablet.Page { AppsScreen(model) } }
        tablet.assertClear(compose, "apps")
        apps.value = apps.value.map { it.copy(hiddenOnPage = it.packageName == "app1") }
        settle()
        tablet.assertClear(compose, "apps-note")
    }

    private lateinit var nav: NavHostController

    private fun opened(page: String, content: @Composable () -> Unit) {
        show {
            nav = rememberNavController()
            CompositionLocalProvider(LocalPhoneNav provides nav) {
                tablet.Page {
                    NavHost(nav, "home") {
                        listOf("home", "search").forEach { route -> mobilePage(route) { Box(Modifier.fillMaxSize()) } }
                        mobilePage(page) { content() }
                    }
                }
            }
        }
        compose.runOnUiThread { nav.navigate("search"); nav.navigate(page) }
        settle()
        tablet.assertClear(compose, "back-$page", top = "Saved")
        val back = compose.onNodeWithContentDescription("Back", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val tab = compose.onNodeWithText("Saved", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("the tabs after Back: $back $tab", tab.left > back.right)
        assertEquals("level", tab.center.y, back.center.y, 3f)
    }

    @Test fun `the Back button of a page opened from another stands beside the pill`() = opened("library") { Library() }

    @Test fun `and on the redesigned pages`() = opened("calendar") { Calendar() }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-mdpi")
    fun `upright, with the bottom bar and no pill, a row stays where it was`() {
        show { Library() }
        val tab = compose.onNodeWithText("Saved", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        tablet.picture(compose, "library-upright")
        assertTrue("$tab", tab.left < 90f && tab.top < 60f)
    }
}
