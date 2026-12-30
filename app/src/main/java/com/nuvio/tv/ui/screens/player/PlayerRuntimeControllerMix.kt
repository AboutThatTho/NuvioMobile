package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.R
import com.nuvio.tv.core.player.QueuedTitle
import com.nuvio.tv.core.player.WatchQueue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val MIX_NEXT_COUNTDOWN_SECONDS = 8
private const val MIX_REWIND_TOLERANCE_MS = 1_500L
private const val MIX_COUNT_STEP_MS = 250L

internal enum class MixCardStep { KEEP, STOP_COUNTING, HIDE }

/** Leaving the window hides the card until playback is back in it; rewinding inside the window only stops the count. */
internal fun mixCardStep(inWindow: Boolean, counting: Boolean, previousPositionMs: Long, positionMs: Long): MixCardStep = when {
    !inWindow -> MixCardStep.HIDE
    counting && positionMs < previousPositionMs - MIX_REWIND_TOLERANCE_MS -> MixCardStep.STOP_COUNTING
    else -> MixCardStep.KEEP
}

/** Only playing time counts, so a pause or a rebuffer holds the number. */
internal suspend fun countMixDown(seconds: Int, running: () -> Boolean, onSecond: (Int) -> Unit) {
    for (left in seconds downTo 1) {
        onSecond(left)
        var played = 0L
        while (played < 1_000L) {
            delay(MIX_COUNT_STEP_MS)
            if (running()) played += MIX_COUNT_STEP_MS
        }
    }
}

/** Whether a Discover Mix is playing this episode, so the mix picks what plays next. */
internal fun PlayerRuntimeController.isInMix(): Boolean = episodeShufflePlayback.inMix(profileId, contentId, currentVideoId)

internal fun PlayerRuntimeController.recomputeMixNextEpisode(resetVisibility: Boolean) {
    nextEpisodeVideo = null
    val mixNext = mixNextEpisodeInfo()
    if (mixNext == null) clearNextEpisodeAndCancelPostPlay() else applyRecomputedNextEpisode(mixNext, resetVisibility)
}

/** What the queue of films and shows plays after this; a Watch Party plays on without it. */
internal fun PlayerRuntimeController.queuedNext(): QueuedTitle? =
    if (party.state.value.party != null) null else WatchQueue.next(contentId, contentType, contentName ?: title, currentSeason, currentEpisode)

/** The queue's next title, which leaves the queue to be played. */
internal fun PlayerRuntimeController.takeQueuedNext(): QueuedTitle? = queuedNext()?.let { WatchQueue.take(it.key) }

/** What plays now no longer waits in the queue. */
internal fun PlayerRuntimeController.leftQueue() = WatchQueue.started(contentId, contentType, contentName ?: title, currentSeason, currentEpisode)

/** The queue's or the mix's next pick as the player's next episode. It may belong to another show. */
private fun PlayerRuntimeController.mixNextEpisodeInfo(): NextEpisodeInfo? {
    queuedNext()?.let {
        return NextEpisodeInfo(
            videoId = it.videoId ?: it.id,
            season = it.shownEpisode.first ?: 0,
            episode = it.shownEpisode.second ?: 0,
            title = if (it.videoId == null) it.name else it.episodeName.orEmpty(),
            thumbnail = it.backdrop ?: it.poster,
            overview = null,
            released = null,
            isOtherType = it.videoId == null, // a film or a whole show: its name alone
            hasAired = true,
            unairedMessage = null,
            mixName = context.getString(R.string.iptv_od_queue),
            showName = it.name
        )
    }
    val next = episodeShufflePlayback.mixUpNext(profileId, contentId, currentVideoId) ?: return null
    return NextEpisodeInfo(
        videoId = next.videoId,
        season = next.season ?: 0,
        episode = next.episode ?: 0,
        title = next.title,
        thumbnail = next.thumbnail,
        overview = null,
        released = null,
        isOtherType = next.season == null, // a movie: its name alone
        hasAired = true,
        unairedMessage = null,
        mixName = next.mixName,
        showName = next.showName
    )
}

/**
 * Near the end, the card for the queue's next title, or inside a mix for its next pick, which the mix page then plays.
 * False when neither has a say.
 */
