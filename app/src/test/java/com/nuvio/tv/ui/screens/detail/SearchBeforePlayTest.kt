package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchBeforePlayTest {
    private val rules = DebridStreamPreferences()

    private fun testStream(title: String, addonName: String = "Torrentio") = Stream(
        name = addonName,
        title = title,
        description = null,
        url = "https://example.com/video.mkv",
        ytId = null,
        infoHash = null,
        fileIdx = null,
        externalUrl = null,
        behaviorHints = null,
        addonName = addonName,
        addonLogo = null
    )

    @Test
    fun `describeSource shows HDR10+ instead of filter tag HDR Only`() {
        val result = describeSource(testStream("Movie.2026.2160p.WEB-DL.HDR10+.HEVC.mkv"), rules)
        assertEquals("2160p · HDR10+ · HEVC · Torrentio", result)
    }

    @Test
    fun `describeSource shows HDR10 instead of filter tag HDR Only`() {
        val result = describeSource(testStream("Movie.2026.2160p.WEB-DL.HDR10.HEVC.mkv"), rules)
        assertEquals("2160p · HDR10 · HEVC · Torrentio", result)
    }

    @Test
    fun `describeSource shows HLG instead of generic HDR or HDR Only`() {
        val result = describeSource(testStream("Movie.2026.2160p.WEB-DL.HLG.HEVC.mkv"), rules)
        assertEquals("2160p · HLG · HEVC · Torrentio", result)
    }

    @Test
    fun `describeSource shows HDR instead of filter tag HDR Only`() {
        val result = describeSource(testStream("Movie.2026.2160p.WEB-DL.HDR.HEVC.mkv"), rules)
        assertEquals("2160p · HDR · HEVC · Torrentio", result)
    }

    @Test
    fun `describeSource shows Dolby Vision instead of filter tag DV Only`() {
        val result = describeSource(testStream("Movie.2026.2160p.WEB-DL.DV.HEVC.mkv"), rules)
        assertEquals("2160p · Dolby Vision · HEVC · Torrentio", result)
    }

    @Test
    fun `describeSource shows DV and HDR10+ when Dolby Vision and HDR10+ are present`() {
        val result = describeSource(testStream("Movie.2026.2160p.WEB-DL.DV.HDR10+.HEVC.mkv"), rules)
        assertEquals("2160p · DV · HDR10+ · HEVC · Torrentio", result)
    }

    @Test
    fun `describeSource shows DV and HDR10 when Dolby Vision and HDR10 are present`() {
        val result = describeSource(testStream("Movie.2026.2160p.WEB-DL.DV.HDR10.HEVC.mkv"), rules)
        assertEquals("2160p · DV · HDR10 · HEVC · Torrentio", result)
    }

    @Test
    fun `describeSource shows DV and HLG when Dolby Vision and HLG are present`() {
        val result = describeSource(testStream("Movie.2026.2160p.WEB-DL.DV.HLG.HEVC.mkv"), rules)
        assertEquals("2160p · DV · HLG · HEVC · Torrentio", result)
    }

    @Test
    fun `describeSource shows DV and HDR when Dolby Vision and generic HDR are present`() {
        val result = describeSource(testStream("Movie.2026.2160p.WEB-DL.DV.HDR.HEVC.mkv"), rules)
        assertEquals("2160p · DV · HDR · HEVC · Torrentio", result)
    }

    @Test
    fun `describeSource omits SDR`() {
        val result = describeSource(testStream("Movie.2026.1080p.WEB-DL.SDR.HEVC.mkv"), rules)
        assertEquals("1080p · HEVC · Torrentio", result)
    }
}
