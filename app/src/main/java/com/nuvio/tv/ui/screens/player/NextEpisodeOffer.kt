package com.nuvio.tv.ui.screens.player

import android.content.Context
import com.nuvio.tv.data.local.NextEpisodeThresholdMode
import com.nuvio.tv.data.repository.SkipInterval
import kotlinx.coroutines.flow.update

/**
 * When the Next Episode button is there to press, which can be sooner than the next episode may start by itself
 * ([PlayerNextEpisodeRules.shouldShowNextEpisodeCard]): with the credits' marked start, though a little video follows them, and where
 * the show's other episodes had their credits when this one has no marks. Those are guesses, so only the button comes early.
 */
internal object NextEpisodeOffer {
    /** More unmarked video than this after the credits is likely a scene: the button waits for the credits' end. */
    private const val MOST_AFTER_CREDITS_MS = 90_000L
    private val CREDITS_MS = 20_000L..600_000L

    fun isOpen(
        positionMs: Long, durationMs: Long, skipIntervals: List<SkipInterval>, usualCreditsMs: Long?,
        mode: NextEpisodeThresholdMode, percent: Float, minutesBeforeEnd: Float
    ): Boolean {
        if (PlayerNextEpisodeRules.shouldShowNextEpisodeCard(positionMs, durationMs, skipIntervals, mode, percent, minutesBeforeEnd)) return true
        if (durationMs <= 0L || positionMs > durationMs + PlayerNextEpisodeRules.END_OF_VIDEO_EPSILON_MS) return false
        val credits = credits(skipIntervals, durationMs)
        if (credits == null) return usualCreditsMs != null && positionMs >= durationMs - usualCreditsMs
        val after = credits.followingPostCreditsScene(skipIntervals, durationMs)
        if (after != null && (after.provider != "heuristic" || durationMs - credits.endTime * 1_000.0 > MOST_AFTER_CREDITS_MS)) return false
        return positionMs >= credits.startTime * 1_000.0
    }

    /** How long before the end this episode's marked credits start, to remember for the show; null when that says nothing. */
    fun creditsLengthMs(skipIntervals: List<SkipInterval>, durationMs: Long): Long? {
        val credits = credits(skipIntervals, durationMs) ?: return null
        if (skipIntervals.any { it.type == "post-credits" } || durationMs - credits.endTime * 1_000.0 > MOST_AFTER_CREDITS_MS) return null
        return (durationMs - (credits.startTime * 1_000.0).toLong()).takeIf { it in CREDITS_MS }
    }

    private fun credits(skipIntervals: List<SkipInterval>, durationMs: Long) = skipIntervals
        .filter { it.type in PlayerNextEpisodeRules.OUTRO_SEGMENT_TYPES && it.startTime * 1_000.0 < durationMs }
        .maxByOrNull { it.endTime }
}

/** How long each show's credits were in its last few episodes that had them marked. */
internal class UsualCredits(context: Context) {
    private val saved = context.getSharedPreferences("usual_credits", Context.MODE_PRIVATE) // sync-check: ok: a cache, learned again while watching

    /** The shortest of them: sooner than that would be over the story. */
    fun of(show: String): Long? = lengths(show).minOrNull()

    fun add(show: String, lengthMs: Long) {
        val lengths = lengths(show)
        if (lengths.lastOrNull() == lengthMs) return
        saved.edit().apply {
            if (saved.all.size >= MOST_SHOWS && !saved.contains(show)) clear()
            putString(show, (lengths + lengthMs).takeLast(EPISODES).joinToString(","))
        }.apply()
    }

    private fun lengths(show: String) = saved.getString(show, null).orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    private companion object {
        const val EPISODES = 3
        const val MOST_SHOWS = 300
    }
}

internal fun PlayerRuntimeController.isNextEpisodeOffered(positionMs: Long, durationMs: Long): Boolean = NextEpisodeOffer.isOpen(
    positionMs, durationMs, skipIntervals, contentId?.let(usualCredits::of),
    nextEpisodeThresholdModeSetting, nextEpisodeThresholdPercentSetting, nextEpisodeThresholdMinutesBeforeEndSetting
)

/** Whether only the button is up, still waiting for the time the next episode may start by itself. */
internal fun PlayerRuntimeController.isNextEpisodeButtonOnly(state: PlayerUiState): Boolean =
    nextEpisodeButtonOnly && (state.postPlayMode as? PostPlayMode.AutoPlay)?.let { !it.searching && it.countdownSec == null } == true

/** Before the next episode may start by itself: the button alone, once the credits are likely running. */
internal fun PlayerRuntimeController.offerNextEpisode(positionMs: Long, durationMs: Long, state: PlayerUiState) {
    val next = state.nextEpisode ?: return
    if (state.postPlayMode != null) return
    contentId?.let { show -> NextEpisodeOffer.creditsLengthMs(skipIntervals, durationMs)?.let { usualCredits.add(show, it) } }
    if (!next.hasAired || (next.released.isNullOrBlank() && next.available == false)) return
    if (!isNextEpisodeOffered(positionMs, durationMs)) {
        nextEpisodeOfferArmed = true
        return
    }
    if (!nextEpisodeOfferArmed) return
    nextEpisodeButtonOnly = true
    _uiState.update { it.copy(postPlayMode = PostPlayMode.AutoPlay(nextEpisode = next)) }
}
