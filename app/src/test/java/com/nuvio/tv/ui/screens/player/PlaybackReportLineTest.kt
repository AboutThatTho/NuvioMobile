package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.livetv.model.ReportShortener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackReportLineTest {
    private fun line(openMs: Long = 6_720_000, shown: Boolean = true, waits: Int? = 2, error: String? = null) = playbackReportLine(
        kind = "link", player = "ExoPlayer", video = "3840x2160 video/hevc c2.mtk.hevc.decoder", openMs = openMs, shown = shown,
        waits = waits, waitedMs = 8_250, droppedFrames = 14, soundGaps = 0, error = error, memory = "app 210 of 512 MB"
    )

    @Test
    fun `says how the video went`() = assertEquals(
        "Playback: link in ExoPlayer, 3840x2160 video/hevc c2.mtk.hevc.decoder, open 112 min, " +
            "2 stops to load (skips count), 8.3 s together, 14 frames dropped, app 210 of 512 MB",
        line()
    )

    @Test
    fun `one closed at once has no line, one that never started does`() {
        assertNull(line(openMs = 2_000, shown = false))
        assertTrue(line(openMs = 20_000, shown = false)!!.contains("never showed a picture"))
        assertTrue(line(openMs = 2_000, shown = false, error = "ERROR_CODE_IO_BAD_HTTP_STATUS")!!.contains("BAD_HTTP_STATUS"))
    }

    @Test
    fun `two videos stay two lines in the short report, and the last one is kept when it is cut`() {
        val both = ReportShortener.shorten("Build", listOf("+10.0s  ${line()}", "+20.0s  ${line(waits = 9)}"), 1_900)
        assertTrue(both.contains("2 stops") && both.contains("9 stops"))
        val cut = ReportShortener.shorten("Build", listOf("+10.0s  ${line()}", "+20.0s  ${line(waits = 9)}") + List(30) { "+3$it.0s  Guide ready in ${it}s part ${"x".repeat(it)}" }, 500)
        assertTrue(cut.contains("9 stops"))
    }
}
