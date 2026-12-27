package com.nuvio.tv.ui.screens.player

import android.content.Context
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.core.party.PartyUiState
import com.nuvio.tv.core.player.QueuedTitle
import com.nuvio.tv.core.player.WatchQueue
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
}
