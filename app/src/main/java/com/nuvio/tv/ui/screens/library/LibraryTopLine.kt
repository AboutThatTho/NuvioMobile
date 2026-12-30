package com.nuvio.tv.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.localizedTitle
import com.nuvio.tv.ui.components.MenuButton
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioChoice
import com.nuvio.tv.ui.components.NuvioChoiceMenu
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.NuvioTabSurface
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme

/** The room inside the title's button: it comes off the page's margin, so the name lines up with the posters. */
internal val LibraryTitleRoom @Composable get() = NuvioTheme.spacing.md

/** What the title's menu can show: a saved list, or one of the other views. */
private data class LibraryPlace(val mode: LibraryViewMode, val listKey: String? = null)

/**
 * The top of Library on a TV, one line: the name of what is shown, which opens the menu to change it; the filters in use beside
 * it; and Filters, Sort and the rest of the actions at the end.
 */
@Composable
internal fun LibraryTopLine(
    state: LibraryUiState,
    modes: List<LibraryViewMode>,
    mode: LibraryViewMode,
    filters: LibraryFilters,
    titleFocusRequester: FocusRequester,
    onSelectMode: (LibraryViewMode) -> Unit,
    onClearFilters: () -> Unit,
    onManageLists: () -> Unit,
    onSync: () -> Unit,
    onRefreshCloud: () -> Unit,
    onDownloads: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gap = Arrangement.spacedBy(NuvioTheme.spacing.md)
    val filterFocus = remember { FocusRequester() }
    val saved = mode == LibraryViewMode.Saved
    val inUse = filters.narrowing.filter { it.isOn }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
            LibraryTitle(state, modes, mode, titleFocusRequester, Modifier.weight(1f, fill = false)) { place ->
                onSelectMode(place.mode)
                place.listKey?.let(filters.list.onSelect)
            }
            if (saved && inUse.isNotEmpty()) Text(
                inUse.joinToString(" · ") { it.value },
                style = MaterialTheme.typography.bodyLarge,
                color = NuvioTheme.colors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        if (saved) {
            if (inUse.isNotEmpty()) NuvioRoundButton(Icons.Default.Close, stringResource(R.string.livetv_guide_filter_clear), {
                filterFocus.requestFocus() // This button goes away
                onClearFilters()
            }, named = true)
            LibraryFilterButton(filters.narrowing, inUse.size, Modifier.focusRequester(filterFocus), onClearFilters)
            filters.sort?.let { LibrarySortButton(it) }
        }
        val lists = saved && state.listManagement != null && state.isSourceAvailable
        val cloud = mode == LibraryViewMode.Cloud
        // Downloads alone needs no menu.
        if (!lists && !cloud) NuvioActionButton(stringResource(R.string.iptv_od_downloads), onDownloads)
        else LibraryMoreButton { close ->
            if (lists) {
                val free = !state.pendingOperation && !state.isSyncing
                NuvioMenuRow(stringResource(R.string.library_manage_lists), { close(); onManageLists() }, enabled = free)
                NuvioMenuRow(stringResource(if (state.isSyncing) R.string.library_syncing_btn else R.string.library_sync_btn), { close(); onSync() }, enabled = free)
            }
            if (cloud) {
                val busy = state.cloudLibrary.isRefreshing
                NuvioMenuRow(stringResource(if (busy) R.string.library_syncing_btn else R.string.cloud_library_refresh), { close(); onRefreshCloud() }, enabled = !busy)
            }
            NuvioMenuRow(stringResource(R.string.iptv_od_downloads), { close(); onDownloads() })
        }
    }
}

