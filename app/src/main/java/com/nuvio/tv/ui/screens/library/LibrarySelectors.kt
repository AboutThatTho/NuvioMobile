package com.nuvio.tv.ui.screens.library

import androidx.compose.material.icons.filled.Refresh
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.NuvioRowCard
import com.nuvio.tv.ui.components.skinNavContent
import com.nuvio.tv.ui.components.skinNavFill
import com.nuvio.tv.ui.components.skinShape
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioChoiceMenu
import com.nuvio.tv.ui.components.NuvioChoice
import com.nuvio.tv.ui.components.MenuButton
import com.nuvio.tv.mobile.mobileTap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.domain.model.LibraryListTab
import com.nuvio.tv.domain.model.LibrarySourceMode
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import kotlinx.coroutines.delay
import com.nuvio.tv.ui.components.skinControlRing
import com.nuvio.tv.domain.model.localizedTitle
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.localizedGenreLabel
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun LibraryViewModeRow(
    modes: List<LibraryViewMode>,
    selectedMode: LibraryViewMode,
    primaryFocusRequester: FocusRequester,
    onSelected: (LibraryViewMode) -> Unit,
    /** Optional action pinned to the right of the tabs (used for the cloud refresh button). */
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    com.nuvio.tv.ui.components.TabLine { Row( // Fork: Up lands on the tab you are on
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            modes.forEach { mode ->
                val selected = mode == selectedMode
                NuvioTab(
                    text = mode.label(),
                    selected = selected,
                    onClick = { onSelected(mode) },
                    modifier = if (selected) Modifier.focusRequester(primaryFocusRequester) else Modifier
                )
            }
        }
        trailing?.invoke()
    } }
}

/** Asks the cloud accounts again. An upright phone has room for its icon only, beside the tabs and Downloads. */
@Composable
internal fun CloudRefreshButton(refreshing: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (refreshing) R.string.library_syncing_btn else R.string.cloud_library_refresh)
    if (rememberIsMobileView()) {
        NuvioRoundButton(Icons.Default.Refresh, label, onClick, enabled = !refreshing)
    } else NuvioTab(text = label, selected = false, onClick = onClick, enabled = !refreshing)
}

@Composable
internal fun LibraryViewMode.label(): String = stringResource(
    when (this) {
        LibraryViewMode.Saved -> R.string.library_source_saved
        LibraryViewMode.Cloud -> R.string.library_source_cloud
        LibraryViewMode.Servers -> R.string.library_source_servers
    }
)

/** One thing to choose about the saved titles: its choices and the one in use. [isOn]: it leaves titles out. */
internal class LibraryFilter(
    val key: String,
    val title: String,
    val value: String,
    val selected: String?,
    val options: List<LibraryOption>,
    val isOn: Boolean = false,
    val onSelect: (String) -> Unit
)

/** Everything to choose about the saved titles; [narrowing] is Type, Genre, Year and Watched, without the ones that have no choices. */
internal class LibraryFilters(val list: LibraryFilter, val sort: LibraryFilter?, val narrowing: List<LibraryFilter>)

/** Library's filters and sort orders from the page's [state], in words. */
@Composable
internal fun libraryFilters(
    state: LibraryUiState,
    onSelectList: (String) -> Unit,
    onSelectType: (LibraryTypeTab) -> Unit,
    onSelectSort: (LibrarySortOption) -> Unit,
    onSelectGenre: (String?) -> Unit,
    onSelectYear: (String?) -> Unit,
    onSelectWatchedFilter: (LibraryWatchedFilter) -> Unit
): LibraryFilters {
    val all = LibraryOption(stringResource(R.string.library_type_all), "__all__")
    val type = state.selectedTypeTab
    val watched = state.selectedWatchedFilter
    return LibraryFilters(
        list = LibraryFilter(
            "list", stringResource(R.string.library_filter_list),
            state.listTabs.firstOrNull { it.key == state.selectedListKey }?.localizedTitle() ?: stringResource(R.string.action_select),
            state.selectedListKey, state.listTabs.map { LibraryOption(it.localizedTitle(), it.key) }, onSelect = onSelectList
        ),
        sort = if (state.availableSortOptions.isEmpty()) null else LibraryFilter(
            "sort", stringResource(R.string.library_filter_sort), stringResource(state.selectedSortOption.labelResId), state.selectedSortOption.key,
            state.availableSortOptions.map { LibraryOption(stringResource(it.labelResId), it.key) }
        ) { key -> state.availableSortOptions.firstOrNull { it.key == key }?.let(onSelectSort) },
        narrowing = listOfNotNull(
            LibraryFilter(
                "type", stringResource(R.string.library_filter_type), type?.let { localizedTypeLabel(it.key) } ?: all.label, type?.key,
                state.availableTypeTabs.map {
                    val label = if (it.key == LibraryTypeTab.ALL_KEY) it.label else {
                        val countPart = it.label.substringAfterLast("(", "").removeSuffix(")")
                        val localizedName = localizedTypeLabel(it.key)
                        if (countPart.isNotBlank()) "$localizedName ($countPart)" else localizedName
                    }
                    LibraryOption(label, it.key)
                },
                isOn = type != null && type.key != LibraryTypeTab.ALL_KEY
            ) { key -> state.availableTypeTabs.firstOrNull { it.key == key }?.let(onSelectType) },
            if (state.availableGenres.isEmpty()) null else LibraryFilter(
                "genre", stringResource(R.string.library_filter_genre), state.selectedGenre?.let { localizedGenreLabel(it) } ?: all.label, state.selectedGenre ?: all.value,
                listOf(all) + state.availableGenres.map { LibraryOption("${localizedGenreLabel(it.label)} (${it.count})", it.key) },
                isOn = state.selectedGenre != null
            ) { key -> onSelectGenre(key.takeIf { it != all.value }) },
            if (state.availableYears.isEmpty()) null else LibraryFilter(
                "year", stringResource(R.string.library_filter_year), state.selectedYear ?: all.label, state.selectedYear ?: all.value,
                listOf(all) + state.availableYears.map { LibraryOption("${it.label} (${it.count})", it.key) },
                isOn = state.selectedYear != null
            ) { key -> onSelectYear(key.takeIf { it != all.value }) },
            LibraryFilter(
                "watched", stringResource(R.string.library_filter_watched), stringResource(watched.labelResId), watched.key,
                LibraryWatchedFilter.entries.map { LibraryOption(stringResource(it.labelResId), it.key) },
                isOn = watched != LibraryWatchedFilter.ALL
            ) { key -> LibraryWatchedFilter.entries.firstOrNull { it.key == key }?.let(onSelectWatchedFilter) }
        )
    )
}

