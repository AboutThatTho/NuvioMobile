package com.nuvio.tv.ui.screens.player

import android.content.Context
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.core.party.PartyUiState
import com.nuvio.tv.core.player.EpisodeShufflePlayback
import com.nuvio.tv.core.player.PlaybackShuffleState
import com.nuvio.tv.core.player.QueuedTitle
import com.nuvio.tv.core.player.WatchQueue
import com.nuvio.tv.domain.model.EpisodeOrder
import com.nuvio.tv.domain.model.EpisodeOrders
import com.nuvio.tv.domain.model.EpisodeShuffle
import com.nuvio.tv.domain.model.EpisodeShuffleSettings
import com.nuvio.tv.domain.model.Video
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Near the end of a film or an episode the queue's next title is offered, and plays by itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlayerWatchQueueTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private val heat = QueuedTitle("tt0113277", "movie", "Heat")
    private val scope = TestScope()
    private val ui = MutableStateFlow(PlayerUiState())
    private val length = 6_000_000L

    @Before fun empty() { WatchQueue.forget(app, 1); WatchQueue.use(app, 1) }

    private fun player(type: String = "movie", party: PartyUiState = PartyUiState()) = mockk<PlayerRuntimeController>(relaxed = true) {
        every { _uiState } returns ui
        every { this@mockk.scope } returns this@PlayerWatchQueueTest.scope
        every { context } returns app
        every { contentId } returns "tt1"
        every { contentType } returns type
        every { contentName } returns "Alien"
        every { title } returns "Alien"
        every { currentSeason } returns null
        every { currentEpisode } returns null
        every { episodeShufflePlayback.inMix(any(), any(), any()) } returns false
        every { this@mockk.party } returns mockk<PartyRepository>(relaxed = true) { every { state } returns MutableStateFlow(party) }
        every { skipIntervals } returns emptyList()
        every { nextEpisodeThresholdPercentSetting } returns 98f
    }

    @Test fun `the card comes near the end, counts down and hands over to the queue`() {
        WatchQueue.add(heat)
        val player = player()
        assertTrue(player.evaluateMixNextCard(1_000, length))
        assertNull(ui.value.postPlayMode)
        player.evaluateMixNextCard(length - 10_000, length)
        scope.testScheduler.runCurrent()
        val card = ui.value.postPlayMode as PostPlayMode.AutoPlay
        assertEquals("Heat", card.nextEpisode.showName)
        assertEquals("Queue", card.nextEpisode.mixName)
        assertEquals(8, card.countdownSec)
        ui.value = ui.value.copy(isPlaying = true)
        scope.testScheduler.advanceTimeBy(9_000)
        assertEquals(PlayerExitReason.DiscoverMixNext, ui.value.pendingExitReason)
        assertEquals(heat, player.takeQueuedNext())
        assertTrue(WatchQueue.items.value.isEmpty())
    }

    @Test fun `taking the title off the queue takes its card away`() {
        WatchQueue.add(heat)
        val player = player()
        player.evaluateMixNextCard(length - 10_000, length)
        scope.testScheduler.runCurrent()
        WatchQueue.remove(heat)
        assertFalse(player.evaluateMixNextCard(length - 9_000, length))
        assertNull(ui.value.postPlayMode)
        assertNull(ui.value.nextEpisode)
    }

    @Test fun `an empty queue and a Watch Party change nothing`() {
        assertFalse(player().evaluateMixNextCard(length - 10_000, length))
        WatchQueue.add(heat)
        assertFalse(player(party = PartyUiState(party = mockk(relaxed = true))).evaluateMixNextCard(length - 10_000, length))
        assertFalse(player(type = "youtube").evaluateMixNextCard(length - 10_000, length))
        assertNull(ui.value.postPlayMode)
    }

    /** Four episodes; the show's chosen order plays the third before the second. */
    private val episodes = listOf(1 to 1, 2 to 3, 3 to 2, 4 to 4).map { (own, listed) ->
        Video("tt1:1:$own", "Episode $own", "2001-01-01", null, season = 1, episode = own, overview = null, orderSeason = 1, orderEpisode = listed)
    }

    /** The first episode of a show playing, with what comes next worked out as the app does: by the chosen order, or by Shuffle, which picks the last one. */
    private fun show(shuffled: Boolean): PlayerRuntimeController {
        val shuffle = mockk<EpisodeShuffle>(relaxed = true) {
            every { select(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns episodes.last()
        }
        val next = EpisodeShufflePlayback(mockk(relaxed = true), shuffle, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true) { every { activeProfileId } returns MutableStateFlow(1) })
        return player(type = "series").also {
            every { it.episodeShufflePlayback } returns next
            every { it.playbackShuffleState } returns PlaybackShuffleState(EpisodeShuffleSettings(enabled = shuffled), emptySet(), emptyMap())
            every { it.metaVideos } returns episodes
            every { it.currentVideoId } returns "tt1:1:1"
            every { it.currentSeason } returns 1
            every { it.currentEpisode } returns 1
        }
    }

    private fun queueGoesFirst(shuffled: Boolean, own: String) {
        val player = show(shuffled)
        val offered = { ui.value.nextEpisode?.videoId }
        player.recomputeNextEpisode(resetVisibility = true)
        assertEquals(own, offered())
        assertFalse("Nothing queued: the player goes on as always", player.evaluateMixNextCard(length - 10_000, length))
        assertEquals(own, offered())

        WatchQueue.add(heat)
        player.evaluateMixNextCard(1_000, length)
        assertEquals("Until the end, Next is the show's own", own, offered())
        player.evaluateMixNextCard(length - 10_000, length)
        scope.testScheduler.runCurrent()
        assertEquals(heat.id, offered())
        player.recomputeNextEpisode(resetVisibility = false) // Watched marks changed as the episode ended
        assertEquals(heat.id, offered())

        WatchQueue.remove(heat)
        assertFalse(player.evaluateMixNextCard(length - 9_000, length))
        assertEquals("The queue emptied: back to the show's own", own, offered())
    }

    @Test fun `the queue goes before the next episode of the chosen order`() = queueGoesFirst(shuffled = false, own = "tt1:1:3")
    @Test fun `the queue goes before what Shuffle picks`() = queueGoesFirst(shuffled = true, own = "tt1:1:4")

    @Test fun `a queued episode of the same show plays, numbered as the chosen order does`() {
        EpisodeOrders.set(mapOf("tt1" to EpisodeOrder(id = "dvd", numbers = episodes.associate { (1 to it.episode!!) to (1 to it.orderEpisode!!) })))
        try {
            WatchQueue.add(QueuedTitle("tt1", "series", "Alien", videoId = "tt1:1:2", season = 1, episode = 2, episodeName = "Episode 2"))
            val player = show(shuffled = false)
            player.recomputeNextEpisode(resetVisibility = true)
            player.evaluateMixNextCard(length - 10_000, length)
            scope.testScheduler.runCurrent()
            val card = checkNotNull(ui.value.nextEpisode)
            assertEquals("tt1:1:2", card.videoId)
            assertEquals("Shown as the third", 3, card.listEpisode)
            assertEquals("Played by its own number", 2, player.takeQueuedNext()?.episode)
        } finally { EpisodeOrders.set(emptyMap()) }
    }
}
