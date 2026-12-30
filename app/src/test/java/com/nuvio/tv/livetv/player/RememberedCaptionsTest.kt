package com.nuvio.tv.livetv.player

import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

/** Captions turned on or off on one channel count for the channels after it (Discord, Dec 30). */
class RememberedCaptionsTest {
    private var on = false
    private val told = mutableListOf<Boolean>()
    private val playback = mockk<LiveTvPlaybackController>(relaxed = true).also {
        every { it.captionsByDefault } answers { on }
        every { it.captionsByDefault = any() } answers { on = firstArg() }
        every { it.onCaptionsRemembered } returns { value -> told += value }
        every { it.currentChannel } returns null
    }

    @Test fun `each change is remembered once`() {
        val track = mockk<LiveTrackOption>(relaxed = true)
        playback.saveCaptionChoice(track)
        playback.saveCaptionChoice(track)
        playback.saveCaptionChoice(null)
        assertEquals(listOf(true, false), told)
        assertEquals(false, on)
    }
}
