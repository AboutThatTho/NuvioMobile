package com.nuvio.tv.livetv.ondemand

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.nuvio.tv.R
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.screens.player.AddonFilterChips
import com.nuvio.tv.ui.screens.player.filterByAddon
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.EntryPointAccessors
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The On Demand tab in the source list, in a language that has its own words for it (Spanish: "A la carta"). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es", application = LayoutTestApp::class)
class OnDemandGroupNameTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val addons = listOf("One", "Two").map { AddonStreams(it, null, emptyList()) }

    @After fun reset() {
        unmockkStatic(EntryPointAccessors::class)
        OnDemandStreams.tabPosition = "LAST"
    }

    /** The source list for a title your provider has one copy of, with the group called [shown] in the app's language. */
    private fun groups(shown: String): List<AddonStreams> = runBlocking {
        val context = mockk<Context>(relaxed = true)
        every { context.getString(R.string.iptv_od_streams_group) } returns shown
        val preferences = mockk<LiveTvPreferences>()
        every { preferences.settings } returns flowOf(LiveTvSettings(onDemandEnabled = true, onDemandInStreams = true))
        val repository = mockk<OnDemandRepository>(relaxed = true)
        coEvery { repository.contentReady() } returns true
        coEvery { repository.sourcesFor(any(), any(), any(), any(), any(), any(), any()) } returns
            listOf(OnDemandRepository.OnDemandSource("Copy", "http://provider.invalid/1.mp4", emptyMap(), title = "Example"))
        val tmdb = mockk<TmdbService>()
        coEvery { tmdb.ensureTmdbId(any(), any(), any()) } returns null
        val entry = mockk<OnDemandEntryPoint>()
        every { entry.liveTvPreferences() } returns preferences
        every { entry.onDemandRepository() } returns repository
        every { entry.tmdbService() } returns tmdb
        mockkStatic(EntryPointAccessors::class)
        every { EntryPointAccessors.fromApplication(any<Context>(), OnDemandEntryPoint::class.java) } returns entry
        val result = OnDemandStreams.withOnDemand(context, flowOf(NetworkResult.Success(addons)), "movie", "tt1", null, null, "Example", null).last()
        (result as NetworkResult.Success).data
    }

    @Test fun `in every language the group and its copies go by the same name`() {
        for (shown in listOf("Words of another language", OnDemandStreams.GROUP_NAME)) {
            val group = groups(shown).single { it.streams.isNotEmpty() }
            assertEquals(shown, group.streams.single().addonName, group.addonName)
            assertEquals("the tab lists its copies", group.streams, groups(shown).flatMap { it.streams }.filterByAddon(group.addonName))
        }
    }

    @Test fun `in every language the tab goes where it is set to`() {
        val places = mapOf("FIRST" to 0, "AFTER_FIRST" to 1, "LAST" to 2)
        for ((position, index) in places) {
            OnDemandStreams.tabPosition = position
            val ordered = StreamAutoPlaySelector.orderAddonStreams(groups("Words of another language"), listOf("One", "Two"))
            assertEquals(position, index, ordered.indexOfFirst { it.streams.isNotEmpty() })
        }
    }

    @Test fun `the tab is drawn in the app's language and still picks the group`() {
        var picked: String? = null
        lateinit var shown: String
        compose.setContent {
            shown = androidx.compose.ui.res.stringResource(R.string.iptv_od_streams_group)
            NuvioTheme { AddonFilterChips(addons = listOf("One", OnDemandStreams.GROUP_NAME), selectedAddon = OnDemandStreams.GROUP_NAME, onAddonSelected = { picked = it }) }
        }
        compose.waitForIdle()
        assertNotEquals("Spanish has its own words", OnDemandStreams.GROUP_NAME, shown)
        compose.onAllNodesWithText(shown, useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodesWithText(OnDemandStreams.GROUP_NAME, useUnmergedTree = true).assertCountEquals(0)
        assertEquals("drawing it picks nothing", null, picked)
    }
}
