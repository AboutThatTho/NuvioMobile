package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import androidx.tv.material3.Text
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The looks of the phone's bar (Settings > Menu Bar > "Navigation Bar"). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h924dp-port-xhdpi", application = android.app.Application::class)
class MobileBarStyleTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val touch = TabletPill(byFinger = true)

    @Before fun touchscreen() = touch.touch()

    private val pages = listOf(
        DrawerItem("home", "Home", icon = Icons.Default.Home), DrawerItem("search", "Search", icon = Icons.Default.Search),
        DrawerItem("library", "Library", icon = Icons.Default.VideoLibrary), DrawerItem("live_tv", "Live TV", icon = Icons.Default.LiveTv)
    )
    private var chosen: String? = null

    private fun show(look: BarLook) {
        compose.setContent {
            NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                LazyColumn(Modifier.fillMaxSize().testTag("list").nestedScroll(look.follows)) { items(40) { Text("Row $it", Modifier.fillMaxWidth().height(60.dp)) } }
                CompositionLocalProvider(LocalBarLook provides look) {
                    MobileBottomBar(pages, "home", moreSelected = false, onSelect = { chosen = it.route }, onMore = {}, Modifier.align(Alignment.BottomCenter).testTag("bar"))
                }
            } }
        }
        compose.waitForIdle()
    }

    @Test
    fun `expanded has the names, compact and classic only the icons`() {
        var look by mutableStateOf(BarLook(BarStyle.EXPANDED))
        compose.setContent {
            NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                CompositionLocalProvider(LocalBarLook provides look) {
                    MobileBottomBar(pages, "home", moreSelected = false, onSelect = { chosen = it.route }, onMore = {}, Modifier.align(Alignment.BottomCenter))
                }
            } }
        }
        compose.waitForIdle()
        touch.picture(compose, "bar-expanded")
        compose.onNodeWithText("Library").performClick()
        assertEquals("library", chosen)
        for (style in listOf(BarStyle.COMPACT, BarStyle.CLASSIC)) {
            chosen = null
            compose.runOnUiThread { look = BarLook(style) }
            compose.waitForIdle()
            touch.picture(compose, "bar-${style.key}")
            assertEquals(style.key, 0, compose.onAllNodesWithText("Library").fetchSemanticsNodes().size)
            compose.onNodeWithContentDescription("Library").performClick()
            assertEquals(style.key, "library", chosen)
            compose.onNodeWithContentDescription("Home").assertIsSelected()
        }
    }

    @Test
    fun `adaptive shrinks down the page and is back up the page, in the same room`() {
        val look = BarLook(BarStyle.ADAPTIVE)
        show(look)
        val room = compose.onNodeWithTag("bar").getUnclippedBoundsInRoot().height
        compose.onNodeWithText("Library").assertExists()
        compose.onNodeWithTag("list").performTouchInput { swipe(center, center.copy(y = center.y - 400f), 300) }
        compose.waitForIdle()
        assertTrue(look.small)
        compose.onNodeWithText("Library").assertDoesNotExist()
        assertEquals("the pages keep their size", room, compose.onNodeWithTag("bar").getUnclippedBoundsInRoot().height)
        touch.picture(compose, "bar-adaptive-small")
        compose.onNodeWithTag("list").performTouchInput { swipe(center, center.copy(y = center.y + 300f), 300) }
        compose.waitForIdle()
        compose.onNodeWithText("Library").assertExists()
    }

    @Test
    fun `at the end of a page its last row stands clear of the bar`() {
        val look = BarLook(BarStyle.EXPANDED)
        compose.setContent {
            NuvioTheme { Box(Modifier.liftsOverBar(look, 160f)) {
                LazyColumn(Modifier.fillMaxSize().testTag("list")) { items(12) { Text("Row $it", Modifier.fillMaxWidth().height(100.dp)) } }
            } }
        }
        val page = compose.onNodeWithTag("list").getUnclippedBoundsInRoot()
        repeat(3) { compose.onNodeWithTag("list").performTouchInput { swipe(center, center.copy(y = 10f), 200) }; compose.waitForIdle() }
        assertEquals("80 dp up", page.bottom.value - 80f, compose.onNodeWithText("Row 11").getUnclippedBoundsInRoot().bottom.value, 1f)
        assertTrue(look.lifted)
        compose.onNodeWithTag("list").performTouchInput { swipe(center, center.copy(y = center.y + 400f), 300) }
        compose.waitForIdle()
        assertEquals(page.top.value, compose.onNodeWithTag("list").getUnclippedBoundsInRoot().top.value, 1f)
    }

    @Test
    fun `the setting is kept, and an unknown one is the usual bar`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals(BarStyle.STANDARD, MobileAppBar.style(context))
        MobileAppBar.setStyle(context, BarStyle.CLASSIC)
        assertEquals(BarStyle.CLASSIC, MobileAppBar.style(context))
        assertEquals(BarStyle.STANDARD, BarStyle.of("from a newer version"))
    }

    @Test
    fun `the styles can be tried and chosen`() {
        var style by mutableStateOf(BarStyle.STANDARD)
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { BarStyles(style) { style = it } } } }
        compose.waitForIdle()
        compose.onNodeWithText("Adaptive").performClick()
        compose.waitForIdle()
        assertEquals(BarStyle.ADAPTIVE, style)
        touch.picture(compose, "bar-styles")
    }
}
