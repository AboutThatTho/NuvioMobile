@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.nuvio.tv.livetv.mui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.sidebarLabelInline
import com.nuvio.tv.sidebarLabelText
import com.nuvio.tv.ui.components.LocalButtonRest
import com.nuvio.tv.ui.components.MenuButton
import com.nuvio.tv.ui.components.NuvioButtonSurface
import com.nuvio.tv.ui.components.NuvioChoice
import com.nuvio.tv.ui.components.NuvioChoiceMenu
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.rememberSettingsButton
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.settings.LocalAllSettings
import com.nuvio.tv.ui.screens.settings.PageSettingsPanel
import com.nuvio.tv.ui.screens.settings.PanelSwitch
import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge
import com.nuvio.tv.livetv.ui.SearchScope
import com.nuvio.tv.livetv.ui.onMenu
import com.nuvio.tv.livetv.ui.parseSearchOrder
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
private fun tabName(tab: String): String = when (tab) {
    MuiSearchTab.LIVE -> stringResource(R.string.iptv_settings_live_tv)
    MuiSearchTab.ON_DEMAND -> stringResource(R.string.iptv_settings_on_demand)
    MuiSearchTab.CATALOG -> stringResource(R.string.iptv_settings_movies_series_2)
    MuiSearchTab.NUTUBE -> com.nuvio.tv.NUTUBE_LABEL
    MuiSearchTab.MUSIC -> stringResource(R.string.music_nav_label)
    else -> stringResource(R.string.muisearch_everything)
}

/**
 * What the search looks in, at the end of the search box: a button with the one in use, which opens the others and the
 * search settings. Upright on a phone it is only an icon, lit while it isn't Everything (the box says what is searched).
 */
@Composable
internal fun MuiSearchFilter(model: MuiSearchModel, focus: FocusRequester, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    val settings = rememberSettingsButton { settingsOpen = true }
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.usenet_filters)
    val name = tabName(model.tab)
    val upright = com.nuvio.tv.mobile.rememberIsMobileView()
    fun back() { scope.launch { withFrameNanos { }; runCatching { focus.requestFocus() } } }
    MenuButton({ open = true }) { place, press ->
        val button = modifier.then(place).then(settings.modifier).focusRequester(focus)
        if (upright) NuvioRoundButton(Icons.Default.FilterList, "$title: $name", press, button, selected = model.tab != MuiSearchTab.EVERYTHING)
        else CompositionLocalProvider(LocalButtonRest provides NuvioTheme.colors.SurfaceVariant) { // Apart from the box it is in
            NuvioButtonSurface(press, button, contentPadding = PaddingValues(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.sm)) {
                Text(sidebarLabelText(name), inlineContent = sidebarLabelInline(LocalContentColor.current), maxLines = 1)
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
        }
    }
    if (open) NuvioChoiceMenu(
        title, model.tabs.map { NuvioChoice(it, tabName(it)) }, selected = model.tab,
        onPick = { open = false; model.setTab(it); back() }, onDismiss = { open = false },
        more = { NuvioMenuRow(stringResource(R.string.muisearch_settings_title), onClick = { open = false; settings.onClick() }) },
    )
    if (settingsOpen) MuiTheme {
        MuiSearchSettingsPanel(model) {
            settingsOpen = false
            back()
        }
    }
}

/**
 * The search settings, dropping down from the filter button: which tab a search from the guide / from On Demand
 * opens on, how the Live TV results look and the channel preview. The order of the results is in Settings.
 */
@Composable
internal fun MuiSearchSettingsPanel(model: MuiSearchModel, onClose: () -> Unit) {
    val s = model.settings
    val allSettings = LocalAllSettings.current
    val guideStart = muiSearchStartTab(LiveTvSearchBridge.GUIDE, s)
    val onDemandStart = muiSearchStartTab(LiveTvSearchBridge.ON_DEMAND, s)
    val view = s.searchResultsView.takeIf { it in RESULT_VIEWS } ?: "cards"
    PageSettingsPanel(stringResource(R.string.muisearch_settings_title), onClose, { onClose(); allSettings(null) }) { first ->
        // On a phone the tab stands under the name: beside it a long one made the row taller, a short one didn't.
        val under = com.nuvio.tv.mobile.rememberIsMobileView()
        NuvioMenuRow(
            stringResource(R.string.muisearch_opens_guide), value = tabName(guideStart).takeUnless { under },
            description = tabName(guideStart).takeIf { under }, modifier = Modifier.focusRequester(first),
            onClick = { model.update { it.copy(searchStartGuide = model.tabs.after(guideStart)) } },
        )
        NuvioMenuRow(
            stringResource(R.string.muisearch_opens_on_demand), value = tabName(onDemandStart).takeUnless { under },
            description = tabName(onDemandStart).takeIf { under },
            onClick = { model.update { it.copy(searchStartOnDemand = model.tabs.after(onDemandStart)) } },
        )
        NuvioMenuRow(
            stringResource(R.string.muisearch_results_look),
            value = stringResource(when (view) {
                "posters" -> R.string.iptv_search_view_posters
                "list" -> R.string.iptv_search_view_list
                else -> R.string.iptv_search_view_cards
            }),
            onClick = { model.update { it.copy(searchResultsView = RESULT_VIEWS.after(view)) } },
        )
        PanelSwitch(stringResource(R.string.iptv_settings_preview_channels_behind_search), s.searchPreview) {
            model.update { it.copy(searchPreview = !it.searchPreview) }
        }
    }
}

private val RESULT_VIEWS = listOf("posters", "cards", "list")

/** The choice after [current], round to the first again. */
internal fun List<String>.after(current: String): String = this[(indexOf(current) + 1) % size]
