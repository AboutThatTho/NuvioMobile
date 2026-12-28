package com.nuvio.tv.ui.screens.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.nuvio.tv.core.player.LowQualityGroups
import com.nuvio.tv.core.player.StreamListChoice
import com.nuvio.tv.core.player.StreamListFilter
import com.nuvio.tv.core.player.StreamListOrder
import com.nuvio.tv.data.local.StreamListSort
import com.nuvio.tv.data.local.setStreamListSort
import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.screens.stream.StreamListControls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The order and filters of the player's Sources panel: the same as the source list's (StreamScreenFilter.kt). */
internal class PlayerSourceListView {
    val filter = StreamListFilter()
    @Volatile var choice = StreamListChoice()
    @Volatile var rules: DebridStreamPreferences? = null
    @Volatile var lowQuality = LowQualityGroups.PUSH_DOWN
    @Volatile var order: StreamListOrder? = null
    var orderJob: Job? = null
}

/** The panel is about to load: the saved order, and no filters left over from another title or episode ([fresh]). */
internal suspend fun PlayerRuntimeController.prepareSourceList(fresh: Boolean) {
    val settings = playerSettingsDataStore.playerSettings.first()
    sourceList.rules = settings.streamQualityRules
    sourceList.lowQuality = settings.streamLowQualityGroups
    if (fresh) sourceList.order = null
    val before = if (fresh) StreamListChoice() else sourceList.choice
    sourceList.choice = before.copy(sort = settings.streamListSort)
    _uiState.update { it.copy(sourceListChoice = sourceList.choice) }
}

/** The sources of one view (All, or one add-on) in the chosen order, before the filters. */
internal fun PlayerRuntimeController.orderedSources(all: List<Stream>, addonName: String?): List<Stream> {
    val chosen = all.filterByAddon(addonName)
    if (sourceList.choice.sort != StreamListSort.BEST_QUALITY_FIRST || all.isEmpty()) return chosen
    val order = sourceList.order
    if (order == null || !order.covers(all)) scheduleSourceOrder(all)
    return order?.takeIf { it.covers(chosen) }?.apply(chosen) ?: chosen
}

internal fun PlayerRuntimeController.viewSources(all: List<Stream>, addonName: String?): List<Stream> =
    sourceList.filter.apply(orderedSources(all, addonName), sourceList.choice)

private fun PlayerRuntimeController.scheduleSourceOrder(all: List<Stream>) = synchronized(sourceList) {
    sourceList.orderJob?.cancel()
    sourceList.orderJob = scope.launch(Dispatchers.Default) {
        delay(150) // Sources arrive in bursts: ranked once they settle
        val order = StreamListOrder.of(all, sourceList.rules, sourceList.lowQuality) { it.sourceBadgeMergeKey() }
        ensureActive()
        sourceList.order = order
        if (order.covers(_uiState.value.sourceAllStreams)) showSourceView()
    }
}

/** The list again, after its order or filters changed. */
private fun PlayerRuntimeController.showSourceView() = _uiState.update { state ->
    val full = viewSources(state.sourceAllStreams, state.sourceSelectedAddonFilter)
    sourceFilterFullList = full
    val end = state.sourceFilteredStreams.size.coerceAtLeast(SOURCE_FILTER_PAGE_SIZE).coerceAtMost(full.size)
    state.copy(sourceListChoice = sourceList.choice, sourceFilteredStreams = if (end >= full.size) full else full.subList(0, end))
}

internal fun PlayerRuntimeController.chooseSourceList(choice: StreamListChoice) {
    if (choice.sort != sourceList.choice.sort) scope.launch { playerSettingsDataStore.setStreamListSort(choice.sort) }
    sourceList.choice = choice
    showSourceView()
}

/** The panel's Filter & Sort button. */
@Composable
internal fun rememberSourceControls(uiState: PlayerUiState, controller: PlayerRuntimeController, onChosen: () -> Unit): StreamListControls {
    val all = uiState.sourceAllStreams
    val addon = uiState.sourceSelectedAddonFilter
    return remember(uiState.sourceListChoice, all, addon, controller) {
        StreamListControls(uiState.sourceListChoice, all to addon, { controller.chooseSourceList(it); onChosen() }) { choice, words ->
            controller.sourceList.filter.tally(controller.orderedSources(all, addon), choice, words)
        }
    }
}