internal fun PlayerRuntimeController.evaluateMixNextCard(positionMs: Long, durationMs: Long): Boolean {
    val queued = queuedNext()
    val inMix = isInMix()
    if (queued == null && !inMix) {
        // The queue was emptied while its card was offered.
        if (_uiState.value.nextEpisode?.mixName != null) leaveQueueCard()
        return false
    }
    if (queued != null) {
        // The viewer already asked for the next episode.
        if ((_uiState.value.postPlayMode as? PostPlayMode.AutoPlay)?.searching == true) return true
        val near = isNearMixCard(positionMs, durationMs)
        val offered = _uiState.value.nextEpisode
        if (near) {
            if (offered?.mixName == null || offered.videoId != (queued.videoId ?: queued.id)) mixNextEpisodeInfo()?.let { applyRecomputedNextEpisode(it, resetVisibility = false) }
        } else if (!inMix) { // Until then a show's own next episode stays what the Next button plays
            if (offered?.mixName != null) leaveQueueCard()
            return true
        }
    }
    evaluateMixCard(positionMs, durationMs, queued != null)
    return true
}

private fun PlayerRuntimeController.leaveQueueCard() {
    nextEpisodeAutoPlayJob?.cancel()
    nextEpisodeAutoPlayJob = null
    _uiState.update { it.copy(postPlayMode = null, nextEpisode = null) }
    recomputeNextEpisode(resetVisibility = false)
}

private fun PlayerRuntimeController.isNearMixCard(positionMs: Long, durationMs: Long) = PlayerNextEpisodeRules.shouldShowNextEpisodeCard(
    positionMs = positionMs,
    durationMs = durationMs,
    skipIntervals = skipIntervals,
    thresholdMode = nextEpisodeThresholdModeSetting,
    thresholdPercent = nextEpisodeThresholdPercentSetting,
    thresholdMinutesBeforeEnd = nextEpisodeThresholdMinutesBeforeEndSetting
)

private fun PlayerRuntimeController.evaluateMixCard(positionMs: Long, durationMs: Long, fromQueue: Boolean) {
    if (_uiState.value.nextEpisode == null) {
        val mixNext = mixNextEpisodeInfo() ?: return
        applyRecomputedNextEpisode(mixNext, resetVisibility = false)
    }
    val state = _uiState.value
    val next = state.nextEpisode ?: return
    val shouldShow = isNearMixCard(positionMs, durationMs)
    val mode = state.postPlayMode
    if (mode is PostPlayMode.AutoPlay) {
        val step = mixCardStep(
            inWindow = shouldShow,
            counting = mode.countdownSec != null,
            previousPositionMs = mixCardPositionMs,
            positionMs = positionMs
        )
        mixCardPositionMs = positionMs
        if (step != MixCardStep.KEEP) {
            nextEpisodeAutoPlayJob?.cancel()
            nextEpisodeAutoPlayJob = null
            val stays = if (step == MixCardStep.STOP_COUNTING) mode.copy(countdownSec = null) else null
            _uiState.update { it.copy(postPlayMode = stays) }
        }
        return
    }
    if (mode != null || state.postPlayDismissedForCurrentEpisode || state.playbackEnded || !shouldShow) return
    mixCardPositionMs = positionMs
    val startsByItself = fromQueue || episodeShufflePlayback.mixUpNext(profileId, contentId, currentVideoId)?.startsByItself == true
    if (!startsByItself) {
        _uiState.update { it.copy(postPlayMode = PostPlayMode.AutoPlay(nextEpisode = next)) }
        return
    }
    nextEpisodeAutoPlayJob?.cancel()
    nextEpisodeAutoPlayJob = scope.launch {
        countMixDown(
            seconds = MIX_NEXT_COUNTDOWN_SECONDS,
            running = { _uiState.value.run { isPlaying || playbackEnded } },
            onSecond = { left ->
                _uiState.update { it.copy(postPlayMode = PostPlayMode.AutoPlay(nextEpisode = next, countdownSec = left)) }
            }
        )
        playMixNext()
    }
}

internal fun PlayerRuntimeController.playMixNext(pressed: Boolean = false) {
    if (pressed && queuedNext() == null) episodeShufflePlayback.pressedMixNext(profileId, contentId, currentVideoId)
    nextEpisodeAutoPlayJob?.cancel()
    nextEpisodeAutoPlayJob = null
    _uiState.update {
        it.copy(postPlayMode = null, postPlayDismissedForCurrentEpisode = true, pendingExitReason = PlayerExitReason.DiscoverMixNext)
    }
}
