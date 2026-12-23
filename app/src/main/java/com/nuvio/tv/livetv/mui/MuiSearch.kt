@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.nuvio.tv.livetv.mui

import com.nuvio.tv.ui.components.skinCard
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.mobile.mobileRowScroll
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge
import com.nuvio.tv.livetv.ui.SearchScope
import com.nuvio.tv.livetv.ui.onMenu
import com.nuvio.tv.livetv.ui.parseSearchOrder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The Modern Interface search: its tabs, what each one searches, and the settings that shape them. */
internal object MuiSearchTab {
    const val EVERYTHING = "everything"
    const val LIVE = "live"
    const val ON_DEMAND = "ondemand"
    const val CATALOG = "catalog"
    const val NUTUBE = "nutube"
    const val MUSIC = "music"
}

/** What the old per-place switches search from [origin] (live, on demand, movies & shows). Home and the side menu: everything. */
private fun oldSwitches(origin: String, s: LiveTvSettings): Triple<Boolean, Boolean, Boolean> = when (origin) {
    LiveTvSearchBridge.GUIDE -> Triple(s.guideSearchLive, s.guideSearchOnDemand, s.guideSearchCatalog)
    LiveTvSearchBridge.ON_DEMAND -> Triple(s.onDemandSearchLive, s.onDemandSearchOnDemand, s.onDemandSearchCatalog)
    LiveTvSearchBridge.LIVE_TV -> Triple(true, false, false)
    else -> Triple(true, true, true)
}

/** The tabs this search offers: Live TV, On Demand and nuTube only when they are on in the menu settings. */
internal fun tabsFor(s: LiveTvSettings): List<String> {
    val apps = SearchScope(live = false, catalog = false, onDemand = false, nuTube = true, music = true).onMenu(s)
    return listOf(MuiSearchTab.EVERYTHING) +
        (if (s.showInSidebar) listOf(MuiSearchTab.LIVE) else emptyList()) +
        (if (s.onDemandEnabled) listOf(MuiSearchTab.ON_DEMAND) else emptyList()) +
        MuiSearchTab.CATALOG +
        listOfNotNull(MuiSearchTab.NUTUBE.takeIf { apps.nuTube }, MuiSearchTab.MUSIC.takeIf { apps.music })
}

/**
 * The tab a search opened from [origin] starts on: the one picked in the search settings, or (for anyone who never
 * picked) what their old switches searched, so nobody's search changes: one place on = that tab, several = Everything.
 */
internal fun muiSearchStartTab(origin: String, s: LiveTvSettings): String {
    val tabs = tabsFor(s)
    val picked = when (origin) {
        LiveTvSearchBridge.GUIDE -> s.searchStartGuide
        LiveTvSearchBridge.ON_DEMAND -> s.searchStartOnDemand
        else -> ""
    }
    if (picked in tabs) return picked
    val (live, onDemand, catalog) = oldSwitches(origin, s)
    val l = live && s.showInSidebar
    val o = onDemand && s.onDemandEnabled
    return when {
        l && !o && !catalog -> MuiSearchTab.LIVE
        o && !l && !catalog -> MuiSearchTab.ON_DEMAND
        catalog && !l && !o -> MuiSearchTab.CATALOG
        else -> MuiSearchTab.EVERYTHING
    }
}


internal class MuiSearchModel(
    val origin: String,
    val settings: LiveTvSettings,
    val tab: String,
    val tabs: List<String>,
    val scope: SearchScope,
    val setTab: (String) -> Unit,
    val update: ((LiveTvSettings) -> LiveTvSettings) -> Unit,
)

