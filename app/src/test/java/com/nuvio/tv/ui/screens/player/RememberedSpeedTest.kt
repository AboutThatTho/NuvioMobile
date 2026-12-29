package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.core.party.PartyUiState
import com.nuvio.tv.data.local.TrackPreferenceDataStore
import com.nuvio.tv.youtube.YouTubeProgress
import com.nuvio.tv.youtube.YouTubeSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The next video starts at the speed last picked, nuTube's and the movies' apart. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RememberedSpeedTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val store = mockk<TrackPreferenceDataStore>(relaxed = true)

    private fun player(id: String?, live: Boolean = false): PlayerRuntimeController {
        val ui = MutableStateFlow(PlayerUiState(isLive = live))
        val noParty = mockk<PartyRepository>(relaxed = true) { every { state } returns MutableStateFlow(PartyUiState()) }
        return mockk<PlayerRuntimeController>(relaxed = true).also {
            every { it.contentId } returns id
            every { it.context } returns app
            every { it.party } returns noParty
            every { it._uiState } returns ui
            every { it.trackPreferenceDataStore } returns store
        }
    }

    private val PlayerRuntimeController.speed get() = _uiState.value.playbackSpeed

    @Test fun `each keeps its own`() = runTest {
        coEvery { store.loadPlaybackSpeed() } returns 1.25f
        player(YouTubeProgress.ID_PREFIX + "abc").rememberSpeed(1.75f)
        coVerify(exactly = 0) { store.savePlaybackSpeed(any()) }

        val another = player(YouTubeProgress.ID_PREFIX + "xyz").also { it.loadRememberedSpeed() }
        assertEquals(1.75f, another.speed)
        val movie = player("tt0111161").also { it.loadRememberedSpeed() }
        assertEquals(1.25f, movie.speed)

        movie.rememberSpeed(0.5f)
        coVerify(exactly = 1) { store.savePlaybackSpeed(0.5f) }
        assertEquals(1.75f, YouTubeSettings.playbackSpeed(app))
    }

    @Test fun `a live stream plays at normal speed and its speed is not kept`() = runTest {
        YouTubeSettings.setPlaybackSpeed(app, 1.5f)
        val live = player(YouTubeProgress.ID_PREFIX + "live", live = true).also { it.loadRememberedSpeed() }
        assertEquals(1f, live.speed)
        live.rememberSpeed(1.25f)
        assertEquals(1.5f, YouTubeSettings.playbackSpeed(app))
    }
}
