package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.ScoutTitle
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.scout.ScoutPosterRateLine
import com.nuvio.tv.ui.screens.scout.ScoutAddToMixLine

/** A Home poster's long-hold menu, in the launcher's menu look ([NuvioMenuDialog]). */
@Composable
internal fun HomePosterOptionsDialog(
    title: String,
    isInLibrary: Boolean,
    isLibraryPending: Boolean,
    isWatched: Boolean,
    isWatchedPending: Boolean,
    onDismiss: () -> Unit,
    onDetails: () -> Unit,
    downloadLabel: Int,
    onDownload: (() -> Unit)?,
    onToggleLibrary: () -> Unit,
    onManageLists: () -> Unit,
    onToggleWatched: () -> Unit,
    /** Live TV fork: On Demand cards can be taken off Home (or off Continue Watching). */
    onRemoveFromHome: (() -> Unit)? = null,
    removeLabel: Int = R.string.livetv_home_remove_home,
    /** The title for Scout's rating row and Add to a Mix; null for one Scout can't know. */
    scoutItem: MetaPreview? = null,
    scoutAddonBaseUrl: String? = null
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    NuvioMenuDialog(title = title, onDismiss = onDismiss) {
        NuvioMenuRow(stringResource(R.string.cw_action_go_to_details), onClick = onDetails, modifier = Modifier.focusRequester(first))
        onRemoveFromHome?.let { NuvioMenuRow(stringResource(removeLabel), onClick = it) }
        onDownload?.let { NuvioMenuRow(stringResource(downloadLabel), onClick = it) }
        NuvioMenuRow(
            stringResource(if (isInLibrary) R.string.hero_remove_from_library else R.string.hero_add_to_library),
            enabled = !isLibraryPending,
            onClick = onToggleLibrary
        )
        NuvioMenuRow(stringResource(R.string.library_manage_lists), onClick = onManageLists)
        NuvioMenuRow(
            stringResource(if (isWatched) R.string.hero_mark_unwatched else R.string.hero_mark_watched),
            enabled = !isWatchedPending,
            onClick = onToggleWatched
        )
        scoutItem?.let {
            ScoutAddToMixLine(it, onDone = onDismiss)
            ScoutPosterRateLine(ScoutTitle(it.id, it.apiType, it.name, it.poster), addonBaseUrl = scoutAddonBaseUrl, onDone = onDismiss)
        }
    }
}
