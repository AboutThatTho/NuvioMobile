package com.nuvio.tv.livetv.player

import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Catch-up and recordings take the speed last picked for them; the live channel after them is at normal speed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ReplaySpeedTest {
    private val player = mockk<ExoPlayer>(relaxed = true)
    private val buffer = mockk<AdaptiveLiveBuffer>(relaxed = true)
    private var on = false
    private val playback = mockk<LiveTvPlaybackController>(relaxed = true).also {
        every { it._player } returns player
        every { it.replaySpeed } returns 1.5f
        every { it.adaptiveBuffer } returns buffer
        every { it.replaySpeedOn } answers { on }
        every { it.replaySpeedOn = any() } answers { on = firstArg() }
    }

    @Test fun `a replay is sped up and a live channel is not`() {
        playback.applyReplaySpeed(replay = true)
        playback.applyReplaySpeed(replay = false)
        playback.applyReplaySpeed(replay = true)
        verifyOrder {
            player.setPlaybackSpeed(1.5f)
            player.setPlaybackSpeed(1f)
            buffer.sourceChanged(newChannel = true)
            player.setPlaybackSpeed(1.5f)
        }
    }

    @Test fun `a live channel's own speed is left alone`() {
        playback.applyReplaySpeed(replay = false)
        verify(exactly = 0) { player.setPlaybackSpeed(any()) }
    }
}
