package com.nuvio.tv.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.mui.MuiSearchModel
import com.nuvio.tv.livetv.mui.MuiSearchTab
import com.nuvio.tv.livetv.mui.MuiSearchTabs
import com.nuvio.tv.livetv.mui.MuiTheme
import com.nuvio.tv.livetv.mui.tabsFor
import com.nuvio.tv.livetv.ui.SearchScope
import com.nuvio.tv.mobile.mobileDp
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.screens.search.RecentSearchesSection
import com.nuvio.tv.ui.screens.search.SEARCH_EDGE
import com.nuvio.tv.ui.screens.search.SearchInputField
import com.nuvio.tv.ui.testing.EveryScreen
import com.nuvio.tv.ui.testing.LONG_NAME
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Test

/** Search with recent searches, eight being the most it keeps, a very long one among them. */
class RecentSearchesTest : EveryScreen("recent searches") {
    private var searches by mutableStateOf(listOf("waitin", LONG_NAME, "frieren", "the last of us", "Premier League", "計算機と時計", "dune", "cooking shows"))
    private val box = FocusRequester()

    @Composable override fun Page() {
        val settings = LiveTvSettings(showInSidebar = true, onDemandEnabled = true)
        val model = remember { MuiSearchModel("", settings, MuiSearchTab.EVERYTHING, tabsFor(settings), SearchScope(true, true, true), {}, {}) }
        Column(Modifier.padding(vertical = NuvioTheme.spacing.lg), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
            SearchInputField(
                query = "", canMoveToResults = false, voiceFocusRequester = null, searchFocusRequester = box, onSearchFieldFocusChanged = {},
                onVoiceFocusChanged = {}, onQueryChanged = { _, _ -> }, onSubmit = {}, showVoiceSearch = true, isVoiceListening = false, voiceRmsLevel = 0f,
                onVoiceSearch = {}, onMoveToResults = {}, onOpenDiscover = {}, showDiscoverButton = true, placeholder = "Search", keyboardController = null
            )
            MuiTheme { MuiSearchTabs(model, remember { FocusRequester() }, null, null, remember { FocusRequester() }, {}) }
            if (searches.isNotEmpty()) RecentSearchesSection(
                searches, {}, { searches = emptyList() }, { searches = searches - it }, {}, box,
                Modifier.padding(horizontal = mobileDp(SEARCH_EDGE, NuvioTheme.spacing.lg))
            )
        }
    }

    private fun later() { compose.mainClock.advanceTimeBy(600); compose.waitForIdle() }
    private fun button(name: String) = compose.onAllNodes(hasText(name) and hasClickAction()).onLast()

    private fun open() {
        asTelevision()
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { Page() } } }
        later()
    }

    private fun remove(search: String) {
        button(search).performSemanticsAction(SemanticsActions.RequestFocus)
        button(search).performSemanticsAction(SemanticsActions.OnLongClick)
        later()
        compose.picture("recent searches menu")
        compose.assertNothingCutOff { later() }
        button("Remove").performSemanticsAction(SemanticsActions.OnClick)
        later()
    }

    @Test fun `holding a search removes only that one, and the highlight goes to the next`() {
        open()
        listOf("waitin", LONG_NAME, "cooking shows", "Clear History").forEach {
            button(it).performSemanticsAction(SemanticsActions.RequestFocus)
            later()
            compose.picture("recent searches on ${it.take(8)}")
        }
        remove("frieren")
        assertEquals(7, searches.size)
        button("the last of us").assertIsFocused()
        remove("cooking shows")
        button("dune").assertIsFocused()
        assertEquals(listOf("waitin", LONG_NAME, "the last of us", "Premier League", "計算機と時計", "dune"), searches)
    }

    @Test fun `one search, highlighted`() {
        searches = listOf("waitin")
        open()
        button("waitin").performSemanticsAction(SemanticsActions.RequestFocus)
        later()
        compose.picture("recent searches one")
    }

    @Test fun `Clear History empties it`() {
        open()
        button("Clear History").performSemanticsAction(SemanticsActions.OnClick)
        later()
        assertEquals(emptyList<String>(), searches)
    }
}
