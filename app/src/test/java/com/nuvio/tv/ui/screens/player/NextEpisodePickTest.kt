package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NextEpisodePickTest {

    private fun link(addon: String, name: String, group: String? = null, file: String? = null) = Stream(
        name = name, title = null, description = null, url = "https://$addon.example/${name.hashCode()}.mkv", ytId = null, infoHash = null,
        fileIdx = null, externalUrl = null, addonName = addon, addonLogo = null,
        behaviorHints = StreamBehaviorHints(notWebReady = null, bingeGroup = group, countryWhitelist = null, proxyHeaders = null, filename = file)
    )

    private val found = listOf(
        AddonStreams("One", null, listOf(link("One", "2160p WEB-DL"), link("One", "720p", group = "one|720"))),
        AddonStreams("Two", null, listOf(link("Two", "1080p WEB-DL", file = "Show.S01E02.1080p.mkv")))
    )

    private fun pick(settings: PlayerSettings, watched: String? = null, group: String? = null, file: String? = null) =
        nextEpisodePick(found, settings, setOf("One", "Two"), listOf("One", "Two"), watched, group, file)?.name

    private val first = PlayerSettings(streamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM)

    @Test fun theSameReleaseComesFirst() = assertEquals("720p", pick(first, watched = "Two", group = "one|720"))
    @Test fun thenTheAddonBeingWatched() = assertEquals("1080p WEB-DL", pick(first, watched = "Two", file = "Show.S01E02.1080p.mkv"))
    @Test fun thenTheOrdinaryPick() = assertEquals("2160p WEB-DL", pick(first))
    @Test fun nothingWhereTheListIsShown() = assertNull(
        pick(PlayerSettings(streamAutoPlayMode = StreamAutoPlayMode.MANUAL, streamAutoPlayNextEpisodeEnabled = false, streamAutoPlayPreferBingeGroupForNextEpisode = false))
    )
}
