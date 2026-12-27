package com.nuvio.tv.domain.model

import com.nuvio.tv.data.local.toEpisodeOrder
import com.nuvio.tv.data.local.toJson
import com.nuvio.tv.ui.screens.detail.seasonsOf
import com.nuvio.tv.ui.screens.home.CwMetaSummary
import com.nuvio.tv.ui.screens.home.CwVideoSummary
import com.nuvio.tv.ui.screens.home.choosePreferredNextUpSeed
import com.nuvio.tv.ui.screens.home.resolveNextUpVideoFromMeta
import com.nuvio.tv.ui.screens.home.seedsInChosenOrder
import com.nuvio.tv.ui.screens.player.PlayerNextEpisodeRules
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** One season of three, watched 3, 1, 2 with the third in a season of its own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class EpisodeOrdersTest {
    private val order = EpisodeOrder("dvd", "DVD \"Order\"", mapOf((1 to 3) to (1 to 1), (1 to 1) to (1 to 2), (1 to 2) to (2 to 1)), type = 3)
    private val videos = (1..3).map { Video("tt1:1:$it", "Episode $it", "2020-01-01", null, season = 1, episode = it, overview = null) }
    private val meta = Meta(
        "tt1", ContentType.SERIES, "series", "Show", null, PosterShape.POSTER, null, null, null, null, imdbRating = null, genres = emptyList(), runtime = null,
        director = emptyList(), cast = emptyList(), videos = videos, country = null, awards = null, language = null, links = emptyList()
    )

    private fun choose() = EpisodeOrders.set(mapOf("tt1" to order))

    @After fun after() = EpisodeOrders.set(emptyMap())

    @Test
    fun `an order is saved and read back whole, and rubbish is skipped`() {
        assertEquals(order, order.toJson().toEpisodeOrder())
        assertNull("{}".toEpisodeOrder())
    }

    @Test
    fun `episodes keep their own numbers and are listed by the chosen order's`() {
        assertSame(meta, EpisodeOrders.fill(meta))
        choose()
        val filled = EpisodeOrders.fill(meta)
        assertEquals(videos.map { it.season to it.episode }, filled.videos.map { it.season to it.episode })
        assertEquals(listOf(1 to 2, 2 to 1, 1 to 1), filled.videos.map { it.listSeason to it.listEpisode })
        assertEquals(listOf(1, 2), seasonsOf(filled))
        assertEquals(2 to 1, EpisodeOrders.shown("tt1", 1, 2))
        assertEquals(1 to 2, EpisodeOrders.shown("tt2", 1, 2))
        EpisodeOrders.set(emptyMap())
        assertEquals(meta, EpisodeOrders.fill(filled))
    }

    @Test
    fun `an episode newer than the saved order goes on after it`() {
        choose()
        val filled = EpisodeOrders.fill(meta.copy(videos = videos + videos.last().copy(id = "tt1:1:4", episode = 4)))
        assertEquals(2 to 2, filled.videos.last().let { it.listSeason to it.listEpisode })
    }

    @Test
    fun `the next episode follows the chosen order`() {
        choose()
        val filled = EpisodeOrders.fill(meta).videos
        assertEquals("tt1:1:1", PlayerNextEpisodeRules.resolveNextEpisode(filled, 1, 3)?.id)
        assertEquals("tt1:1:2", PlayerNextEpisodeRules.resolveNextEpisode(filled, 1, 1)?.id)
        assertNull(PlayerNextEpisodeRules.resolveNextEpisode(filled, 1, 2))
    }

    @Test
    fun `next up starts after the furthest episode of the chosen order`() {
        choose()
        val summary = CwMetaSummary(
            "tt1", "Show", null, null, null, null, emptyList(), null, null, null, null,
            EpisodeOrders.fill(meta).videos.map { CwVideoSummary(it.id, it.title, it.released, null, it.season, it.episode, null, listSeason = it.listSeason, listEpisode = it.listEpisode) }
        )
        // The third was watched first; by the episodes' own numbers it would look like the furthest.
        val seed = seedsInChosenOrder(listOf(progress(3)), listOf(watched(3), watched(1)), fromFurthest = true).single()
        assertEquals(1, seed.episode)
        assertEquals("tt1:1:2", resolveNextUpVideoFromMeta(seed, summary, showUnairedNextUp = false)?.id)
        assertEquals(1, choosePreferredNextUpSeed(listOf(progress(3), progress(1)))?.episode)
        assertEquals(3, seedsInChosenOrder(listOf(progress(3)), listOf(watched(1)), fromFurthest = false).single().episode)
    }

    private fun progress(episode: Int) = WatchProgress(
        "tt1", "series", "Show", null, null, null, "tt1:1:$episode", 1, episode, null, 100, 100, 1, progressPercent = 100f
    )

    private fun watched(episode: Int) = WatchedItem("tt1", "series", "Show", 1, episode, 1L)
}