/** The Modern Interface search state, or null with the classic look (then search works exactly as before). */
@Composable
internal fun rememberMuiSearch(): MuiSearchModel? {
    if (!com.nuvio.tv.livetv.ui.ModernLook.on) return null
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember {
        dagger.hilt.android.EntryPointAccessors.fromApplication(
            context.applicationContext, com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint::class.java
        ).liveTvPreferences()
    }
    val saved by prefs.settings.collectAsStateWithLifecycle(initialValue = null)
    val s = saved ?: LiveTvSettings()
    val origin by LiveTvSearchBridge.origin.collectAsStateWithLifecycle()
    var picked by remember(origin) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val tabs = tabsFor(s)
    val tab = picked?.takeIf { it in tabs } ?: muiSearchStartTab(origin, s)
    val live = s.showInSidebar
    val onDemand = s.onDemandEnabled
    val search = when (tab) {
        MuiSearchTab.LIVE -> SearchScope(live = true, catalog = false, onDemand = false)
        MuiSearchTab.ON_DEMAND -> SearchScope(live = false, catalog = false, onDemand = true)
        MuiSearchTab.CATALOG -> SearchScope(live = false, catalog = true, onDemand = false)
        MuiSearchTab.NUTUBE -> SearchScope(live = false, catalog = false, onDemand = false, nuTube = true)
        MuiSearchTab.MUSIC -> SearchScope(live = false, catalog = false, onDemand = false, music = true)
        // Everything is everything, wherever search was opened: Live TV, On Demand, your add-ons' movies & series,
        // nuTube and Music.
        else -> SearchScope(live = live, catalog = true, onDemand = onDemand, nuTube = true, music = true).onMenu(s)
    }.copy(order = parseSearchOrder(s.searchOrder))
    return MuiSearchModel(
        origin = origin, settings = s, tab = tab, tabs = tabs, scope = search,
        setTab = { picked = it },
        update = { change -> scope.launch { prefs.updateSettings(change) } },
    )
}

@Composable
private fun tabIcon(tab: String): androidx.compose.ui.graphics.vector.ImageVector = when (tab) {
    MuiSearchTab.LIVE -> Icons.Filled.LiveTv
    MuiSearchTab.ON_DEMAND -> Icons.Filled.OndemandVideo
    MuiSearchTab.CATALOG -> Icons.Filled.Explore
    MuiSearchTab.NUTUBE -> Icons.Filled.SmartDisplay
    MuiSearchTab.MUSIC -> Icons.Filled.MusicNote
    else -> Icons.Filled.Apps
}

@Composable
private fun tabName(tab: String): String = when (tab) {
    MuiSearchTab.LIVE -> stringResource(R.string.iptv_settings_live_tv)
    MuiSearchTab.ON_DEMAND -> stringResource(R.string.iptv_settings_on_demand)
    MuiSearchTab.CATALOG -> stringResource(R.string.iptv_settings_movies_series_2)
    MuiSearchTab.NUTUBE -> com.nuvio.tv.NUTUBE_LABEL
    MuiSearchTab.MUSIC -> stringResource(R.string.music_nav_label)
    else -> stringResource(R.string.muisearch_everything)
}

/**
 * The tabs under the search box and the gear button that opens the search settings. Up goes to the search box,
 * Down to [downTo] (the first results).
 */
