package com.nuvio.tv.youtube

import com.nuvio.tv.ui.screens.player.PLAYBACK_SPEEDS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The small window's picture waits a little ahead for the sound, instead of chasing it. */
class NuTubeWindowPictureTest {
    @Test fun `ahead it waits, beside it goes, behind it jumps`() {
        assertEquals(PictureStep.WAIT, pictureStep(sound = 10_000, picture = 11_000, soundPlays = true))
        assertEquals(PictureStep.GO, pictureStep(sound = 10_960, picture = 11_000, soundPlays = true))
        assertEquals(PictureStep.GO, pictureStep(sound = 11_300, picture = 11_000, soundPlays = true))
        assertEquals(PictureStep.JUMP, pictureStep(sound = 11_500, picture = 11_000, soundPlays = true))
    }

    @Test fun `sound sent back to an earlier place is followed there`() {
        assertEquals(PictureStep.JUMP, pictureStep(sound = 5_000, picture = 60_000, soundPlays = true))
    }

    @Test fun `with the sound paused the picture stands where it is`() {
        assertEquals(PictureStep.JUMP, pictureStep(sound = 10_000, picture = 11_000, soundPlays = false))
        assertEquals(PictureStep.GO, pictureStep(sound = 10_000, picture = 10_000, soundPlays = false))
    }

    /** A jump that takes [cost] ms to be ready, with the sound at [speed]: how long until the two run together. */
    private fun together(cost: Long, speed: Float = 1f): Long? {
        var now = cost
        var picture = nextLead(0L, speed)
        repeat(2_000) {
            val sound = (now * speed).toLong()
            when (pictureStep(sound, picture, true)) {
                PictureStep.GO -> return now
                PictureStep.WAIT -> now += 50
                PictureStep.JUMP -> { picture = sound + nextLead(cost, speed); now += cost }
            }
        }
        return null
    }

    @Test fun `it comes together however slow a jump is`() {
        for (cost in listOf(100L, 600L, 1_500L, 3_500L)) assertTrue("jumps of $cost ms", together(cost).let { it != null && it <= 8_000L })
        assertTrue(together(600L)!! <= 1_100L)
    }

    @Test fun `it comes together at every speed`() {
        for (speed in PLAYBACK_SPEEDS) for (cost in listOf(100L, 600L, 1_500L, 3_500L)) {
            assertTrue("jumps of $cost ms at ${speed}x", together(cost, speed).let { it != null && it <= 8_000L })
        }
    }
}
