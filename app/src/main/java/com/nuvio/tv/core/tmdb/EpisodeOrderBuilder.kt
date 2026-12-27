package com.nuvio.tv.core.tmdb

import com.nuvio.tv.core.util.normalizeForMatching
import com.nuvio.tv.core.util.parseEpisodeReleaseLocalDate
import com.nuvio.tv.data.remote.api.TmdbEpisodeGroupDetails
import com.nuvio.tv.data.remote.api.TmdbEpisodeGroupSeason
import com.nuvio.tv.data.remote.api.TmdbGroupedEpisode
import com.nuvio.tv.domain.model.EpisodeOrder
import com.nuvio.tv.domain.model.OTHER_ORDER
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.withEveryEpisode
import java.time.LocalDate
import kotlin.math.abs

private typealias EpisodeNumber = Pair<Int, Int>

private class Slot(val episode: TmdbGroupedEpisode, val shown: EpisodeNumber)

private class Known(val number: EpisodeNumber, val title: String, val date: LocalDate?)

/**
 * TMDB's [group] as an order for the show's own [videos], or null when it is no use: it leaves out
 * more than a fifth of the show's regular episodes, or changes nothing about them.
 */
internal fun buildEpisodeOrder(group: TmdbEpisodeGroupDetails, videos: List<Video>): EpisodeOrder? {
    val id = group.id ?: return null
    val known = videos.mapNotNull { v ->
        val number = (v.season ?: return@mapNotNull null) to (v.episode ?: return@mapNotNull null)
        Known(number, usefulTitle(v.title), parseEpisodeReleaseLocalDate(v.released))
    }.distinctBy { it.number }
    val regular = known.filter { it.number.first > 0 }.map { it.number }
    if (regular.isEmpty()) return null

    val found = matchSlots(slotsOf(group.groups.orEmpty()), known)
    if (regular.count { it in found } < regular.size * MIN_COVERAGE) return null
    val numbers = EpisodeOrder(id, found).withEveryEpisode(videos)
    if (regular.all { numbers[it] == it }) return null
    return EpisodeOrder(id, numbers, group.type?.takeIf { it in 1 until OTHER_ORDER } ?: OTHER_ORDER)
}

/** The group's episodes with the season and number each is shown with. */
private fun slotsOf(groups: List<TmdbEpisodeGroupSeason>): List<Slot> {
    val seasons = groups.filter { !it.episodes.isNullOrEmpty() }.sortedBy { it.order ?: Int.MAX_VALUE }
    val (specials, regular) = seasons.partition { it.name?.trim()?.lowercase() in SPECIALS_NAMES }
    val named = regular.map { SEASON_NAME.matchEntire(it.name?.trim().orEmpty())?.groupValues?.get(1)?.toIntOrNull()?.takeIf { n -> n > 0 } }
    val useNames = named.all { it != null } && named.distinct().size == named.size
    return (specials.map { 0 to it } + regular.mapIndexed { i, season -> (named[i].takeIf { useNames } ?: (i + 1)) to season })
        .groupBy({ it.first }, { it.second })
        .flatMap { (number, parts) ->
            parts.flatMap { part -> part.episodes.orEmpty().sortedBy { it.order ?: Int.MAX_VALUE } }
                .mapIndexed { i, episode -> Slot(episode, number to i + 1) }
        }
}

/**
 * Finds the show's own episode for each slot. Add-ons don't always number episodes as TMDB does, so
 * the same number only counts straight away when the title or the air date agrees; then a title or
 * a date only one episode has decides, and last the same number when nothing speaks against it.
 */
private fun matchSlots(slots: List<Slot>, known: List<Known>): Map<EpisodeNumber, EpisodeNumber> {
    val result = LinkedHashMap<EpisodeNumber, EpisodeNumber>()
    val byNumber = known.associateBy { it.number }
    val byTitle = known.filter { it.title.isNotEmpty() }.groupBy { it.title }.filterValues { it.size == 1 }
    val byDate = known.filter { it.date != null }.groupBy { it.date }.filterValues { it.size == 1 }
    val datesInOrder = slots.groupingBy { it.date }.eachCount()
    var open = slots

    fun pass(find: (Slot) -> Known?) {
        open = open.filterNot { slot ->
            val match = find(slot)?.takeIf { it.number !in result } ?: return@filterNot false
            result[match.number] = slot.shown
            true
        }
    }
    pass { slot -> byNumber[slot.number]?.takeIf { it.title.isNotEmpty() && it.title == slot.title || it.date != null && it.date == slot.date } }
    pass { slot -> slot.title.takeIf { it.isNotEmpty() }?.let { byTitle[it]?.single() } }
    pass { slot -> slot.date?.takeIf { datesInOrder[it] == 1 }?.let { byDate[it]?.single() } }
    pass { slot -> byNumber[slot.number]?.takeIf { it.date == null || slot.date == null || abs(it.date.toEpochDay() - slot.date!!.toEpochDay()) <= DATE_SLACK_DAYS } }
    return result
}

private val Slot.number: EpisodeNumber? get() = episode.seasonNumber?.let { s -> episode.episodeNumber?.let { e -> s to e } }
private val Slot.title: String get() = usefulTitle(episode.name)
private val Slot.date: LocalDate? get() = parseEpisodeReleaseLocalDate(episode.airDate)

/** A title to compare by, or nothing for a placeholder such as "Episode 4". */
private fun usefulTitle(title: String?): String = title.orEmpty().normalizeForMatching().takeUnless { PLACEHOLDER.matches(it) }.orEmpty()

private const val MIN_COVERAGE = 0.8
private const val DATE_SLACK_DAYS = 2L
private val PLACEHOLDER = Regex("(episode|ep|e)? ?\\d+")
private val SEASON_NAME = Regex("(?:season|series) (\\d+)", RegexOption.IGNORE_CASE)
private val SPECIALS_NAMES = setOf("specials", "special", "season 0")
