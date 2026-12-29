package com.nuvio.tv.music

import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Previous and Next in the notification shade. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MusicSessionPlayerTest {
    private val one = mockk<Player>(relaxed = true) {
        every { availableCommands } returns Player.Commands.Builder().addAll(Player.COMMAND_PLAY_PAUSE, Player.COMMAND_SEEK_TO_PREVIOUS).build()
    }
    private val asked = mutableListOf<String>()
    private var queue = true
    private val shown = MusicSessionPlayer(one, { queue }, { asked += "next" }, { asked += "previous" })

    @Test fun `with one song in the player both are offered, and move through the queue`() {
        assertTrue(shown.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(shown.availableCommands.contains(Player.COMMAND_PLAY_PAUSE))
        shown.seekToNext()
        shown.seekToPrevious()
        assertEquals(listOf("next", "previous"), asked)
        verify(exactly = 0) { one.seekToPrevious() }
    }

    @Test fun `a nuTube video's sound has neither`() {
        queue = false
        assertFalse(shown.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertFalse(shown.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertTrue(shown.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
    }
}
