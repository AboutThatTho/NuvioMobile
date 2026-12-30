package com.nuvio.tv.livetv.ondemand

import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.EarlyAutoPlay
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.sync.SyncPart
import com.nuvio.tv.livetv.sync.SyncParts
import com.nuvio.tv.settings.sharing.SharingCatalog
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnDemandFirstTest {
    private fun stream(addon: String, name: String, file: String) = Stream(name, file, null, "https://$addon.test/$file", null, null, null, null, null, addon, null)
    private val sharp = stream("One", "[RD+] One", "Movie.2024.2160p.WEB-DL.DDP5.1.HEVC-FLUX.mkv")
    private val copy = stream(OnDemandStreams.GROUP_NAME, "On Demand", "Movie.2024.720p.mkv").copy(url = "https://provider.test/movie.mkv")
    private val found = listOf(AddonStreams("One", null, listOf(sharp)), AddonStreams(OnDemandStreams.GROUP_NAME, null, listOf(copy)))

    @Before fun on() { OnDemandFirst.on = true; OnDemandStreams.autoPlayAllowed = true }
    @After fun off() { OnDemandFirst.on = false; OnDemandStreams.autoPlayAllowed = false }

    private fun play(streams: List<Stream>, mode: StreamAutoPlayMode, lastRelease: String? = null) = StreamAutoPlaySelector.selectAutoPlayStream(
        streams = streams, mode = mode, regexPattern = "2160p", source = StreamAutoPlaySource.INSTALLED_ADDONS_ONLY,
        installedAddonNames = setOf("One"), selectedAddons = setOf("One"), selectedPlugins = emptySet(),
        preferredBingeGroup = lastRelease, preferBingeGroupInSelection = lastRelease != null
    )

    @Test fun `the provider's copy goes before a sharper source, a narrower scope and the last release`() {
        for (mode in listOf(StreamAutoPlayMode.FIRST_STREAM, StreamAutoPlayMode.QUALITY_RANK, StreamAutoPlayMode.REGEX_MATCH)) {
            assertEquals("$mode", copy, play(listOf(sharp, copy), mode))
        }
        val same = sharp.copy(behaviorHints = com.nuvio.tv.domain.model.StreamBehaviorHints(null, "last", null, null))
        assertEquals(copy, play(listOf(same, copy), StreamAutoPlayMode.QUALITY_RANK, lastRelease = "last"))
    }

    @Test fun `without a copy, and with the switch off, the other sources are picked as always`() {
        assertEquals(sharp, play(listOf(sharp), StreamAutoPlayMode.QUALITY_RANK))
        assertNull(play(listOf(sharp, copy), StreamAutoPlayMode.MANUAL))
        off()
        assertEquals(sharp, play(listOf(sharp, copy), StreamAutoPlayMode.QUALITY_RANK))
    }

    @Test fun `play starts the moment the copy is there`() = runTest {
        EarlyAutoPlay.awaitGoodSource(10_000, PlayerSettings(streamAutoPlayMode = StreamAutoPlayMode.QUALITY_RANK), { listOf("One") }) { found }
        assertTrue("waited $currentTime ms", currentTime <= 400)
    }

    @Test fun `the copy is offered before any add-on has answered`() = runTest {
        val waiting = OnDemandStreams.combineResults(flowOf(NetworkResult.Loading), flowOf(listOf(copy) to "FIRST")) {}.single()
        assertEquals(NetworkResult.Success(listOf(AddonStreams(OnDemandStreams.GROUP_NAME, null, listOf(copy)))), waiting)
        off()
        assertEquals(NetworkResult.Loading, OnDemandStreams.combineResults(flowOf(NetworkResult.Loading), flowOf(listOf(copy) to "FIRST")) {}.single())
    }

    @Test fun `the switch stands for the settings it replaces`() {
        val off = LiveTvSettings(onDemandInStreams = false, onDemandStreamsPosition = "LAST")
        assertFalse(off.offersOnDemand)
        val on = off.copy(onDemandFirst = true, onDemandEnabled = true)
        assertTrue(on.offersOnDemand)
        assertEquals("FIRST", on.onDemandTab)
        assertFalse(on.copy(onDemandEnabled = false).offersOnDemand)
    }

    @Test fun `this beta's new settings go to other devices and into the backups`() {
        for (id in listOf("live/on_demand_first", "live/channels_ahead", "live/channel_backups", "profile:layout_settings/continue_watching_pinned", "profile:player_settings/stream_list_sort", "profile:player_settings/stream_list_words")) {
            val field = SharingCatalog.byId.getValue(id)
            assertTrue(id, field.defaultSync && !field.ownerManaged)
        }
        assertEquals(SyncPart.BEHAVIOR, SyncParts.partOf("on_demand_first"))
        assertEquals(SyncPart.BEHAVIOR, SyncParts.partOf("channels_ahead"))
    }

    @Test fun `both Live TV switches leave this device and arrive on another`() {
        com.nuvio.tv.settings.sharing.SharingPolicy.install(null) { true }
        val parts = com.nuvio.tv.livetv.sync.SyncParts(io.mockk.mockk(relaxed = true) { io.mockk.every { getBoolean(any(), any()) } answers { secondArg() } })
        fun setup(on: Boolean) = org.json.JSONObject().apply {
            for (key in listOf("on_demand_first", "channels_ahead")) put(key, org.json.JSONObject().put("t", "b").put("v", on))
        }
        val sent = parts.strip(setup(true))
        val arrived = parts.keep(sent, setup(false))
        for (key in listOf("on_demand_first", "channels_ahead")) {
            assertTrue("$key is sent", sent.getJSONObject(key).getBoolean("v"))
            assertTrue("$key arrives", arrived.getJSONObject(key).getBoolean("v"))
        }
    }
}
