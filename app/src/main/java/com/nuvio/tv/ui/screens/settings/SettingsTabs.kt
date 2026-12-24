package com.nuvio.tv.ui.screens.settings

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Settings → Appearance → Show Sections as Tabs: a page's sections sit in a row of tabs, as in Live TV. Off unless switched on. */
object SettingsTabsOption {
    private const val PREFS = "launcher_settings_tabs"
    private const val KEY_ON = "on"

    @Volatile private var loaded = false
    private val _on = MutableStateFlow(false)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun on(context: Context): StateFlow<Boolean> {
        if (!loaded) reload(context)
        return _on.asStateFlow()
    }

    /** Settings Sync wrote this from another TV: read it again. */
    fun reload(context: Context) {
        _on.value = prefs(context).getBoolean(KEY_ON, false)
        loaded = true
    }

    fun set(context: Context, on: Boolean) {
        _on.value = on
        loaded = true
        prefs(context).edit().putBoolean(KEY_ON, on).apply()
    }
}

/** True while the open settings page shows its sections as tabs ([SettingsTabsOption]). */
internal val LocalSettingsTabbed = staticCompositionLocalOf { false }

/** One settings page's sections as tabs; with the option off every section shows. */
internal class SettingsTabs(
    val on: Boolean,
    val all: List<Pair<String, String>>,
    private val picked: MutableState<String?>
) {
    val selected: String get() = all.firstOrNull { it.first == picked.value }?.first ?: all.first().first

    /** Whether the section [key] is on the page now. */
    fun shows(key: String) = !on || key == selected

    fun select(key: String) {
        picked.value = key
    }

    /** The page's first row takes the focus coming in, unless the tabs do. */
    fun firstRow(requester: FocusRequester?) = requester.takeUnless { on }
}

/** The page's sections in order, each a key and its title. Opens on [start], or on the section a search result is in. */
@Composable
internal fun rememberSettingsTabs(all: List<Pair<String, String>>, start: String? = null): SettingsTabs {
    val section = LocalSettingsSearchJump.current?.destination?.section
    val picked = rememberSaveable { mutableStateOf(section ?: start) }
    LaunchedEffect(section) { if (section != null) picked.value = section }
    return SettingsTabs(LocalSettingsTabbed.current, all, picked)
}

/** The page's row of tabs; nothing with the option off. [list] goes back to its top when another tab is picked. */
@Composable
internal fun SettingsTabRow(tabs: SettingsTabs, first: FocusRequester?, list: LazyListState? = null) {
    if (!tabs.on) return
    val selected = tabs.selected
    var shown by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (selected != shown) list?.scrollToItem(0)
        shown = selected
    }
    SettingsTabStrip(tabs.all, selected, first, tabs::select, searchable = true)
}

/**
 * A row of tabs across the top of a settings page; moving onto one shows it. [searchable]: a search result that is a
 * whole section lands on its tab, as it does on the section's heading in a list.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun <T> SettingsTabStrip(
    tabs: List<Pair<T, String>>, selected: T, first: FocusRequester?, onSelect: (T) -> Unit, searchable: Boolean = false
) {
    // Coming up from the page below lands on the tab you're on, not whichever one is nearest.
    // Only the tab you're on can take focus from outside the row; once focus is in the row, all can.
    var rowHasFocus by remember { mutableStateOf(false) }
    val selectedInView = remember { BringIntoViewRequester() }
    // A search result can open a tab past the edge.
    LaunchedEffect(Unit) { selectedInView.bringIntoView() }
    Row(
        Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .onFocusChanged { rowHasFocus = it.hasFocus }
            .focusGroup()
            // Room for a focused tab to lift without being cut off by the scrolling row.
            .padding(NUVIO_TAB_LIFT_ROOM / 2),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        tabs.forEach { (tab, title) ->
            key(tab) {
                val on = tab == selected
                NuvioTab(
                    text = title,
                    selected = on,
                    onClick = { onSelect(tab) },
                    modifier = Modifier
                        .then(if (on) Modifier.bringIntoViewRequester(selectedInView) else Modifier)
                        .then(if (on && searchable) Modifier.settingsSearchTarget(title, enabled = true) else Modifier)
                        .then(if (on && first != null) Modifier.focusRequester(first) else Modifier)
                        .focusProperties { canFocus = on || rowHasFocus }
                        .onFocusChanged { if (it.isFocused) onSelect(tab) }
                )
            }
        }
    }
}
