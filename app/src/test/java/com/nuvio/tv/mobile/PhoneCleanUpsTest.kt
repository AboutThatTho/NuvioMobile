package com.nuvio.tv.mobile

import com.nuvio.tv.ui.components.NuvioPageTop
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.NavHost
import androidx.navigation.NavHostController
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performTouchInput
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.height as heightOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import org.junit.Assert.assertFalse
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.domain.model.FolderViewMode
import com.nuvio.tv.livetv.home.SavedHomeIds
import com.nuvio.tv.ui.screens.collection.FolderDetailGridFocusState
import com.nuvio.tv.ui.screens.collection.FolderDetailUiState
import com.nuvio.tv.ui.screens.collection.FolderTab
import com.nuvio.tv.ui.screens.collection.TabbedGridContent
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.channelsWithIds
import androidx.compose.runtime.CompositionLocalProvider
import androidx.tv.material3.Text
import io.mockk.every
import io.mockk.mockk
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

/** Small things on an upright phone that were reported together (Discord, "UI fixes", Dec 28 and 29). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneCleanUpsTest {
    @get:Rule val compose = createComposeRule()

    @Before fun phone() { MobileMode.phoneDevice = true }

    @After fun clear() { MobileMode.phoneDevice = false }

    @Test
    fun `a row's arrow opens its list, takes no height and isn't on the queue`() {
        val opened = mutableListOf<String>()
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalMobileSeeAll provides { id, _, _ -> opened += id }) {
                    Row(Modifier.fillMaxWidth().testTag("row")) {
                        Text("Popular", Modifier.testTag("name"))
                        MobileRowArrow("popular", "addon", "movie")
                        MobileRowArrow("queue", SavedHomeIds.QUEUE_ADDON, "movie")
                    }
                }
            }
        }
        compose.onAllNodesWithContentDescription("See All", ignoreCase = true).assertCountEquals(1)
        compose.onNodeWithContentDescription("See All", ignoreCase = true).performClick()
        assertEquals(listOf("popular"), opened)
        assertEquals(compose.onNodeWithTag("name").getUnclippedBoundsInRoot().height, compose.onNodeWithTag("row").getUnclippedBoundsInRoot().height)
    }

    @Test
    fun `a collection's tabs have their own line under its name`() {
        val folder = mockk<CollectionFolder>(relaxed = true) { every { title } returns "Comedy" }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme {
                androidx.compose.foundation.layout.Column { // As the page has it
                TabbedGridContent(
                    uiState = FolderDetailUiState(viewMode = FolderViewMode.TABBED_GRID, tabs = listOf("Movies", "Series", "Documentaries", "Stand-Up").map { FolderTab(label = it, isLoading = true) }),
                    folder = folder, tabFocusState = FolderDetailGridFocusState(), onSelectTab = {}, onRetry = {},
                    onNavigateToDetail = { _, _, _ -> }, onSaveFocusState = { _, _, _ -> }
                )
                }
            }
        }
        repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        val name = compose.onNodeWithText("Comedy").assertIsDisplayed().getUnclippedBoundsInRoot()
        val tab = compose.onNodeWithText("Movies").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("under it: $name, $tab", tab.top >= name.bottom)
        assertTrue("from the page's edge: $tab", tab.left < 48.dp)
    }

    @Test
    fun `Back on Home keeps the app open, but not with Full Exit on Close`() {
        assertTrue(backKeepsPhoneOpen(fullExit = false))
        assertFalse(backKeepsPhoneOpen(fullExit = true))
        MobileMode.phoneDevice = false
        assertFalse("a TV", backKeepsPhoneOpen(fullExit = false))
    }

    @Test
    fun `a collection's page slides up over its picture and gives it back`() {
        val list = LazyListState()
        compose.setContent {
            NuvioTheme {
                MobileFolderPage("Comedy", "https://example.com/a.png") {
                    LazyColumn(Modifier.fillMaxSize().testTag("list"), list) { items(40) { Text("Row $it", Modifier.fillMaxWidth().heightOf(60.dp)) } }
                }
            }
        }
        fun title() = compose.onNodeWithText("Comedy").getUnclippedBoundsInRoot().top
        val below = title()
        assertTrue("under the picture: $below", below >= 170.dp)
        compose.onNodeWithTag("list").performTouchInput { swipe(center, center.copy(y = center.y - 900f), 400) }
        compose.waitForIdle()
        assertTrue("over the picture: ${title()}", title() < 40.dp)
        assertTrue("and the list went on", list.firstVisibleItemIndex > 0)
        repeat(3) { compose.onNodeWithTag("list").performTouchInput { swipe(center, center.copy(y = center.y + 900f), 400) }; compose.waitForIdle() }
        assertEquals(below.value, title().value, 1f)
    }

    @Test
    fun `Back stands beside a page's title, and above a page without one`() {
        lateinit var nav: NavHostController
        compose.setContent {
            nav = rememberNavController()
            NuvioTheme {
                CompositionLocalProvider(LocalPhoneNav provides nav, LocalMobileBarRoom provides MobileBarRoom(56.dp, 24.dp)) {
                    NavHost(nav, "home") {
                        mobilePage("home") { Box(Modifier.fillMaxSize()) }
                        mobilePage("discover_picker") {
                            LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                                item { NuvioPageTop("Pick Something") }
                                items(40) { Text("Row $it", Modifier.fillMaxWidth().heightOf(60.dp)) }
                            }
                        }
                        mobilePage("calendar") { Text("Today") }
                    }
                }
            }
        }
        compose.runOnUiThread { nav.navigate("discover_picker") }
        compose.waitForIdle()
        fun back() = compose.onNodeWithContentDescription("Back").getUnclippedBoundsInRoot()
        val title = compose.onNodeWithText("Pick Something").getUnclippedBoundsInRoot()
        assertTrue("beside: ${back()} $title", title.left >= back().right)
        assertEquals("level", ((title.top + title.bottom) / 2).value, ((back().top + back().bottom) / 2).value, 2f)
        val list = compose.onNodeWithTag("list").getUnclippedBoundsInRoot().top
        assertEquals("no line above", 24f, list.value, 1f)
        // Scrolled away, it doesn't leave a line behind.
        compose.onNodeWithTag("list").performTouchInput { swipe(center, center.copy(y = 10f), 200) }
        compose.waitForIdle()
        assertEquals(24f, compose.onNodeWithTag("list").getUnclippedBoundsInRoot().top.value, 1f)
        compose.runOnUiThread { nav.navigate("calendar") }
        compose.waitForIdle()
        assertTrue("above", compose.onNodeWithText("Today").getUnclippedBoundsInRoot().top >= back().bottom)
    }

    @Test
    fun `subscribed channels take the id the page has for their name`() = assertEquals(
        listOf("1" to "Alpha", "2" to "beta"),
        channelsWithIds(page = listOf("2" to "beta", "1" to "Alpha"), listed = listOf(null to "Beta ", null to "Unknown", "1" to "Alpha"))
    )
}
