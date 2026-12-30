package com.nuvio.tv.ui.screens.search

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

/**
 * What was searched for lately, as small buttons that wrap under the tabs, Clear History last. Holding one offers to
 * remove just that search.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecentSearchesSection(
    recentSearches: List<String>,
    onSearchSelected: (String) -> Unit,
    onClearHistory: () -> Unit,
    onRemoveSearch: (String) -> Unit,
    onSectionFocusChanged: (Boolean) -> Unit,
    emptyHistoryFocusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    var held by remember { mutableStateOf<String?>(null) }
    // The search that takes the highlight once the removed one is gone.
    var afterRemoval by remember { mutableStateOf<String?>(null) }
    val afterRemovalFocus = remember { FocusRequester() }
    LaunchedEffect(recentSearches) {
        if (afterRemoval == null) return@LaunchedEffect
        repeat(2) { withFrameNanos { } } // The menu's window closes first
        runCatching { afterRemovalFocus.requestFocus() }
        afterRemoval = null
    }
    val clearAll = {
        runCatching { emptyHistoryFocusRequester.requestFocus() }
        onClearHistory()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { onSectionFocusChanged(it.hasFocus) }
            .focusGroup()
            .padding(top = NuvioTheme.spacing.sm), // A little apart from the tabs, which look alike
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        Text(
            text = stringResource(R.string.search_recent_title),
            style = MaterialTheme.typography.titleMedium,
            color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier.spokenHeading()
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            recentSearches.forEach { search ->
                key(search) {
                    NuvioActionButton(
                        text = search,
                        onClick = { onSearchSelected(search) },
                        modifier = Modifier
                            .widthIn(max = RECENT_SEARCH_WIDTH)
                            .then(if (search == afterRemoval) Modifier.focusRequester(afterRemovalFocus) else Modifier),
                        icon = Icons.Default.History,
                        onLongClick = { held = search }
                    )
                }
            }
            NuvioActionButton(
                text = stringResource(R.string.search_recent_clear),
                onClick = clearAll,
                icon = Icons.Default.Delete
            )
        }
    }

    held?.let { search ->
        NuvioMenuDialog(title = search, onDismiss = { held = null }) {
            NuvioMenuRow(
                label = stringResource(R.string.cw_action_remove),
                onClick = {
                    val index = recentSearches.indexOf(search)
                    held = null
                    afterRemoval = recentSearches.getOrNull(index + 1) ?: recentSearches.getOrNull(index - 1)
                    if (afterRemoval == null) runCatching { emptyHistoryFocusRequester.requestFocus() }
                    onRemoveSearch(search)
                }
            )
            NuvioMenuRow(
                label = stringResource(R.string.search_recent_clear),
                onClick = {
                    held = null
                    clearAll()
                }
            )
        }
    }
}

/** A long search is cut short here, so it doesn't take a line to itself. */
private val RECENT_SEARCH_WIDTH = 280.dp
