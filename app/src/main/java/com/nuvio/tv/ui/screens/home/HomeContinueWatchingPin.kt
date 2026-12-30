package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.data.local.ContinueWatchingPinStore
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.livetv.ondemand.VodContinueTwins
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** What Home's Continue Watching cards and their hold menu know about the pinned title. */
internal class ContinueWatchingPin(val contentId: String?, val toggle: (ContinueWatchingItem) -> Unit)

/** Null outside Home, where nothing can be pinned (the Calendar draws the same card). */
internal val LocalContinueWatchingPin = compositionLocalOf<ContinueWatchingPin?> { null }

@Composable
internal fun rememberContinueWatchingPin(viewModel: HomeViewModel): ContinueWatchingPin {
    val flow = remember(viewModel) { viewModel.pinnedContinueWatching() }
    val pinned by flow.collectAsStateWithLifecycle(initialValue = null)
    return remember(viewModel, pinned) { ContinueWatchingPin(pinned, viewModel::toggleContinueWatchingPin) }
}

/** [item] is the pinned title, also through its hidden twin (a provider's copy of the same film). */
internal fun isPinned(item: ContinueWatchingItem, pinnedId: String?): Boolean =
    pinnedId != null && (item.contentId() == pinnedId || pinnedId in VodContinueTwins.twinsOf(item.contentId()))

internal fun HomeViewModel.pinnedContinueWatching(): Flow<String?> =
    runCatching { ContinueWatchingPinStore.get(appContext).pinned.catch { emit(null) } }.getOrElse { flowOf(null) }

internal suspend fun HomeViewModel.pinnedContinueWatchingId(): String? = pinnedContinueWatching().first()

internal fun HomeViewModel.toggleContinueWatchingPin(item: ContinueWatchingItem) {
    viewModelScope.launch {
        val pinned = pinnedContinueWatchingId()
        runCatching { ContinueWatchingPinStore.get(appContext).pin(if (isPinned(item, pinned)) null else item.contentId()) }
    }
}

/** A title that is taken out of the row, or a film that is finished, gives up its place. */
internal fun HomeViewModel.unpinContinueWatching(contentId: String) {
    val ids = listOf(contentId) + VodContinueTwins.twinsOf(contentId)
    viewModelScope.launch { runCatching { ContinueWatchingPinStore.get(appContext).unpin(ids) } }
}

/** The pinned film was watched to its end the last time it played. A show keeps its pin: a new episode may come. */
internal fun pinnedFilmFinished(items: List<WatchProgress>, pinnedId: String?): Boolean {
    if (pinnedId == null) return false
    val last = items.filter { it.contentId == pinnedId }.maxByOrNull { it.lastWatched } ?: return false
    return !isSeriesTypeCW(last.contentType) && last.isCompleted()
}

/** Newest first, with the pinned title ahead of all, so a limit on the list never drops it. */
internal fun pinnedThenNewest(pinnedId: String?): Comparator<WatchProgress> =
    compareByDescending<WatchProgress> { pinnedId != null && it.contentId == pinnedId }.thenByDescending { it.lastWatched }

/** Puts the pinned title first, out of Upcoming too. Hands back the same lists while nothing changed. */
internal class ContinueWatchingPinOverlay {
    private var main: List<ContinueWatchingItem>? = null
    private var upcoming: List<ContinueWatchingItem>? = null
    private var pinned: String? = null
    private var placed: Pair<List<ContinueWatchingItem>, List<ContinueWatchingItem>>? = null

    fun apply(state: HomeUiState, pinnedId: String?): HomeUiState {
        if (state.continueWatchingItems !== main || state.upcomingItems !== upcoming || pinnedId != pinned) {
            main = state.continueWatchingItems
            upcoming = state.upcomingItems
            pinned = pinnedId
            placed = place(state.continueWatchingItems, state.upcomingItems, pinnedId)
        }
        val rows = placed ?: return state
        return state.copy(continueWatchingItems = rows.first, upcomingItems = rows.second)
    }

    private fun place(
        main: List<ContinueWatchingItem>, upcoming: List<ContinueWatchingItem>, pinnedId: String?
    ): Pair<List<ContinueWatchingItem>, List<ContinueWatchingItem>>? {
        val item = main.firstOrNull { isPinned(it, pinnedId) } ?: upcoming.firstOrNull { isPinned(it, pinnedId) } ?: return null
        if (main.firstOrNull() === item) return null
        return (listOf(item) + main.filter { it !== item }) to upcoming.filter { it !== item }
    }
}

/** The pin on the pinned card, in the look of the shuffle badge. */
@Composable
internal fun ContinueWatchingPinBadge(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Filled.PushPin,
        contentDescription = stringResource(R.string.cw_pinned),
        tint = Color.White, // theme-check: ok: over any picture, like the shuffle badge
        modifier = modifier.padding(8.dp).background(Color.Black.copy(alpha = 0.8f), CircleShape).padding(6.dp).size(18.dp) // theme-check: ok: as above
    )
}
