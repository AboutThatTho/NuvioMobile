package com.nuvio.tv.youtube

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.mobile.AppBarLook
import com.nuvio.tv.mobile.AppBarPages
import com.nuvio.tv.mobile.AppMark
import com.nuvio.tv.mobile.AppPage
import com.nuvio.tv.ui.navigation.Screen

private val YtTab.icon: ImageVector get() = when (this) {
    YtTab.HOME -> Icons.Default.Home
    YtTab.SUBSCRIPTIONS -> Icons.Default.Subscriptions
    YtTab.LIBRARY -> Icons.Default.VideoLibrary
    YtTab.LIVE -> Icons.Default.LiveTv
    YtTab.MUSIC -> Icons.Default.MusicNote
    YtTab.GAMING -> Icons.Default.SportsEsports
    YtTab.NEWS -> Icons.Default.Newspaper
    YtTab.SPORTS -> Icons.Default.EmojiEvents
    YtTab.SHORTS -> Icons.Default.SlowMotionVideo
}

/** nuTube's pages in a phone's bar: Home, Search, then its other [tabs] in the order you gave them. */
@Composable
internal fun NuTubeBarPages(tabs: List<YtTab>, state: YtUiState, search: NuTubeSearchState, onTab: (YtTab) -> Unit) {
    val searching = search.expanded || state.search != null
    val order: List<YtTab?> = tabs.filter { it == YtTab.HOME } + null + tabs.filter { it != YtTab.HOME } // null: Search
    AppBarPages(Screen.YouTube.route, AppBarLook(Icons.Default.PlayArrow, NuTubeColors.Red), order.map { tab ->
        if (tab == null) AppPage(stringResource(R.string.nav_search), Icons.Default.Search, searching, AppMark.LENS)
        else AppPage(stringResource(tab.titleRes), tab.icon, !searching && state.tab == tab, AppMark.CORNER.takeIf { tab == YtTab.HOME })
    }) { place -> order[place].let { if (it == null) search.open() else onTab(it) } }
}
