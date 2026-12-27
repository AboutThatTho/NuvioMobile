package com.nuvio.tv.core.tmdb

import com.nuvio.tv.data.remote.api.TmdbEpisodeGroupDetails
import com.nuvio.tv.data.remote.api.TmdbEpisodeGroupSeason
import com.nuvio.tv.data.remote.api.TmdbGroupedEpisode
import com.nuvio.tv.domain.model.EpisodeOrder
import com.nuvio.tv.domain.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeOrderBuilderTest {
    private fun video(season: Int, episode: Int, title: String = "Title $season x $episode", date: String? = null) =
        Video("tt1:$season:$episode", title, date, null, season = season, episode = episode, overview = null)

    private fun tmdb(season: Int, episode: Int, order: Int, title: String? = "Title $season x $episode", date: String? = null) =
        TmdbGroupedEpisode(season, episode, title, date, order)

    private fun group(vararg seasons: Pair<String, List<TmdbGroupedEpisode>>) = TmdbEpisodeGroupDetails(
        "g", "Group", 3, seasons.mapIndexed { i, (name, episodes) -> TmdbEpisodeGroupSeason(name, i, episodes) }
    )

    private fun build(group: TmdbEpisodeGroupDetails, videos: List<Video>): EpisodeOrder? = buildEpisodeOrder(group, "DVD", videos)

    @Test
    fun `a show aired out of order is put in the order of the group`() {
        val videos = (1..3).map { video(1, it) }
        val order = build(group("Season 1" to listOf(tmdb(1, 3, 0), tmdb(1, 1, 1), tmdb(1, 2, 2))), videos)
        assertEquals(mapOf((1 to 3) to (1 to 1), (1 to 1) to (1 to 2), (1 to 2) to (1 to 3)), order?.numbers)
    }

    @Test
    fun `one long season is split and specials can sit among the episodes`() {
        val videos = (1..4).map { video(1, it) } + video(0, 1, "The Movie")
        val order = build(group("Volume One" to listOf(tmdb(1, 1, 0), tmdb(0, 1, 1, "The Movie"), tmdb(1, 2, 2)), "Volume Two" to listOf(tmdb(1, 3, 0), tmdb(1, 4, 1))), videos)
        assertEquals(1 to 2, order?.numbers?.get(0 to 1))
        assertEquals(2 to 2, order?.numbers?.get(1 to 4))
    }

    @Test
    fun `season numbers come from the group's own names and specials stay specials`() {
        val videos = (1..4).map { video(1, it) } + video(0, 1, "Extra")
        val order = build(group("Specials" to listOf(tmdb(0, 1, 0, "Extra")), "Season 1" to listOf(tmdb(1, 2, 0), tmdb(1, 1, 1)), "Season 2" to listOf(tmdb(1, 3, 0), tmdb(1, 4, 1))), videos)
        assertEquals(0 to 1, order?.numbers?.get(0 to 1))
        assertEquals(1 to 1, order?.numbers?.get(1 to 2))
        assertEquals(2 to 1, order?.numbers?.get(1 to 3))
    }

    @Test
    fun `an add-on that numbers episodes its own way is matched by title, then by date`() {
        val videos = listOf(video(2, 1, "Pilot"), video(2, 2, "La Suite", "2020-01-09T02:00:00.000Z"), video(2, 3, "Finale"))
        val order = build(group("Season 1" to listOf(tmdb(1, 3, 0, "Finale"), tmdb(1, 1, 1, "Pilot"), tmdb(1, 2, 2, "The Sequel", "2020-01-09"))), videos)
        assertEquals(mapOf((2 to 3) to (1 to 1), (2 to 1) to (1 to 2), (2 to 2) to (1 to 3)), order?.numbers)
    }

    @Test
    fun `an episode with the same number but another date is not taken for it`() {
        val videos = (1..5).map { video(1, it, "Episode $it", "2020-01-0$it") } + video(1, 6, "Episode 6", "2021-06-01")
        val order = build(group("Season 1" to (5 downTo 1).map { tmdb(1, it, 5 - it, "Name $it", "2020-01-0$it") }), videos)
        assertEquals(1 to 1, order?.numbers?.get(1 to 5))
        // The sixth isn't in the group: it goes on after the last one.
        assertEquals(1 to 6, order?.numbers?.get(1 to 6))
    }

    @Test
    fun `a group that leaves out much of the show, or changes nothing, is not offered`() {
        val videos = (1..5).map { video(1, it) }
        assertNull(build(group("Season 1" to listOf(tmdb(1, 3, 0), tmdb(1, 1, 1), tmdb(1, 2, 2))), videos))
        assertNull(build(group("Season 1" to (1..5).map { tmdb(1, it, it) }), videos))
        assertNull(build(group(), videos))
        assertNull(build(group("Season 1" to listOf(tmdb(1, 1, 0))), emptyList()))
    }

    @Test
    fun `new episodes keep their season, and go on counting in an absolute order`() {
        val videos = (1..2).flatMap { s -> (1..5).map { video(s, it) } } + video(3, 1)
        val dvd = build(group("Season 1" to listOf(5, 4, 3, 2, 1).mapIndexed { i, e -> tmdb(1, e, i) }, "Season 2" to (1..5).map { tmdb(2, it, it) }), videos)
        assertEquals(3 to 1, dvd?.numbers?.get(3 to 1))
        val absolute = build(group("Absolute" to ((1..5).map { tmdb(1, it, it) } + (1..5).map { tmdb(2, it, 5 + it) })), videos)
        assertEquals(1 to 6, absolute?.numbers?.get(2 to 1))
        assertEquals(1 to 11, absolute?.numbers?.get(3 to 1))
    }
}
