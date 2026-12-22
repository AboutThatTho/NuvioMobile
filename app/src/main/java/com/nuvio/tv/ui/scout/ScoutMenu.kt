package com.nuvio.tv.ui.scout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import com.nuvio.tv.data.local.ScoutStore
import com.nuvio.tv.domain.model.ScoutFeature
import com.nuvio.tv.domain.model.scoutMenuShown
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** True while Scout is in the side menu for the profile in use. */
@Composable
fun rememberScoutInMenu(store: ScoutStore): Boolean {
    val shown = remember(store) {
        store.profile.map { scoutMenuShown(ScoutFeature.available, it.settings) }.distinctUntilChanged()
    }
    return shown.collectAsState(initial = ScoutFeature.available).value
}
