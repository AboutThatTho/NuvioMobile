package com.nuvio.tv.domain.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Another order for a show's episodes (DVD, absolute, story). [numbers] gives each episode, by its
 * own season and number, the season and number it is shown with. Watched marks, trackers and the
 * search for sources always keep the episode's own numbers. [type] is TMDB's kind of order, which
 * the menu names it by (3 is DVD).
 */
data class EpisodeOrder(
    val id: String,
    val numbers: Map<Pair<Int, Int>, Pair<Int, Int>>,
    val type: Int = OTHER_ORDER
)

/** TMDB's "TV", which holds every order that is none of its other kinds. */
const val OTHER_ORDER = 7

/** The season this episode is listed under: the chosen playback order's, else its own. */
val Video.listSeason: Int? get() = orderSeason ?: season

/** The number this episode is listed with: the chosen playback order's, else its own. */
val Video.listEpisode: Int? get() = orderEpisode ?: episode

/** The season tab this next episode sits under in [meta]'s chosen playback order. */
fun NextToWatch.listSeason(meta: Meta): Int? =
    meta.videos.firstOrNull { it.season == nextSeason && it.episode == nextEpisode }?.listSeason ?: nextSeason

/** The playback orders chosen in the active profile, by every id the show goes by. */
object EpisodeOrders {
    private val chosen = MutableStateFlow<Map<String, EpisodeOrder>>(emptyMap())
    val active: StateFlow<Map<String, EpisodeOrder>> = chosen

    internal fun set(orders: Map<String, EpisodeOrder>) {
        chosen.value = orders
    }

    fun of(contentId: String?, imdbId: String? = null): EpisodeOrder? = chosen.value.let { it[contentId] ?: it[imdbId] }

    /** The season and number to show for an episode known by its own numbers. */
    fun shown(contentId: String?, season: Int?, episode: Int?): Pair<Int?, Int?> {
        if (season == null || episode == null) return season to episode
        return of(contentId)?.numbers?.get(season to episode) ?: (season to episode)
    }

    /** [meta] with its episodes numbered in the order chosen for the show, or with their own numbers when none is. */
    fun fill(meta: Meta): Meta {
        val order = of(meta.id, meta.imdbId)
        if (order == null && meta.videos.none { it.orderSeason != null }) return meta
        val numbers = order?.withEveryEpisode(meta.videos).orEmpty()
        return meta.copy(videos = meta.videos.map { video ->
            val shown = video.season?.let { s -> video.episode?.let { e -> numbers[s to e] } }
            video.copy(orderSeason = shown?.first, orderEpisode = shown?.second)
        })
    }
}

/**
 * [EpisodeOrder.numbers] with every numbered episode of [videos] in it. An episode the order doesn't
 * know (a new one, mostly) keeps its season when that comes after the order's last one, and else
 * goes on after that last season.
 */
internal fun EpisodeOrder.withEveryEpisode(videos: List<Video>): Map<Pair<Int, Int>, Pair<Int, Int>> {
    val missing = videos.mapNotNull { v -> v.season?.let { s -> v.episode?.let { e -> s to e } } }
        .distinct().filter { it !in numbers }.sortedWith(compareBy({ it.first }, { it.second }))
    if (missing.isEmpty()) return numbers
    val lastSeason = numbers.values.maxOfOrNull { it.first } ?: return numbers
    val oneSeason = numbers.values.map { it.first }.filter { it > 0 }.distinct().size <= 1
    val result = numbers.toMutableMap()
    val last = numbers.values.groupBy({ it.first }, { it.second }).mapValues { it.value.max() }.toMutableMap()
    missing.forEach { own ->
        val season = when {
            own.first == 0 -> 0
            !oneSeason && own.first > lastSeason -> own.first
            else -> lastSeason
        }
        val number = if (season > lastSeason) own.second else (last[season] ?: 0) + 1
        last[season] = maxOf(last[season] ?: 0, number)
        result[own] = season to number
    }
    return result
}
