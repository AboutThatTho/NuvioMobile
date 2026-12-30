package com.nuvio.tv.mobile

import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.music.MusicBarButtons
import com.nuvio.tv.music.MusicPlayerStore
import com.nuvio.tv.music.MusicTab
import com.nuvio.tv.music.MusicTopNavigation
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.youtube.NuTubeBarPages
import com.nuvio.tv.youtube.NuTubeSearchState
import com.nuvio.tv.youtube.YtTab
import com.nuvio.tv.youtube.YtUiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** nuTube's and Music's own pages in a phone's bar ([MobileAppBar]). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h924dp-port-xhdpi", application = android.app.Application::class)
class MobileAppBarTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val touch = TabletPill(byFinger = true)

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun text(id: Int) = context.getString(id)

    @Before fun touchscreen() = touch.touch()
    @After fun clear() { MobileAppBar.app = null; MobileAppBar.set(context, true) }

    private fun settle() = repeat(14) { compose.mainClock.advanceTimeBy(100); Thread.sleep(20); compose.waitForIdle() }

    private fun whole(label: String) {
        val laidOut = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(laidOut)
        assertFalse("$label is cut off", laidOut.single().hasVisualOverflow)
        assertTrue("$label is broken inside a word", laidOut.single().lineCount <= label.split(' ', '-').size)
    }

    private fun nuTube(name: String) {
        var state by mutableStateOf(YtUiState(tab = YtTab.HOME, signedIn = true))
        val search = NuTubeSearchState()
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
            NuTubeBarPages(YtTab.entries.toList(), state, search) { state = state.copy(tab = it) }
            MobileAppBar.app?.let { MobileAppPagesBar(it, onMore = {}, Modifier.align(Alignment.BottomCenter)) }
        } } }
        settle()
        touch.picture(compose, "appbar-nutube-$name")
        listOf(R.string.nutube_tab_home, R.string.nav_search, R.string.nutube_tab_subscriptions, R.string.button_mapper_x_browse, R.string.mobile_more).forEach { whole(text(it)) }
        compose.onNodeWithText(text(R.string.nav_search)).performClick()
        assertTrue(search.expanded)
        search.collapse()
        compose.onNodeWithText(text(R.string.button_mapper_x_browse)).performClick()
        settle()
        touch.picture(compose, "appbar-browse-$name")
        compose.onNode(hasText(text(R.string.nutube_tab_gaming)) and hasClickAction()).performClick()
        settle()
        assertEquals(YtTab.GAMING, state.tab)
        compose.onNodeWithText(text(R.string.nutube_tab_subscriptions)).performClick()
        settle()
        assertEquals(YtTab.SUBSCRIPTIONS, state.tab)
        compose.onNodeWithText(text(R.string.nutube_tab_subscriptions)).assertIsSelected()
    }

    @Test fun `nuTube's pages`() = nuTube("phone")

    @Test
    @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi")
    fun `in German on a small phone`() = nuTube("german")

    @Test
    @Config(qualifiers = "ru-w360dp-h640dp-port-xhdpi")
    fun `in Russian on a small phone`() = nuTube("russian")

    @Test
    @Config(qualifiers = "sw800dp-w800dp-h1280dp-port-xhdpi")
    fun `on a tablet held upright`() = nuTube("tablet")

    @Test
    fun `More has Nuvio's pages under its name`() {
        val pages = listOf("library" to R.string.nav_library, "search" to R.string.nav_search, "home" to R.string.nav_home, "discover" to R.string.nav_discover)
            .map { (route, label) -> DrawerItem(route, text(label), iconRes = R.raw.sidebar_library) }
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
            MobileMoreSheet(nuvioPagesInMore(pages, text(R.string.phone_search_nuvio)), DrawerItem("settings", text(R.string.nav_settings), iconRes = R.raw.sidebar_settings), UserProfile(1, "Sam", "#1E88E5"), "music", {}, {}, title = text(R.string.app_name))
        } } }
        settle()
        touch.picture(compose, "appbar-more")
        whole(text(R.string.app_name))
        whole(text(R.string.phone_search_nuvio))
    }

    @Test
    fun `the three bars side by side`() {
        val nuvio = listOf(DrawerItem("home", text(R.string.nav_home), icon = Icons.Default.Home), DrawerItem("search", text(R.string.nav_search), iconRes = R.raw.sidebar_search),
            DrawerItem("youtube", "nuTube", iconRes = R.raw.sidebar_nutube), DrawerItem("music", "Music", icon = Icons.Default.LibraryMusic))
        var app by mutableStateOf<List<AppPages>>(emptyList())
        var step by mutableStateOf(0)
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background), Arrangement.spacedBy(NuvioTheme.spacing.xl)) {
            MobileBottomBar(nuvio, "home", moreSelected = false, onSelect = {}, onMore = {})
            when (step) {
                0 -> NuTubeBarPages(YtTab.entries.toList(), YtUiState(tab = YtTab.HOME, signedIn = true), NuTubeSearchState()) {}
                1 -> com.nuvio.tv.music.MusicBarPages(MusicTab.HOME, searching = false) {}
                2 -> com.nuvio.tv.music.MusicBarPages(MusicTab.HOME, searching = true) {}
            }
            app.forEach { MobileAppPagesBar(it, onMore = {}) }
        } } }
        repeat(3) {
            settle()
            compose.runOnIdle { app = app + MobileAppBar.app!!; step++ }
        }
        settle()
        assertEquals(listOf("youtube", "music", "music"), app.map { it.route })
        assertEquals(listOf(AppMark.CORNER, AppMark.LENS), app[1].pages.mapNotNull { it.mark })
        touch.picture(compose, "appbar-three")
    }

    @Test
    fun `Music's top line has its name and buttons, no tabs`() {
        compose.mainClock.autoAdvance = false
        val search = NuTubeSearchState()
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
            MusicTopNavigation(MusicTab.HOME, {}, MusicPlayerStore.State(), "Someone", null, false, {}, {}, {}, {}, {}, {}, MusicBarButtons(), FocusRequester(), search = search, onBack = {}.takeIf { search.expanded }, inBar = true)
        } } }
        settle()
        touch.picture(compose, "appbar-music-top")
        whole(text(R.string.music_nav_label))
        compose.onNodeWithText(text(R.string.music_tab_discover)).assertDoesNotExist()
        compose.runOnIdle { search.open() } // Also over an album, where Back is in the line
        settle()
        touch.picture(compose, "appbar-music-search")
        assertTrue(search.shown)
        compose.onNodeWithText(text(R.string.music_nav_label)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.music_tab_search)).assertExists()
    }
}
