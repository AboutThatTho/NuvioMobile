package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.EpisodeOrder
import com.nuvio.tv.domain.model.EpisodeOrders
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.NextToWatch
import com.nuvio.tv.domain.model.isSeriesLikeType
import com.nuvio.tv.domain.model.listSeason
import com.nuvio.tv.ui.components.NuvioChoice
import com.nuvio.tv.ui.components.NuvioChoiceMenu
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The orders a show can be watched in besides its own, and the one in use (null: its own). None: the page keeps its plain Shuffle button. */
@Immutable
data class PlaybackOrders(val orders: List<EpisodeOrder> = emptyList(), val chosenId: String? = null)

/** What the Playback Order button opens: the show's own order, the others, and Shuffle, with the one in use ticked. */
@Composable
internal fun PlaybackOrderMenu(
    playbackOrders: PlaybackOrders,
    shuffling: Boolean,
    onOrder: (EpisodeOrder?) -> Unit,
    onShuffle: () -> Unit,
    onDismiss: () -> Unit
) {
    val own = NuvioChoice(OWN_ORDER, stringResource(R.string.playback_order_original))
    val shuffle = NuvioChoice(SHUFFLE, stringResource(R.string.random_episode_title))
    val inUse = if (shuffling) SHUFFLE else playbackOrders.chosenId ?: OWN_ORDER
    NuvioChoiceMenu(
        title = stringResource(R.string.playback_order_title),
        choices = listOf(own) + playbackOrders.orders.map { NuvioChoice(it.id, it.name) } + shuffle,
        selected = inUse,
        onPick = { picked ->
            onDismiss()
            when (picked) {
                inUse -> Unit
                SHUFFLE -> onShuffle()
                else -> onOrder(playbackOrders.orders.firstOrNull { it.id == picked })
            }
        },
        onDismiss = onDismiss
    )
}

private const val OWN_ORDER = ""
private const val SHUFFLE = "shuffle"

/** The season tabs of [meta], in the playback order chosen for it. */
internal fun seasonsOf(meta: Meta): List<Int> = if (meta.apiType.equals("tv", ignoreCase = true)) {
    meta.videos
        .filter { it.season != null || it.episode != null }
        .map { it.listSeason ?: 0 }
        .distinct()
        .sorted()
} else {
    meta.videos
        .mapNotNull { it.listSeason }
        .distinct()
        .sorted()
        .ifEmpty {
            // For "other" type content videos lack season/episode numbers.
            // Treat them as a single virtual season so the episodes UI can display them.
            if (meta.videos.isNotEmpty()) listOf(1) else emptyList()
        }
}

/** Finds the show's other orders once its episodes are known, and re-lists the page whenever another one is chosen. */
internal fun MetaDetailsViewModel.observePlaybackOrders() {
    viewModelScope.launch {
        combine(
            episodeOrderStore.enabled,
            _uiState.map { it.meta }.distinctUntilChanged { old, new -> old?.id == new?.id && old?.episodeNumbers() == new?.episodeNumbers() }
        ) { on, meta -> meta?.takeIf { on && isSeriesLikeType(it.apiType) } }.collectLatest { meta ->
            if (meta == null) return@collectLatest showPlaybackOrders(emptyList())
            showPlaybackOrders(emptyList())
            val orders = episodeOrderService.ordersFor(meta) ?: return@collectLatest
            showPlaybackOrders(orders)
            // New episodes, and corrections on TMDB, since it was chosen.
            val chosen = EpisodeOrders.of(meta.id, meta.imdbId)
            orders.firstOrNull { it.id == chosen?.id }?.takeIf { it.numbers != chosen?.numbers }?.let { episodeOrderStore.choose(meta, it) }
        }
    }
    viewModelScope.launch { EpisodeOrders.active.collect { relistEpisodes() } }
}

private fun Meta.episodeNumbers(): List<Pair<Int?, Int?>> = videos.map { it.season to it.episode }

/** [orders], and the chosen one even when TMDB couldn't be asked, so there is always a way back to the show's own. */
private fun MetaDetailsViewModel.showPlaybackOrders(orders: List<EpisodeOrder>) = _uiState.update { state ->
    val chosen = state.meta?.let { EpisodeOrders.of(it.id, it.imdbId) }
    val offered = if (chosen == null || orders.any { it.id == chosen.id }) orders else listOf(chosen) + orders
    state.copy(playbackOrders = PlaybackOrders(offered, chosen?.id))
}

/** Lists this show's episodes in [order], or in their own when it is null, and stops a shuffle. */
internal fun MetaDetailsViewModel.choosePlaybackOrder(order: EpisodeOrder?) {
    val meta = _uiState.value.meta ?: return
    stopEpisodeShuffle(meta)
    viewModelScope.launch { episodeOrderStore.choose(meta, order) }
}

private suspend fun MetaDetailsViewModel.relistEpisodes() {
    val before = _uiState.value.meta ?: return
    val chosen = EpisodeOrders.of(before.id, before.imdbId)
    val meta = EpisodeOrders.fill(before)
    if (meta == before) {
        if (_uiState.value.playbackOrders.chosenId != chosen?.id) showPlaybackOrders(_uiState.value.playbackOrders.orders)
        return
    }
    lastFocusedEpisodeIdBySeason.clear()
    seasonSelectionMode = SeasonSelectionMode.FOLLOW_PROGRESS
    nextToWatchJob?.cancel()
    val next = computeNextToWatch(meta, _uiState.value.episodeProgressMap, _uiState.value.watchedEpisodes)
    val seasons = seasonsOf(meta)
    val season = next.seasonTab(meta, seasons)
    _uiState.update { state ->
        state.copy(
            meta = EpisodeOrders.fill(state.meta ?: meta), seasons = seasons, selectedSeason = season,
            episodesForSeason = getEpisodesForSeason(meta, season)
        )
    }
    showPlaybackOrders(_uiState.value.playbackOrders.orders)
    updateNextToWatch(next)
}

private fun NextToWatch.seasonTab(meta: Meta, seasons: List<Int>): Int =
    listSeason(meta)?.takeIf { it in seasons } ?: seasons.firstOrNull { it > 0 } ?: seasons.firstOrNull() ?: 1