/** The filters on a phone or tablet: two lines of boxes, each with its drop-down. A TV has [LibraryTopLine]. */
@Composable
internal fun LibrarySelectorsRow(
    filters: LibraryFilters,
    primaryFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    expandedPicker: String?,
    onExpandedChange: (String, Boolean) -> Unit
) {
    val (type, rest) = filters.narrowing.partition { it.key == "type" }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        listOf(listOf(filters.list) + type + listOfNotNull(filters.sort), rest).forEachIndexed { line, boxes ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                boxes.forEach { filter ->
                    LibraryDropdownPicker(
                        modifier = Modifier.weight(1f).then(if (filter.key == "list") Modifier.focusRequester(primaryFocusRequester) else Modifier),
                        upFocusRequester = upFocusRequester.takeIf { line == 0 },
                        title = filter.title,
                        value = filter.value,
                        selectedValue = filter.selected,
                        expanded = expandedPicker == filter.key,
                        options = filter.options,
                        onExpandedChange = { onExpandedChange(filter.key, it) },
                        onSelect = { filter.onSelect(it.value) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun LibraryDropdownPicker(
    modifier: Modifier = Modifier,
    upFocusRequester: FocusRequester? = null,
    title: String,
    value: String,
    selectedValue: String?,
    expanded: Boolean,
    options: List<LibraryOption>,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (LibraryOption) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        MenuButton({ onExpandedChange(true) }, field = true) { place, open -> NuvioRowCard(
            onClick = open,
            modifier = place
                .fillMaxWidth()
                .then(
                    if (upFocusRequester != null) {
                        Modifier.focusProperties { up = upFocusRequester }
                    } else {
                        Modifier
                    }
                )
                .onFocusChanged { isFocused = it.isFocused },
            edge = BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = NuvioTheme.colors.TextTertiary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleMedium,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f) // The arrow keeps its size beside a long one
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) stringResource(R.string.cd_collapse, title) else stringResource(R.string.cd_expand, title),
                        tint = if (isFocused) NuvioTheme.colors.FocusRing else NuvioTheme.colors.TextSecondary
                    )
                }
            }
        } }

        if (expanded) NuvioChoiceMenu(
            title = title,
            choices = options.map { NuvioChoice(it, it.label) },
            selected = options.firstOrNull { it.value == selectedValue },
            onPick = onSelect,
            onDismiss = { onExpandedChange(false) }
        )
    }
}

internal data class LibraryOption(
    val label: String,
    val value: String
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun LibraryActionsRow(
    pending: Boolean,
    isSyncing: Boolean,
    showManageLists: Boolean,
    onManageLists: () -> Unit,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        if (showManageLists) {
            NuvioActionButton(
                text = stringResource(R.string.library_manage_lists),
                onClick = onManageLists,
                enabled = !pending && !isSyncing
            )
        }
        NuvioActionButton(
            text = if (isSyncing) stringResource(R.string.library_syncing_btn) else stringResource(R.string.library_sync_btn),
            onClick = onRefresh,
            enabled = !pending && !isSyncing
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ConfirmDeleteDialog(
    pending: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    NuvioDialog(
        onDismiss = onCancel,
        title = stringResource(R.string.library_delete_title),
        subtitle = stringResource(R.string.library_delete_subtitle),
        width = 420.dp
    ) {
        NuvioActionButton(
            text = stringResource(R.string.library_list_delete),
            onClick = onConfirm,
            enabled = !pending,
            modifier = Modifier.fillMaxWidth(),
            danger = true
        )
    }
}
