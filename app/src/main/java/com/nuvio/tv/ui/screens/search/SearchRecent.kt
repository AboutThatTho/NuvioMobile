package com.nuvio.tv.ui.screens.search

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.mobile.mobileDp
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.NuvioButtonSurface
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

/**
 * What was searched for lately, as plain lines under the search box with Clear History last. Only the highlighted line is
 * a bar, with an X beside it that removes that search; for a finger every line has its X.
 */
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
    // The search that takes the highlight once the removed one is gone.
    var afterRemoval by remember { mutableStateOf<String?>(null) }
    val afterRemovalFocus = remember { FocusRequester() }
    LaunchedEffect(recentSearches) {
        if (afterRemoval == null) return@LaunchedEffect
        withFrameNanos { }
        runCatching { afterRemovalFocus.requestFocus() }
        afterRemoval = null
    }
    val touch = rememberIsPhoneDevice()
    val tall = mobileDp(RECENT_LINE, NuvioTheme.spacing.xxxl)
    val line = Modifier.height(tall)
    // The lines' text starts at the page's edge, so their bar starts before it.
    val edge = mobileDp(SEARCH_EDGE, NuvioTheme.spacing.lg)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = edge - RECENT_SIDE, end = edge)
            .onFocusChanged { onSectionFocusChanged(it.hasFocus) }
            .focusGroup()
    ) {
        Text(
            text = stringResource(R.string.search_recent_title),
            style = MaterialTheme.typography.titleMedium,
            color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier.padding(start = RECENT_SIDE, top = NuvioTheme.spacing.sm, bottom = NuvioTheme.spacing.sm).spokenHeading()
        )
        recentSearches.forEachIndexed { index, search ->
            key(search) {
                var lit by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.widthIn(max = RECENT_WIDTH).onFocusChanged { lit = it.hasFocus },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NuvioButtonSurface(
                        onClick = { onSearchSelected(search) },
                        modifier = line.weight(1f)
                            .then(if (search == afterRemoval) Modifier.focusRequester(afterRemovalFocus) else Modifier),
                        lift = false,
                        bare = true,
                        contentPadding = PaddingValues(horizontal = RECENT_SIDE)
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(RECENT_ICON))
                        Text(
                            text = search,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = NuvioTheme.spacing.md)
                        )
                    }
                    Box(Modifier.padding(start = NuvioTheme.spacing.sm).size(tall)) {
                        if (lit || touch) NuvioButtonSurface(
                            onClick = {
                                afterRemoval = recentSearches.getOrNull(index + 1) ?: recentSearches.getOrNull(index - 1)
                                if (afterRemoval == null && !touch) runCatching { emptyHistoryFocusRequester.requestFocus() }
                                onRemoveSearch(search)
                            },
                            modifier = Modifier.size(tall),
                            lift = false,
                            bare = true,
                            contentPadding = PaddingValues(horizontal = (tall - RECENT_ICON) / 2)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = stringResource(R.string.cd_remove_recent_search, search),
                                modifier = Modifier.size(RECENT_ICON)
                            )
                        }
                    }
                }
            }
        }
        NuvioButtonSurface(
            onClick = {
                if (!touch) runCatching { emptyHistoryFocusRequester.requestFocus() } // A finger would get the keyboard
                onClearHistory()
            },
            modifier = line,
            lift = false,
            bare = true,
            contentPadding = PaddingValues(horizontal = RECENT_SIDE)
        ) {
            Text(stringResource(R.string.search_recent_clear), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
    }
}

private val RECENT_WIDTH = 560.dp
private val RECENT_LINE = 40.dp
private val RECENT_SIDE = 14.dp
private val RECENT_ICON = 18.dp
