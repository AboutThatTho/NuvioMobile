package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Tells [onRowsShown] the first and last catalog on screen once a finger scroll settles (a finger moves no highlight; with a remote it stays quiet). */
@Composable
internal fun ReportRowsShown(
    /** The keys of the list items on screen, top to bottom. */
    visibleKeys: () -> List<Any>,
    /** The catalog id behind each list item's key. */
    catalogIds: Map<String, String>,
    onRowsShown: (first: String, last: String) -> Unit
) {
    if (LocalInputModeManager.current.inputMode != InputMode.Touch) return
    val latestKeys by rememberUpdatedState(visibleKeys)
    val latestIds by rememberUpdatedState(catalogIds)
    val latestReport by rememberUpdatedState(onRowsShown)
    LaunchedEffect(Unit) {
        snapshotFlow {
            val shown = latestKeys().mapNotNull { latestIds[it] }
            if (shown.isEmpty()) null else shown.first() to shown.last()
        }.collectLatest { shown ->
            if (shown == null) return@collectLatest
            delay(240)
            latestReport(shown.first, shown.second)
        }
    }
}