@Composable
internal fun MuiSearchTabs(
    model: MuiSearchModel,
    entry: FocusRequester,
    upTo: FocusRequester?,
    downTo: FocusRequester?,
    gearFocus: FocusRequester,
    onGear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keep = Modifier.focusProperties {
        if (upTo != null) up = upTo
        if (downTo != null) down = downTo
    }
    val upright = com.nuvio.tv.mobile.rememberIsMobileView()
    val names = model.tabs.map { tabName(it) }
    val scroll = rememberScrollState()
    // Tabs too wide for the row give up their icons, so every name is in full view.
    var icons by remember(names, LocalConfiguration.current.screenWidthDp) { mutableStateOf(true) }
    LaunchedEffect(scroll.maxValue) { if (!upright && scroll.maxValue in 1 until Int.MAX_VALUE) icons = false }
    val tabs: @Composable () -> Unit = {
        model.tabs.forEachIndexed { i, t ->
            // Tabs always show their names.
            MuiTopRound(
                tabIcon(t).takeIf { icons }, names[i], selected = model.tab == t, showName = true,
                modifier = keep.then(if (i == 0) Modifier.focusRequester(entry) else Modifier),
                onClick = { model.setTab(t) },
            )
        }
    }
    Row(
        // Upright on a phone the tabs and the gear are wider than the screen: a finger slides them.
        if (upright) modifier.fillMaxWidth().mobileRowScroll().padding(horizontal = 16.dp)
        else modifier.fillMaxWidth().padding(start = 52.dp - NUVIO_TAB_LIFT_ROOM, end = 52.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (upright) tabs()
        // On a TV the gear keeps its place; names still too long for the row (a very large font) slide.
        else Row(
            Modifier.weight(1f).horizontalScroll(scroll).padding(horizontal = NUVIO_TAB_LIFT_ROOM),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { tabs() }
        MuiFocusBox(keep, shape = CircleShape, scale = 1f, requester = gearFocus, onClick = onGear) { _ ->
            Box(Modifier.size(MuiTopBarHeight).skinCard(CircleShape, Mui.Card), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Settings, stringResource(R.string.muisearch_settings_title), tint = Mui.Text, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    MuiText(text.uppercase(), size = 12, weight = FontWeight.Bold, color = Mui.Dim, modifier = Modifier.padding(start = 6.dp, top = 16.dp, bottom = 6.dp))
}


@Composable
private fun SwitchTile(label: String, note: String?, on: Boolean, requester: FocusRequester? = null, onClick: () -> Unit) =
    MuiSwitchRow(label, note, on, requester = requester, onClick = onClick)


@Composable
private fun ValueTile(label: String, value: String, onClick: () -> Unit) = MuiValueRow(label, value, onClick = onClick)

/** A row of choices; the picked one shows the accent. */
@Composable
private fun Choices(options: List<Pair<String, String>>, picked: String, first: FocusRequester? = null, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (key, label) ->
            MuiPill(
                text = label, selected = picked == key, height = 40.dp,
                modifier = if (i == 0 && first != null) Modifier.focusRequester(first) else Modifier,
                onClick = { onPick(key) },
            )
        }
    }
}

private val ORDERS = listOf(
    listOf("live", "ondemand", "catalog"), listOf("live", "catalog", "ondemand"),
    listOf("ondemand", "live", "catalog"), listOf("ondemand", "catalog", "live"),
    listOf("catalog", "live", "ondemand"), listOf("catalog", "ondemand", "live"),
)

/**
 * The search settings, over the search screen: which tab a search from the guide / from On Demand opens on, how the Live TV results look, their order and the channel preview. Every row
 * writes the same Live TV setting as Settings, so the two always agree.
 */
@Composable
internal fun MuiSearchSettingsPanel(model: MuiSearchModel, onClose: () -> Unit) {
    val s = model.settings
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
    val tabOptions = model.tabs.map { it to tabName(it) }
    val guideStart = muiSearchStartTab(LiveTvSearchBridge.GUIDE, s)
    val onDemandStart = muiSearchStartTab(LiveTvSearchBridge.ON_DEMAND, s)
    val liveName = stringResource(R.string.iptv_settings_live_tv)
    val odName = stringResource(R.string.iptv_settings_on_demand)
    val catName = stringResource(R.string.iptv_settings_movies_series_2)
    fun short(k: String) = when (k) { "live" -> liveName; "ondemand" -> odName; else -> catName }
    val order = parseSearchOrder(s.searchOrder)
    val view = s.searchResultsView.takeIf { it == "posters" || it == "list" } ?: "cards"
    MuiSidePanel(title = stringResource(R.string.muisearch_settings_title), onClose = onClose, width = 600.dp) {
        Heading(stringResource(R.string.muisearch_opens_guide))
        Choices(tabOptions, guideStart, first) { k -> model.update { it.copy(searchStartGuide = k) } }
        Heading(stringResource(R.string.muisearch_opens_on_demand))
        Choices(tabOptions, onDemandStart) { k -> model.update { it.copy(searchStartOnDemand = k) } }
        Heading(stringResource(R.string.muisearch_results_look))
        Choices(
            listOf(
                "posters" to stringResource(R.string.iptv_search_view_posters),
                "cards" to stringResource(R.string.iptv_search_view_cards),
                "list" to stringResource(R.string.iptv_search_view_list),
            ), view
        ) { k -> model.update { it.copy(searchResultsView = k) } }
        Heading(stringResource(R.string.muisearch_results))
        ValueTile(stringResource(R.string.iptv_settings_search_results_order), order.joinToString(" · ") { short(it) }) {
            val at = ORDERS.indexOf(order).let { if (it < 0) 0 else it }
            model.update { it.copy(searchOrder = ORDERS[(at + 1) % ORDERS.size].joinToString(",")) }
        }
        Spacer(Modifier.height(8.dp))
        SwitchTile(stringResource(R.string.iptv_settings_preview_channels_behind_search), null, s.searchPreview) {
            model.update { it.copy(searchPreview = !it.searchPreview) }
        }
        Spacer(Modifier.height(8.dp))
        val allSettings = com.nuvio.tv.ui.screens.settings.LocalAllSettings.current
        MuiValueRow(stringResource(R.string.quick_settings_all_settings), null) { onClose(); allSettings(null) }
    }
}
