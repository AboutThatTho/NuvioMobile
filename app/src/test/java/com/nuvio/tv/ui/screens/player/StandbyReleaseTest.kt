package com.nuvio.tv.ui.screens.player

import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.data.local.InternalPlayerEngine
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

/** A film left paused when the TV goes to standby (see [releaseInStandby]). */
class StandbyReleaseTest {
    private val LIFECYCLE = "com.nuvio.tv.ui.screens.player.PlayerRuntimeControllerLifecycleKt"
    private val player = mockk<ExoPlayer>(relaxed = true) { every { currentPosition } returns 90_000L }

    @Before
    fun setUp() {
        mockkStatic(LIFECYCLE)
        every { any<PlayerRuntimeController>().releasePlayer(any(), any()) } just Runs
    }

    @After
    fun tearDown() = unmockkStatic(LIFECYCLE)

    private fun TestScope.film(away: Boolean = true) = mockk<PlayerRuntimeController>(relaxed = true).also {
        every { it.scope } returns backgroundScope
        every { it._uiState } returns MutableStateFlow(PlayerUiState())
        every { it.currentInternalPlayerEngine } returns InternalPlayerEngine.EXOPLAYER
        every { it.currentStreamUrl } returns "https://example.test/film"
        every { it._exoPlayer } returns player
        every { it.isInBackground } returns away
        every { it.pendingBackgroundCrashRecovery } returns false
        every { it.releaseDecoderOnBackground } returns false
    }

    @Test
    fun `standby frees the player and remembers the place`() = runTest {
        val film = film()
        val screenIsOn = MutableStateFlow(true)
        film.releaseInStandby(screenIsOn)
        runCurrent()
        verify(exactly = 0) { any<PlayerRuntimeController>().releasePlayer(any(), any()) }

        screenIsOn.value = false
        runCurrent()
        verify(exactly = 1) { film.releasePlayer(flushPlaybackState = false, keepTorrentStream = any()) }
        verify(exactly = 1) { film.backgroundCrashSavedPositionMs = 90_000L }
        verify(exactly = 1) { film.pendingBackgroundCrashRecovery = true }
    }

    @Test
    fun `a player back in front is left alone`() = runTest {
        film(away = false).releaseInStandby(MutableStateFlow(false))
        runCurrent()
        verify(exactly = 0) { any<PlayerRuntimeController>().releasePlayer(any(), any()) }
    }

    @Test
    fun `a video left open under another page gives up its player when another plays`() = runTest {
        val left = film()
        val next = film(away = false)
        left.takesOverFromLast()
        next.takesOverFromLast()
        verify(exactly = 1) { left.releasePlayer(flushPlaybackState = false, keepTorrentStream = any()) }
        verify(exactly = 1) { left.pendingBackgroundCrashRecovery = true }
        next.takesOverFromLast()
        verify(exactly = 0) { next.releasePlayer(any(), any()) }
    }
}
