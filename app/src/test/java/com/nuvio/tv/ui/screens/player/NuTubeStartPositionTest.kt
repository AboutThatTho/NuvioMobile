package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where the player starts a nuTube video that got new links. */
class NuTubeStartPositionTest {
    @Test fun `it starts where the video stopped`() {
        assertEquals(47_341L, nuTubeStartPosition("abc", 47_341L))
    }

    @Test fun `a video with no place to go to, and any other stream, starts as before`() {
        assertNull(nuTubeStartPosition("abc", null))
        assertNull(nuTubeStartPosition("abc", 0L))
        assertNull(nuTubeStartPosition(null, 47_341L))
    }
}
