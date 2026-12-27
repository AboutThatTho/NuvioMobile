package com.nuvio.tv.core.player

import com.nuvio.tv.core.debrid.DirectDebridStreamFilter.StreamFacts
import com.nuvio.tv.domain.model.Stream

/**
 * Finds the links of an episode that are one long file with a whole season in it: they always start at the first episode,
 * and their size makes them look like the best quality. Links don't say what they are for, so nothing is found until
 * at least [MIN_EPISODES] of them name an episode (never for a film).
 */
internal object WholeSeasonFiles {
    private const val MIN_EPISODES = 3
    /** A Remux is up to about ten times an ordinary copy of the same picture size. */
    private const val TIMES_USUAL = 20
    /** Among links of every picture size: a 4K Remux beside mostly small copies is no season. */
    private const val TIMES_USUAL_ANY_PICTURE = 60
    /** Two or three episodes in one file are an ordinary double episode. */
    private const val MAX_TOGETHER = 3

    private val EPISODE = Regex("""\bS\d{1,3}[ ._-]?E(\d{1,4})(?:[ ._]?-[ ._]?E?(\d{1,4})(?!\d|p\b))?""", RegexOption.IGNORE_CASE)
    private val SEASON = Regex("""\bS\d{1,2}\b|\bseason[ ._-]?\d{1,2}\b""", RegexOption.IGNORE_CASE)

    /** The places in [streams] of the whole-season files; [facts] are the same links' facts. */
    fun find(streams: List<Stream>, facts: List<StreamFacts>): Set<Int> {
        val episodes = streams.indices.filter { namesEpisode(streams[it]) }
        if (episodes.size < MIN_EPISODES) return emptySet()
        val usual = usualSize(episodes.mapNotNull { facts[it].size })
        val usualByPicture = episodes.groupBy { facts[it].resolution }.mapValues { (_, same) -> usualSize(same.mapNotNull { facts[it].size }) }
        return streams.indices.filterTo(HashSet()) { i ->
            // Built-in Usenet lists a season's release with its whole size, but plays the one episode.
            if (streams[i].builtInUsenetRank != null) return@filterTo false
            val size = facts[i].size
            val ofPicture = usualByPicture[facts[i].resolution]
            saysSeason(streams[i].behaviorHints?.filename) || size != null &&
                (if (ofPicture != null) size > ofPicture * TIMES_USUAL else usual != null && size > usual * TIMES_USUAL_ANY_PICTURE)
        }
    }

    private fun namesEpisode(stream: Stream): Boolean =
        listOfNotNull(stream.behaviorHints?.filename, stream.title, stream.description, stream.name).any(EPISODE::containsMatchIn)

    /** The video's own [filename] names a season without an episode, or a run of episodes. */
    private fun saysSeason(filename: String?): Boolean {
        if (filename.isNullOrBlank()) return false
        val episode = EPISODE.find(filename) ?: return SEASON.containsMatchIn(filename)
        val last = episode.groupValues[2].toIntOrNull() ?: return false
        return last - episode.groupValues[1].toInt() >= MAX_TOGETHER
    }

    /** The middle one of [sizes], or null when there are too few to tell. */
    private fun usualSize(sizes: List<Long>): Long? = sizes.filter { it > 0 }.sorted().takeIf { it.size >= MIN_EPISODES }?.let { it[(it.size - 1) / 2] }
}