/** The page's title, and the menu it opens: every saved list, then Cloud and Servers. */
@Composable
private fun LibraryTitle(
    state: LibraryUiState,
    modes: List<LibraryViewMode>,
    mode: LibraryViewMode,
    focusRequester: FocusRequester,
    modifier: Modifier,
    onPick: (LibraryPlace) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val places = state.listTabs.map { NuvioChoice(LibraryPlace(LibraryViewMode.Saved, it.key), it.localizedTitle()) }
        .ifEmpty { listOf(NuvioChoice(LibraryPlace(LibraryViewMode.Saved), stringResource(R.string.library_source_saved))) } +
        modes.filter { it != LibraryViewMode.Saved }.map { NuvioChoice(LibraryPlace(it), it.label()) }
    val here = places.firstOrNull { it.value.mode == mode && (it.value.listKey == null || it.value.listKey == state.selectedListKey) } ?: places.first()
    Box(modifier) {
        MenuButton({ open = true }) { place, press ->
            NuvioTabSurface(
                selected = false, onClick = press, modifier = place.focusRequester(focusRequester),
                contentPadding = PaddingValues(horizontal = LibraryTitleRoom), restColor = Color.Transparent
            ) {
                Text(here.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.padding(start = NuvioTheme.spacing.xs))
            }
        }
        if (open) NuvioChoiceMenu(
            title = stringResource(R.string.library_title), choices = places, selected = here.value,
            onPick = { open = false; onPick(it) }, onDismiss = { open = false }
        )
    }
}

/** Type, Genre, Year and Watched in one menu. Each opens its choices in the same menu; Back goes back to the four. */
@Composable
private fun LibraryFilterButton(filters: List<LibraryFilter>, inUse: Int, modifier: Modifier, onClear: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = stringResource(R.string.usenet_filters)
    Box {
        MenuButton({ open = true }) { place, press ->
            NuvioActionButton(if (inUse > 0) "$name ($inUse)" else name, press, modifier.then(place), selected = inUse > 0)
        }
        // The button says what the menu is; the title is for the filter whose choices are shown.
        var shown by remember(open) { mutableStateOf<String?>(null) }
        val filter = filters.firstOrNull { it.key == shown }
        if (open) NuvioMenuDialog(filter?.title.orEmpty(), { open = false }) {
            var last by remember { mutableStateOf<String?>(null) } // Back lands on the filter it came from
            val first = remember(shown) { FocusRequester() }
            LaunchedEffect(shown) { repeat(FOCUS_TRIES) { if (first.requestFocusAfterFrames()) return@LaunchedEffect } }
            if (filter == null) {
                filters.forEachIndexed { i, each ->
                    val start = if (last == null) i == 0 else each.key == last
                    NuvioMenuRow(each.title, { last = each.key; shown = each.key }, if (start) Modifier.focusRequester(first) else Modifier, value = each.value)
                }
                if (inUse > 0) NuvioMenuRow(stringResource(R.string.livetv_guide_filter_clear), { open = false; onClear() })
            } else {
                BackHandler { shown = null }
                val start = filter.options.indexOfFirst { it.value == filter.selected }.coerceAtLeast(0)
                filter.options.forEachIndexed { i, option ->
                    val on = option.value == filter.selected
                    NuvioMenuRow(
                        option.label, { open = false; filter.onSelect(option.value) },
                        (if (i == start) Modifier.focusRequester(first) else Modifier).semantics { selected = on }, value = "✓".takeIf { on }
                    )
                }
            }
        }
    }
}

@Composable
private fun LibrarySortButton(sort: LibraryFilter) {
    var open by remember { mutableStateOf(false) }
    Box {
        MenuButton({ open = true }) { place, press -> NuvioActionButton(sort.title, press, place) }
        if (open) NuvioChoiceMenu(
            title = "", choices = sort.options.map { NuvioChoice(it.value, it.label) }, selected = sort.selected,
            onPick = { open = false; sort.onSelect(it) }, onDismiss = { open = false }
        )
    }
}

@Composable
private fun LibraryMoreButton(rows: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = stringResource(R.string.cd_more_actions)
    Box {
        MenuButton({ open = true }) { place, press -> NuvioRoundButton(Icons.Default.MoreHoriz, name, press, place) }
        if (open) NuvioMenuDialog(name, { open = false }) { rows { open = false } }
    }
}

private const val FOCUS_TRIES = 20
