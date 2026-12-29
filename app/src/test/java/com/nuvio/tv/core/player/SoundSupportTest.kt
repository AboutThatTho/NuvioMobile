package com.nuvio.tv.core.player

import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.core.player.SoundSupport.Fit
import com.nuvio.tv.core.player.SoundSupport.Format
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.domain.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundSupportTest {
    private val soundbar = setOf(Format.DD, Format.DD_PLUS)

    private fun stream(file: String) = Stream(name = "Addon", title = file, description = null, url = "https://example.com/$file", ytId = null,
        infoHash = null, fileIdx = null, externalUrl = null, behaviorHints = null, addonName = "Addon", addonLogo = null)

    private fun facts(file: String) = DirectDebridStreamFilter.factsFor(stream(file), QualityRules.DEFAULT)

    private fun fit(file: String, direct: Set<Format> = soundbar, appDecodes: Boolean = true) = SoundSupport.fit(facts(file), direct, appDecodes)

    @Test
    fun `a name says whether the sound can be played here`() {
        assertEquals(Fit.DIRECT, fit("Film.2024.2160p.WEB-DL.DDP5.1.Atmos.HEVC-FLUX.mkv"))
        assertEquals(Fit.DECODED, fit("Film.2024.2160p.BluRay.REMUX.TrueHD.7.1.Atmos-FraMeSToR.mkv"))
        assertEquals(Fit.SILENT, fit("Film.2024.2160p.BluRay.REMUX.TrueHD.7.1.Atmos-FraMeSToR.mkv", appDecodes = false))
        assertEquals("DTS-HD's plain part plays", Fit.DIRECT, fit("Film.2024.1080p.BluRay.DTS-HD MA.5.1.mkv", setOf(Format.DTS)))
        assertEquals(Fit.DIRECT, fit("Film.2024.1080p.WEB-DL.AAC.mkv", emptySet(), appDecodes = false))
        assertNull(fit("Film.2024.1080p.WEB-DL.mkv", emptySet(), appDecodes = false))
        assertEquals("Atmos on a disc is TrueHD", Fit.DECODED, fit("Film.2024.2160p.BluRay.REMUX.Atmos.mkv"))
        assertEquals("Atmos from a service is Dolby Digital Plus", Fit.DIRECT, fit("Film.2024.2160p.WEB-DL.Atmos.mkv"))
    }

    @Test
    fun `sound counts between like sources but not against a sharper picture`() {
        fun score(file: String, sound: Fit?) = DeviceMatchScore.score(stream(file), facts(file), sound)
        val dolby = score("Film.2024.1080p.WEB-DL.DDP5.1.H.264-FLUX.mkv", Fit.DIRECT)
        val dts = score("Film.2024.1080p.WEB-DL.DTS.H.264-FLUX.mkv", Fit.DECODED)
        assertTrue(dolby > dts)
        assertTrue(score("Film.2024.1080p.WEB-DL.DTS.H.264-FLUX.mkv", Fit.DECODED) > score("Film.2024.720p.WEB-DL.DDP5.1.H.264-FLUX.mkv", Fit.DIRECT))
    }

    @Test
    fun `Manual never opens the last link by itself`() {
        fun settings(mode: StreamAutoPlayMode, reuse: Boolean) = PlayerSettings(streamAutoPlayMode = mode, streamReuseLastLinkEnabled = reuse)
        assertFalse(StreamAutoPlayPolicy.reusesLastLink(settings(StreamAutoPlayMode.MANUAL, true)))
        assertFalse(StreamAutoPlayPolicy.isEffectivelyEnabled(settings(StreamAutoPlayMode.MANUAL, true)))
        assertTrue(StreamAutoPlayPolicy.reusesLastLink(settings(StreamAutoPlayMode.QUALITY_RANK, true)))
        assertFalse(StreamAutoPlayPolicy.reusesLastLink(settings(StreamAutoPlayMode.QUALITY_RANK, false)))
    }
}
