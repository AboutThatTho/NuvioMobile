package com.nuvio.tv.core.player

import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import org.junit.Assert.assertEquals
import org.junit.Test

class WholeSeasonFilesTest {
    private var n = 0

    private fun link(filename: String, gb: Double) = Stream(
        name = "[TB+] Torrentio\n1080p", title = "$filename\n\uD83D\uDC64 3 \uD83D\uDCBE $gb GB", description = null, url = "https://example.com/${n++}",
        ytId = null, infoHash = null, fileIdx = null, externalUrl = null,
        behaviorHints = StreamBehaviorHints(
            notWebReady = null, bingeGroup = null, countryWhitelist = null, proxyHeaders = null, filename = filename, videoSize = (gb * 1_000_000_000).toLong()
        ),
        addonName = "Torrentio TB", addonLogo = null
    )

    private val proper = listOf(
        link("Bluey.S01E01.1080p.WEB.h264-SALT.mkv", 0.455), link("Bluey.S01E01.The.Magic.Xylophone.1080p.WEB-DL.H.264-OzW.mkv", 0.2),
        link("Bluey S01E01 1080p DSNP WEB-DL DDP5 1 H 264 DUAL-BiOMA.mkv", 0.19), link("Bluey.2018.S01E01.1080p.WebRip.X264.mp4", 0.141)
    )

    private fun last(links: List<Stream>) = StreamQualityRank.rank(links).last()

    @Test
    fun `a season in one file goes last though it is named as the first episode`() {
        val season = link("Bluey.S01E01.Kouzelny.xylofon.1080p.WEB-DL.x264-CZ_SK_EN (2).mp4", 19.81)
        assertEquals(season, last(listOf(season) + proper))
    }

    @Test
    fun `a file named after a season or a run of episodes goes last`() {
        listOf("Bluey.S01.1080p.WEB-DL.H.264-FLUX.mkv", "Bluey.Season.1.1080p.WEB-DL.mkv", "Bluey.S01E01-E52.1080p.WEB-DL.H.264-FLUX.mkv").forEach {
            val season = link(it, 1.5)
            assertEquals(it, season, last(listOf(season) + proper))
        }
    }

    @Test
    fun `a Remux, a 4K copy and a double episode are left alone`() {
        val fine = listOf(
            link("Show.S01E01.1080p.BluRay.REMUX.AVC-GRP.mkv", 4.0), link("Show.S01E01.2160p.BluRay.REMUX.HEVC-GRP.mkv", 9.0),
            link("Show.S01E01-E02.1080p.WEB-DL.H.264-GRP.mkv", 0.9), link("Show.S01E01-1080p.WEB-DL.mkv", 0.5)
        )
        assertEquals(emptySet<Int>(), found(proper + fine))
    }

    @Test
    fun `films are never looked at`() {
        val films = listOf(link("Open.Season.2.2008.1080p.BluRay.mkv", 40.0)) + (1..4).map { link("Film.$it.2008.1080p.WEB-DL.mkv", 0.7) }
        assertEquals(emptySet<Int>(), found(films))
    }

    private fun found(links: List<Stream>) = WholeSeasonFiles.find(links, links.map { com.nuvio.tv.core.debrid.DirectDebridStreamFilter.factsFor(it, QualityRules.DEFAULT) })
}
