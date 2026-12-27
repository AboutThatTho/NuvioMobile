package com.nuvio.tv.ui.screens.detail

import androidx.annotation.StringRes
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
    val own = NuvioChoice(OWN_ORDER, stringResource(R.string.playback_order_original), stringResource(R.string.playback_order_original_note))
    val shuffle = NuvioChoice(SHUFFLE, stringResource(R.string.random_episode_title), stringResource(R.string.playback_order_shuffle_note))
    val inUse = if (shuffling) SHUFFLE else playbackOrders.chosenId ?: OWN_ORDER
    NuvioChoiceMenu(
        title = stringResource(R.string.playback_order_title),
        choices = listOf(own) + orderChoices(playbackOrders.orders) + shuffle,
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

/**
 * Each order by its kind, with a line on what that means. The names on TMDB are its users' own, of any
 * length, so one only shows under the orders of a kind the show has several of, to tell them apart.
 */
@Composable
private fun orderChoices(orders: List<EpisodeOrder>): List<NuvioChoice<String>> {
    val kinds = orders.map { EpisodeOrderKind.of(it.type) }
    return orders.mapIndexed { i, order ->
        val kind = kinds[i]
        val label = stringResource(kind.label)
        val nth = kinds.take(i + 1).count { it == kind }
        val name = order.name.takeIf { kinds.count { other -> other == kind } > 1 && it.isNotBlank() }
        NuvioChoice(order.id, if (nth > 1) "$label ($nth)" else label, name ?: stringResource(kind.note))
    }
}

/** TMDB's kinds of episode order, by its own number for them. */
private enum class EpisodeOrderKind(val type: Int, @param:StringRes val label: Int, @param:StringRes val note: Int) {
    AIR_DATE(1, R.string.playback_order_air_date, R.string.playback_order_air_date_note),
    ABSOLUTE(2, R.string.playback_order_absolute, R.string.playback_order_absolute_note),
    DVD(3, R.string.playback_order_dvd, R.string.playback_order_dvd_note),
    DIGITAL(4, R.string.playback_order_digital, R.string.playback_order_digital_note),
    STORY(5, R.string.playback_order_story, R.string.playback_order_story_note),
    PRODUCTION(6, R.string.playback_order_production, R.string.playback_order_production_note),
    TV(7, R.string.playback_order_tv, R.string.playback_order_tv_note);

    companion object {
        fun of(type: Int?) = entries.firstOrNull { it.type == type } ?: TV
    }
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
