package com.nuvio.tv.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.mui.MuiSearchModel
import com.nuvio.tv.livetv.mui.MuiSearchTab
import com.nuvio.tv.livetv.mui.MuiSearchTabs
import com.nuvio.tv.livetv.mui.MuiTheme
import com.nuvio.tv.livetv.mui.tabsFor
import com.nuvio.tv.livetv.ui.SearchResultsRow
import com.nuvio.tv.livetv.ui.SearchScope
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.Screens
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** nuTube's name on Search, with the menu's lettering: its tab (highlighted and not), the search box its results' heading and a menu's choice. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = Screens.TV, application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchNuTubeNameTest {
    @get:Rule val compose = createComposeRule()

    @After fun reset() { MobileMode.touchscreen = false }

    private fun search(name: String, tab: String, touch: Boolean = false) {
        MobileMode.touchscreen = touch
        val settings = LiveTvSettings(showInSidebar = false, onDemandEnabled = false)
        val model = MuiSearchModel("", settings, tab, tabsFor(settings), SearchScope(false, false, false, nuTube = true), {}, {})
        val box = RuntimeEnvironment.getApplication().getString(R.string.search_placeholder_nutube)
        compose.setContent {
            NuvioTheme {
                Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                    SearchInputField(
                        query = "", canMoveToResults = false, voiceFocusRequester = null, searchFocusRequester = FocusRequester(), onSearchFieldFocusChanged = {},
                        onVoiceFocusChanged = {}, onQueryChanged = { _, _ -> }, onSubmit = {}, showVoiceSearch = true, isVoiceListening = false, voiceRmsLevel = 0f,
                        onVoiceSearch = {}, onMoveToResults = {}, onOpenDiscover = {}, showDiscoverButton = false, placeholder = box, keyboardController = null,
                        clearHistoryFocusRequester = null
                    )
                    MuiTheme { MuiSearchTabs(model, FocusRequester(), null, null, FocusRequester(), {}) }
                    SearchResultsRow("nuTube · Channels") {}
                    NuvioMenuRow("Search From Guide Opens", value = "nuTube", onClick = {})
                }
            }
        }
        compose.waitForIdle()
        if (!touch) compose.onAllNodesWithText("nuTube")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.waitForIdle()
        compose.picture(name)
        listOf(box, "nuTube · Channels").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
    }

    @Test fun `on a TV, its tab highlighted`() = search("search-name-tv", MuiSearchTab.EVERYTHING)
    @Test @Config(qualifiers = Screens.PHONE) fun `on a phone`() = search("search-name-phone", MuiSearchTab.EVERYTHING, touch = true)
    @Test @Config(qualifiers = Screens.PHONE) fun `on a phone, its tab picked`() = search("search-name-phone-picked", MuiSearchTab.NUTUBE, touch = true)
}
