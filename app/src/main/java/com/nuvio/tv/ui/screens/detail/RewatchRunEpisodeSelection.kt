package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.core.tracking.RewatchRunPosition
import com.nuvio.tv.core.util.parseEpisodeReleaseLocalDate
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.listEpisode
import com.nuvio.tv.domain.model.listSeason
import com.nuvio.tv.ui.screens.home.CW_NEXT_UP_NEW_SEASON_UNAIRED_WINDOW_DAYS
import com.nuvio.tv.ui.screens.home.isNextUpEpisodeUnaired
import com.nuvio.tv.ui.util.parseEpisodeReleaseDate
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** What the detail Play action does with an open run. */
internal enum class RewatchPlayAction {
    KEEP,
    ADVANCE,
    REJECT,
}

/**
 * What the detail Play action does with an open run, read from the latest completed mark.
 *
 * The latest completed canonical mark is the last viewing the user made. When it is newer than the
 * run and sits on the run's own next step, the run advances to that step: the local mark is the
 * rewatch the user just made, and Play must offer the episode after it. A mark past that step is a
 * watch that moved beyond the run, so the run stops deciding. A mark inside the run, an older mark,
 * or a run with no date leaves the run in place.
 */
internal fun RewatchRunPosition.playActionFor(
    expectedNextSeason: Int?,
    expectedNextEpisode: Int?,
    latestMarkSeason: Int?,
    latestMarkEpisode: Int?,
    latestMarkedAtEpochMs: Long,
): RewatchPlayAction {
    val nextSeason = expectedNextSeason ?: return RewatchPlayAction.REJECT
    val nextEpisode = expectedNextEpisode ?: return RewatchPlayAction.REJECT
    val markSeason = latestMarkSeason ?: return RewatchPlayAction.KEEP
    val markEpisode = latestMarkEpisode ?: return RewatchPlayAction.KEEP
    if (markedAtEpochMs <= 0L) return RewatchPlayAction.KEEP
    if (latestMarkedAtEpochMs <= markedAtEpochMs) return RewatchPlayAction.KEEP
    val pastTheStep = markSeason > nextSeason ||
        (markSeason == nextSeason && markEpisode > nextEpisode)
    if (pastTheStep) return RewatchPlayAction.REJECT
    val onTheStep = markSeason == nextSeason && markEpisode == nextEpisode
    return if (onTheStep) RewatchPlayAction.ADVANCE else RewatchPlayAction.KEEP
}

/**
 * The first episode of the series that comes after the given run position and may be offered.
 *
 * A rewatch run on the detail screen works from the episode the run sits at rather than from the
 * canonical watch position, and the offer is the next step of the run: a run that reached S01E02
 * offers S01E03. When the run sits on the last episode this returns null and the canonical position
 * decides, exactly as it does without a run.
 *
 * A step that has not aired yet is skipped while [showUnairedNextUp] is off, and the first aired
 * episode after the run decides instead; an unaired step is offered again as soon as the user allows
 * unaired episodes. Airedness is the rule the Continue Watching Next Up row already applies, see
 * [isRunEpisodeOfferable], so the screen and the row cannot disagree about the same episode.
 */
internal fun nextEpisodeAfterRun(
    episodes: List<Video>,
    run: RewatchRunPosition,
    showUnairedNextUp: Boolean = true,
    clock: Clock = Clock.systemDefaultZone(),
): Video? {
    // Where the show's playback order lists the episode the run sits at.
    val at = episodes.firstOrNull { it.season == run.seasonNumber && it.episode == run.episodeNumber }
    val runSeason = at?.listSeason ?: run.seasonNumber
    val runEpisode = at?.listEpisode ?: run.episodeNumber
    return episodes
        .filter { video -> video.season != null && video.episode != null }
        .sortedWith(compareBy<Video>({ video -> video.listSeason ?: 0 }, { video -> video.listEpisode ?: 0 }))
        .firstOrNull { video ->
            val season = video.listSeason ?: return@firstOrNull false
            val episode = video.listEpisode ?: return@firstOrNull false
            val afterRun = season > runSeason || (season == runSeason && episode > runEpisode)
            afterRun && isRunEpisodeOfferable(video, runSeason, showUnairedNextUp, clock)
        }
}

/**
 * Use the same airtime and seven-day preview window as Next Up. When previews are enabled,
 * allow undated steps across seasons so a catalogue without air dates can continue a run.
 */
private fun isRunEpisodeOfferable(
    video: Video,
    runSeasonNumber: Int,
    showUnairedNextUp: Boolean,
    clock: Clock,
): Boolean {
    val season = video.listSeason ?: return false
    if (!showUnairedNextUp) return !isNextUpEpisodeUnaired(video.released, clock)
    if (season == runSeasonNumber) return true
    val releaseDate = parseEpisodeReleaseLocalDate(video.released, clock.zone) ?: return true
    val daysUntilRelease = ChronoUnit.DAYS.between(LocalDate.now(clock), releaseDate)
    return daysUntilRelease <= CW_NEXT_UP_NEW_SEASON_UNAIRED_WINDOW_DAYS
}
