package com.nuvio.tv.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.mui.MuiScale
import com.nuvio.tv.livetv.mui.MuiSearchModel
import com.nuvio.tv.livetv.mui.MuiSearchTab
import com.nuvio.tv.livetv.mui.MuiSearchTabs
import com.nuvio.tv.livetv.mui.MuiSportsTopBar
import com.nuvio.tv.livetv.mui.MuiTheme
import com.nuvio.tv.livetv.mui.tabsFor
import com.nuvio.tv.livetv.mui.SportsTab
import com.nuvio.tv.livetv.ui.SearchScope
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioPageTop
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.NuvioTabRow
import com.nuvio.tv.ui.screens.detail.EpisodesRow
import com.nuvio.tv.ui.screens.detail.SeasonTabs
import com.nuvio.tv.ui.testing.EveryScreen
import com.nuvio.tv.ui.testing.LONG_NAME

/** A title's seasons and episodes. */
class EpisodesOnEveryScreenTest : EveryScreen("episodes") {
    @Composable override fun Page() {
        val first = Video(id = "tt1:1:1", title = LONG_NAME, released = null, thumbnail = null, season = 1, episode = 1, overview = "The first one, told in a line or two.")
        Column(Modifier.padding(vertical = 40.dp)) {
            SeasonTabs((1..12).toList(), 1, {}, selectedTabFocusRequester = remember { FocusRequester() })
            EpisodesRow((1..8).map { first.copy(id = "tt1:1:$it", episode = it) }, onEpisodeClick = {}, onToggleEpisodeWatched = {})
        }
    }
}

/** Search's tabs. */
class SearchTabsOnEveryScreenTest : EveryScreen("search tabs") {
    @Composable override fun Page() {
        val settings = LiveTvSettings(showInSidebar = true, onDemandEnabled = true)
        val model = remember { MuiSearchModel("", settings, MuiSearchTab.EVERYTHING, tabsFor(settings), SearchScope(true, true, true), {}, {}) }
        Column(Modifier.padding(vertical = 40.dp)) { MuiTheme { MuiSearchTabs(model, remember { FocusRequester() }, null, null, remember { FocusRequester() }, {}) } }
    }
}

/** The line across the top of Sports, like Calendar's and Downloads'. */
class SportsBarOnEveryScreenTest : EveryScreen("sports bar") {
    @Composable override fun Page() = MuiTheme { MuiScale {
        Column(Modifier.fillMaxSize().padding(16.dp)) { MuiSportsTopBar(SportsTab.EVENTS, remember { FocusRequester() }, false, "10:07 PM", null, {}, {}, {}, {}, {}) }
    } }
}

/** A page's top line and the shared tabs and buttons, with long names. */
class PageTopOnEveryScreenTest : EveryScreen("page top") {
    @Composable override fun Page() {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            NuvioPageTop(LONG_NAME, subtitle = "What this page is for", actions = { NuvioRoundButton(Icons.Default.Settings, "Settings", {}) })
            NuvioTabRow { listOf("All", LONG_NAME, "Movies").forEach { NuvioTab(it, it == "All", {}) } }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { NuvioActionButton("Play", {}, primary = true); NuvioActionButton("Trailer", {}) }
        }
    }
}

/** A page with nothing on it. */
class MessageOnEveryScreenTest : EveryScreen("message") {
    @Composable override fun Page() = NuvioMessage(LONG_NAME, "The server didn't answer. Check the address, or try again later.", Modifier.fillMaxSize(), action = "Retry", onAction = {})
}

/** The menu a held press opens. */
class MenuOnEveryScreenTest : EveryScreen("menu") {
    @Composable override fun Page() = NuvioMenuDialog(LONG_NAME, {}, subtitle = "Resume S1E3", suppressFirstKeyUp = false) {
        listOf("Go to Details", "Mark as Watched", LONG_NAME, "Add to Queue", "Remove").forEach { NuvioMenuRow(it, {}) }
        NuvioMenuRow("Playback Order", {}, value = "DVD Order")
    }
}

/** A dialog that asks something. */
class DialogOnEveryScreenTest : EveryScreen("dialog") {
    @Composable override fun Page() = NuvioDialog({}, LONG_NAME, subtitle = "This can't be undone. Your other devices keep theirs.", suppressFirstKeyUp = false) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { NuvioActionButton("Cancel", {}); NuvioActionButton("Remove", {}) }
    }
}
