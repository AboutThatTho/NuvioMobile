package com.nuvio.tv.livetv.mui

import org.junit.Assert.assertEquals
import org.junit.Test

class ShowRecordingTest {
    @Test
    fun `the row says what choosing it does`() {
        assertEquals(ShowRecording.RUNNING, ShowRecording.of(live = true, channelRecording = true, scheduled = true))
        // The channel records what is on now; a later show isn't being recorded by that.
        assertEquals(ShowRecording.NONE, ShowRecording.of(live = false, channelRecording = true, scheduled = false))
        assertEquals(ShowRecording.SET, ShowRecording.of(live = false, channelRecording = true, scheduled = true))
        assertEquals(ShowRecording.NONE, ShowRecording.of(live = true, channelRecording = false, scheduled = false))
    }
}
