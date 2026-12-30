package com.nuvio.tv.youtube

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a nuTube video from plain streams starts when it goes on partway. */
class NuTubeStartSourceTest {
    private var picture = PLACE
    private var buffered = 0L
    private val child = mockk<MediaPeriod>(relaxed = true) {
        every { readDiscontinuity() } returns C.TIME_UNSET
        every { getAdjustedSeekPositionUs(any(), any()) } answers { picture }
        every { bufferedPositionUs } answers { buffered }
        every { seekToUs(any()) } answers { firstArg() }
        every { selectTracks(any(), any(), any(), any(), any()) } answers { lastArg() }
    }

    private fun period(type: String = "video/x-vnd.on2.vp9", at: Long = PLACE, mayMove: Boolean = true) = NuTubeStartPeriod(child, mayMove).also { select(it, type, at) }

    private fun select(period: NuTubeStartPeriod, type: String, at: Long) {
        val track = mockk<ExoTrackSelection> { every { selectedFormat } returns Format.Builder().setSampleMimeType(type).build() }
        period.selectTracks(arrayOf(track), BooleanArray(1), arrayOfNulls<SampleStream>(1), BooleanArray(1), at)
    }

    @Test fun `it starts at the segment's first picture as soon as the index is there, once`() {
        val period = period()
        assertEquals(C.TIME_UNSET, period.readDiscontinuity())
        period.discardBuffer(PLACE, false)
        verify(exactly = 0) { child.discardBuffer(any(), any()) }
        picture = PLACE - 4_000_000
        assertEquals(picture, period.readDiscontinuity())
        verify { child.seekToUs(PLACE - 4_000_000) }
        assertEquals(C.TIME_UNSET, period.readDiscontinuity())
        period.discardBuffer(PLACE, false)
        verify { child.discardBuffer(PLACE, false) }
    }

    @Test fun `it stays where there is nothing to gain`() {
        picture = PLACE - 100_000
        assertEquals("a picture just before", C.TIME_UNSET, period().readDiscontinuity())
        picture = PLACE
        buffered = PLACE + 1
        val onPicture = period()
        assertEquals("a picture right there", C.TIME_UNSET, onPicture.readDiscontinuity())
        picture = PLACE - 4_000_000
        assertEquals(C.TIME_UNSET, onPicture.readDiscontinuity())
        assertEquals("from the beginning", C.TIME_UNSET, period(at = 0).readDiscontinuity())
        assertEquals("only sound", C.TIME_UNSET, period("audio/opus").readDiscontinuity())
        assertEquals("live", C.TIME_UNSET, period(mayMove = false).readDiscontinuity())
        verify(exactly = 0) { child.seekToUs(any()) }
    }

    @Test fun `captions picked before the first picture change nothing`() {
        val period = period()
        assertEquals(C.TIME_UNSET, period.readDiscontinuity())
        select(period, "video/avc", PLACE)
        picture = PLACE - 4_000_000
        assertEquals(picture, period.readDiscontinuity())
        select(period, "video/avc", PLACE)
        assertEquals("decided already", C.TIME_UNSET, period.readDiscontinuity())
    }

    @Test fun `a seek and another quality keep their own place`() {
        picture = PLACE - 4_000_000
        assertEquals(C.TIME_UNSET, period().also { it.seekToUs(PLACE) }.readDiscontinuity())
        assertEquals(C.TIME_UNSET, period().also { select(it, "video/avc", PLACE + 1_000_000) }.readDiscontinuity())
    }

    @Test fun `only nuTube's own videos`() {
        val source = mockk<MediaSource>(relaxed = true)
        assertTrue(NuTubeStartSource.of("http://127.0.0.1:4100/yt/abc.mpd", source) is NuTubeStartSource)
        assertSame(source, NuTubeStartSource.of("https://example.com/film.mpd", source))
    }

    private companion object { const val PLACE = 67_000_000L }
}
