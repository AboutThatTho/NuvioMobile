package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.ui.components.pageRowFade
import com.nuvio.tv.ui.util.RtlKeyUtils
import com.nuvio.tv.ui.util.isRtlLayout
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.ExperimentalFoundationApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.EpisodeOptionsOverlayStyle
import com.nuvio.tv.domain.model.listEpisode
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.NuvioTheme

private const val EPISODE_CARD_CONTENT_TYPE = "episode_card"
internal const val EPISODE_SCROLL_REPEAT_THROTTLE_MS = 80L
private const val EPISODE_RESTORE_FALLBACK_MS = 250L
private const val EPISODE_RESTORE_FOCUS_ATTEMPTS = 24
internal const val EPISODE_OVERLAY_PREFETCH_DELAY_MS = 120L
internal const val SEASON_POSTER_ASPECT = 2f / 3f
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun EpisodesRow(
    episodes: List<Video>,
    episodeProgressMap: Map<Pair<Int, Int>, com.nuvio.tv.domain.model.WatchProgress> = emptyMap(),
    episodeRatings: Map<Pair<Int, Int>, Double> = emptyMap(),
    watchedEpisodes: Set<Pair<Int, Int>> = emptySet(),
    rewatchedEpisodes: Set<Pair<Int, Int>> = emptySet(),
    episodeWatchedPendingKeys: Set<String> = emptySet(),
    blurUnwatchedEpisodes: Boolean = false,
    episodeOptionsOverlayStyle: EpisodeOptionsOverlayStyle = EpisodeOptionsOverlayStyle.ARTWORK,
    posterCardCornerRadiusDp: Int = 12,
    onEpisodeClick: (Video) -> Unit,
    canPlayEpisode: (Video) -> Boolean = { true },
    onEpisodeManualPlayClick: (Video) -> Unit = onEpisodeClick,
    onDownload: ((Video) -> Unit)? = null,
    /** One of [episodes] for the queue of films and shows; null when it can't hold it. */
    queuedEpisode: (Video) -> com.nuvio.tv.core.player.QueuedTitle? = { null },
    onEpisodeStartFromBeginningClick: (Video) -> Unit = onEpisodeClick,
    onToggleEpisodeWatched: (Video) -> Unit,
    onMarkEpisodeRewatched: (Video) -> Unit = {},
    onUnmarkEpisodeRewatched: (Video) -> Unit = {},
    showManualPlayOption: Boolean = false,
    onMarkSeasonWatched: (Int) -> Unit = {},
    onMarkSeasonUnwatched: (Int) -> Unit = {},
    isSeasonFullyWatched: Boolean = false,
    selectedSeason: Int = 1,
    onOpenEpisodeComments: (Video) -> Unit = {},
    showOpenEpisodeComments: Boolean = false,
    onMarkPreviousEpisodesWatched: (Video) -> Unit = {},
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    episodeFocusRequesters: MutableMap<String, FocusRequester> = mutableMapOf(),
    restoreEpisodeId: String? = null,
    restoreFocusToken: Int = 0,
    onRestoreFocusHandled: () -> Unit = {},
    onEpisodeFocused: (episodeId: String) -> Unit = {},
    scrollToEpisodeId: String? = null,
    onScrollToEpisodeHandled: () -> Unit = {},
    anchorEpisodeId: String? = null,
    windowResetKey: String? = null,
    ratingMedia: (Video) -> TrackingMediaReference? = { null },
    /**
     * Called when the user moves past the row's start (direction = -1) or end (direction = 1).
     * Return true if a season switch was triggered.
     */
    onSeasonEdgeReached: (direction: Int) -> Boolean = { false },
    /**
     * False while this row is animating out after a season change. Its cards stay focusable so the
     * focused card keeps focus until the new row takes it, but it no longer triggers season switches.
     */
    isInteractive: Boolean = true
) {
    val dedupedEpisodes = remember(episodes) { episodes.distinctBy { it.id } }
    var focusedEpisodeId by remember { mutableStateOf<String?>(null) }
    var optionsEpisode by remember { mutableStateOf<Video?>(null) }
    // Record and the Live TV options for the episode whose menu is open.
    val liveTvLines = com.nuvio.tv.livetv.calendar.rememberEpisodeLiveTv(
        optionsEpisode?.id, optionsEpisode?.season, optionsEpisode?.episode
    )
    val isOverlayOpen = optionsEpisode != null
    val cardMetrics = rememberEpisodeCardMetrics(posterCardCornerRadiusDp)
    val density = LocalDensity.current
    val rowPrefetchStrategy = remember { LazyListPrefetchStrategy(nestedPrefetchItemCount = 2) }
    val initialEpisodeIndex = remember(dedupedEpisodes, restoreEpisodeId, scrollToEpisodeId, anchorEpisodeId) {
        val initialEpisodeId = restoreEpisodeId ?: scrollToEpisodeId ?: anchorEpisodeId
        val targetIndex = dedupedEpisodes.indexOfFirst { it.id == initialEpisodeId }
        if (restoreEpisodeId != null) {
            (targetIndex - 1).coerceAtLeast(0)
        } else {
            targetIndex.coerceAtLeast(0)
        }
    }
    val initialEpisodeScrollOffset = remember(initialEpisodeIndex, restoreEpisodeId, cardMetrics, density) {
        if (restoreEpisodeId != null && dedupedEpisodes.indexOfFirst { it.id == restoreEpisodeId } > 0) {
            with(density) { (cardMetrics.cardWidth / 3f + cardMetrics.itemSpacing * 2f).roundToPx() }
        } else {
            0
        }
    }
    val lazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialEpisodeIndex,
        initialFirstVisibleItemScrollOffset = initialEpisodeScrollOffset,
        prefetchStrategy = rowPrefetchStrategy
    )
    val episodeWindowIds = remember(dedupedEpisodes) { dedupedEpisodes.map { it.id } }
    lazyListState.keepDetailRowWindow(
        itemIds = episodeWindowIds,
        lazyKeyAt = { index -> dedupedEpisodes.getOrNull(index)?.id },
        resetKey = windowResetKey
    )
    val currentOnEpisodeClick by rememberUpdatedState(onEpisodeClick)
    var lastHorizontalKeyRepeatTime by remember { mutableStateOf(0L) }
    val episodeIds = remember(dedupedEpisodes) { dedupedEpisodes.mapTo(mutableSetOf()) { it.id } }
    LaunchedEffect(episodeIds, episodeFocusRequesters, isInteractive) {
        if (isInteractive) {
            episodeFocusRequesters.keys.retainAll(episodeIds)
        }
    }

    LaunchedEffect(restoreFocusToken, restoreEpisodeId, dedupedEpisodes) {
        if (restoreFocusToken <= 0 || restoreEpisodeId.isNullOrBlank()) return@LaunchedEffect
        if (dedupedEpisodes.none { it.id == restoreEpisodeId }) {
            if (dedupedEpisodes.isEmpty()) return@LaunchedEffect
            delay(EPISODE_RESTORE_FALLBACK_MS)
            if (dedupedEpisodes.none { it.id == restoreEpisodeId }) {
                onRestoreFocusHandled()
            }
            return@LaunchedEffect
        }
        val index = dedupedEpisodes.indexOfFirst { it.id == restoreEpisodeId }
        if (index >= 0) {
            val offsetPx = with(density) { (cardMetrics.cardWidth * 2f / 3f - cardMetrics.itemSpacing).roundToPx() }
            lazyListState.scrollToItem(index, scrollOffset = -offsetPx)
        }
        repeat(EPISODE_RESTORE_FOCUS_ATTEMPTS) {
            val requester = episodeFocusRequesters[restoreEpisodeId]
            if (requester != null && requester.requestFocusAfterFrames(frames = 1)) {
                delay(EPISODE_RESTORE_FALLBACK_MS)
                onRestoreFocusHandled()
                return@LaunchedEffect
            }
            withFrameNanos { }
        }
        onRestoreFocusHandled()
    }

    LaunchedEffect(scrollToEpisodeId, dedupedEpisodes) {
        if (scrollToEpisodeId.isNullOrBlank()) return@LaunchedEffect
        val index = dedupedEpisodes.indexOfFirst { it.id == scrollToEpisodeId }
        if (index < 0) return@LaunchedEffect
        val offsetPx = with(density) { (cardMetrics.cardWidth * 2f / 3f - cardMetrics.itemSpacing).roundToPx() }
        lazyListState.scrollToItem(index, scrollOffset = -offsetPx)
        onScrollToEpisodeHandled()
    }

    var anchorPlaced by remember { mutableStateOf(false) }
    LaunchedEffect(dedupedEpisodes) {
        if (anchorPlaced) return@LaunchedEffect
        if (!restoreEpisodeId.isNullOrBlank() || !scrollToEpisodeId.isNullOrBlank()) {
            anchorPlaced = true
            return@LaunchedEffect
        }
        val anchor = anchorEpisodeId ?: run {
            anchorPlaced = true
            return@LaunchedEffect
        }
        val index = dedupedEpisodes.indexOfFirst { it.id == anchor }
        if (index < 0) return@LaunchedEffect
        snapshotFlow { lazyListState.layoutInfo.visibleItemsInfo.map { it.index } }
            .first { it.isNotEmpty() }
        if (index !in lazyListState.layoutInfo.visibleItemsInfo.map { it.index }) {
            lazyListState.scrollToItem(index)
        }
        anchorPlaced = true
    }

    val endKey = RtlKeyUtils.endDpadKey(isRtlLayout())
    LazyRow(
        modifier = Modifier.pageRowFade(lazyListState)
            .fillMaxWidth()
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val isHorizontalKey = native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT ||
                    native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT
                if (
                    isHorizontalKey &&
                    native.action == AndroidKeyEvent.ACTION_DOWN &&
                    native.repeatCount == 0
                ) {
                    val towardEnd = native.keyCode == endKey
                    val edgeEpisodeId = if (towardEnd) {
                        dedupedEpisodes.lastOrNull()?.id
                    } else {
                        dedupedEpisodes.firstOrNull()?.id
                    }
                    if (isInteractive && edgeEpisodeId != null && focusedEpisodeId == edgeEpisodeId) {
                        val direction = if (towardEnd) 1 else -1
                        if (onSeasonEdgeReached(direction)) return@onPreviewKeyEvent true
                    }
                }
                if (
                    isHorizontalKey &&
                    native.action == AndroidKeyEvent.ACTION_DOWN &&
                    native.repeatCount > 0
                ) {
                    val now = System.currentTimeMillis()
                    if (now - lastHorizontalKeyRepeatTime < EPISODE_SCROLL_REPEAT_THROTTLE_MS) {
                        return@onPreviewKeyEvent true
                    }
                    lastHorizontalKeyRepeatTime = now
                }
                false
            },
        state = lazyListState,
        contentPadding = PaddingValues(
            horizontal = com.nuvio.tv.mobile.mobileDp(NuvioTheme.spacing.xxxl, 16.dp), // The season tabs' edge
            vertical = cardMetrics.rowVerticalPadding
        ),
        horizontalArrangement = Arrangement.spacedBy(cardMetrics.itemSpacing)
    ) {
        items(
            items = dedupedEpisodes,
            key = { it.id },
            contentType = { EPISODE_CARD_CONTENT_TYPE }
        ) { episode ->
            val seasonEp = remember(episode.season, episode.episode) { episode.season?.let { s -> episode.episode?.let { e -> s to e } } }
            val progress = remember(seasonEp, episodeProgressMap) { seasonEp?.let { episodeProgressMap[it] } }
            val imdbRating = remember(seasonEp, episodeRatings) { seasonEp?.let { episodeRatings[it] } }
            val isMarkedWatched = remember(seasonEp, watchedEpisodes) { seasonEp?.let { watchedEpisodes.contains(it) } ?: false }
            val isMarkedRewatched = remember(seasonEp, rewatchedEpisodes) { seasonEp?.let { rewatchedEpisodes.contains(it) } ?: false }
            val episodeFocusRequester = remember(episode.id) { episodeFocusRequesters.getOrPut(episode.id) { FocusRequester() } }
            val episodeOnClick = remember(episode) { { currentOnEpisodeClick(episode) } }
            val episodeOnLongPress = remember(episode.id) { { optionsEpisode = episode } }
            val episodeOnFocused = remember(episode.id) {
                {
                    focusedEpisodeId = episode.id
                    onEpisodeFocused(episode.id)
                }
            }
            val isRestoreTarget = episode.id == restoreEpisodeId
            val episodeOnFocusRestored = remember(isRestoreTarget, onRestoreFocusHandled) {
                if (isRestoreTarget) onRestoreFocusHandled else null
            }
            EpisodeCard(
                episode = episode,
                watchProgress = progress,
                imdbRating = imdbRating,
                isMarkedWatched = isMarkedWatched,
                isMarkedRewatched = isMarkedRewatched,
                blurUnwatched = blurUnwatchedEpisodes,
                suppressMarquee = isOverlayOpen,
                cardMetrics = cardMetrics,
                onClick = episodeOnClick,
                onLongPress = episodeOnLongPress,
                upFocusRequester = upFocusRequester,
                downFocusRequester = downFocusRequester,
                focusRequester = episodeFocusRequester,
                isFocusEnabled = restoreEpisodeId.isNullOrBlank() || isRestoreTarget,
                onFocused = episodeOnFocused,
                onFocusRestored = episodeOnFocusRestored
            )
        }
    }

    optionsEpisode?.let { selectedEpisode ->
        val selectedWatched = selectedEpisode.season?.let { season ->
            selectedEpisode.episode?.let { episode ->
                episodeProgressMap[season to episode]?.isCompleted() == true
                    || watchedEpisodes.contains(season to episode)
            }
        } ?: false
        val isPending = episodeWatchedPendingKeys.contains(episodePendingKey(selectedEpisode))
        val firstEpisodeInSeason = dedupedEpisodes.minByOrNull { it.listEpisode ?: Int.MAX_VALUE }
        val hasPreviousEpisodes = selectedEpisode.episode != null &&
            (firstEpisodeInSeason?.listEpisode ?: Int.MAX_VALUE) < (selectedEpisode.listEpisode ?: 0)

        EpisodeOptionsOverlay(
            episode = selectedEpisode,
            imdbRating = selectedEpisode.season?.let { season ->
                selectedEpisode.episode?.let { episode -> episodeRatings[season to episode] }
            },
            isWatched = selectedWatched,
            isRewatched = selectedEpisode.season?.let { season ->
                selectedEpisode.episode?.let { episode -> rewatchedEpisodes.contains(season to episode) }
            } ?: false,
            hasActiveRewatch = rewatchedEpisodes.isNotEmpty(),
            blurUnwatchedEpisodes = blurUnwatchedEpisodes,
            style = episodeOptionsOverlayStyle,
            isPending = isPending,
            isSeasonFullyWatched = isSeasonFullyWatched,
            hasPreviousEpisodes = hasPreviousEpisodes,
            hasProgress = selectedEpisode.season?.let { season ->
                selectedEpisode.episode?.let { episode ->
                    episodeProgressMap[season to episode]?.let { progress ->
                        !progress.isCompleted() && progress.position > 0
                    }
                }
            } ?: false,
            onDismiss = { optionsEpisode = null },
            onNavigateEpisode = { step ->
                adjacentEpisode(dedupedEpisodes, selectedEpisode, step)?.let { optionsEpisode = it }
            },
            isPlayEnabled = canPlayEpisode(selectedEpisode),
            extraActions = buildList {
                if (onDownload != null && selectedEpisode.season != null && selectedEpisode.episode != null) {
                    add(androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.home_action_download_episode) to {
                        optionsEpisode = null
                        onDownload(selectedEpisode)
                    })
                }
                queuedEpisode(selectedEpisode)?.let { episode ->
                    val (label, act) = com.nuvio.tv.ui.components.rememberQueueAction(episode)
                    add(label to { optionsEpisode = null; act() })
                }
                liveTvLines.forEach { (label, action) -> add(label to { optionsEpisode = null; action() }) }
            },
            onPlay = {
                onEpisodeClick(selectedEpisode)
                optionsEpisode = null
            },
            onStartFromBeginning = {
                onEpisodeStartFromBeginningClick(selectedEpisode)
                optionsEpisode = null
            },
            onOpenEpisodeComments = {
                onOpenEpisodeComments(selectedEpisode)
                optionsEpisode = null
            },
            showOpenEpisodeComments = showOpenEpisodeComments,
            onPlayManually = {
                onEpisodeManualPlayClick(selectedEpisode)
                optionsEpisode = null
            },
            showPlayManually = showManualPlayOption && canPlayEpisode(selectedEpisode),
            onToggleWatched = {
                onToggleEpisodeWatched(selectedEpisode)
                optionsEpisode = null
            },
            onMarkRewatched = {
                onMarkEpisodeRewatched(selectedEpisode)
                optionsEpisode = null
            },
            onUnmarkRewatched = {
                onUnmarkEpisodeRewatched(selectedEpisode)
                optionsEpisode = null
            },
            onMarkSeasonWatched = {
                onMarkSeasonWatched(selectedSeason)
                optionsEpisode = null
            },
            onMarkSeasonUnwatched = {
                onMarkSeasonUnwatched(selectedSeason)
                optionsEpisode = null
            },
            onMarkPreviousEpisodesWatched = {
                onMarkPreviousEpisodesWatched(selectedEpisode)
                optionsEpisode = null
            },
            ratingMedia = ratingMedia(selectedEpisode)
        )
    }
}

private fun episodePendingKey(video: Video): String {
    return "${video.id}:${video.season ?: -1}:${video.episode ?: -1}"
}
