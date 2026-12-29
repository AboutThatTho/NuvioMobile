package com.nuvio.tv.livetv.data

import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.LiveUserState
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.ondemand.OnDemandDatabase
import com.nuvio.tv.livetv.ondemand.OnDemandRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A page switched off in Settings → Sidebar does nothing in the background. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PagesInUseTest {
    private val settings = MutableStateFlow(LiveTvSettings())

    @Test fun `each Home row goes with its own page, and what was saved stays`() {
        val rows = listOf(
            HomeLiveRow.channels("g"), HomeLiveRow.sports(), HomeLiveRow.vod("v"), HomeLiveRow.nuTube("n"),
            HomeLiveRow.music(), HomeLiveRow.downloads(), HomeLiveRow.recordings()
        )
        fun shown(s: LiveTvSettings, sports: Boolean = true) = rows.filter { it.pageOn(s, sports) }.map { it.kind }
        val all = rows.map { it.kind }
        assertEquals(all, shown(LiveTvSettings()))
        assertEquals(all - HomeLiveRow.KIND_SPORTS, shown(LiveTvSettings(), sports = false))
        assertEquals(all - HomeLiveRow.KIND_VOD, shown(LiveTvSettings(onDemandEnabled = false)))
        assertEquals(all - HomeLiveRow.KIND_NUTUBE, shown(LiveTvSettings(sideMenuHidden = SideMenuPages.withHidden("", SideMenuPages.YOUTUBE, true))))
        assertEquals(all - HomeLiveRow.KIND_MUSIC, shown(LiveTvSettings(sideMenuHidden = SideMenuPages.withHidden("", SideMenuPages.MUSIC, true))))
        assertEquals(
            listOf(HomeLiveRow.KIND_NUTUBE, HomeLiveRow.KIND_MUSIC, HomeLiveRow.KIND_DOWNLOADS, HomeLiveRow.KIND_RECORDINGS),
            shown(LiveTvSettings(showInSidebar = false))
        )
    }

    @Test fun `Live TV off only keeps up to date for Sports or something already set`() = runBlocking {
        var recordings = false
        var sports = false
        val prefs = mockk<LiveTvPreferences> {
            every { this@mockk.settings } returns this@PagesInUseTest.settings
            every { userState } returns flowOf(LiveUserState())
            every { calendarPlans } returns flowOf("")
            coEvery { sportsShowInSidebarNow() } answers { sports }
        }
        val repository = mockk<LiveTvRepository>()
        every { repository.prefs } returns prefs
        every { repository.recordingsSet } returns { recordings }
        assertTrue(repository.inUse())
        settings.value = LiveTvSettings(showInSidebar = false)
        assertFalse(repository.inUse())
        recordings = true
        assertTrue(repository.inUse())
        recordings = false
        sports = true
        assertTrue(repository.inUse())
    }

    @Test fun `On Demand off downloads no catalog by itself`() = runBlocking {
        settings.value = LiveTvSettings(onDemandEnabled = false)
        val login = PlaylistSource(id = "a", name = "Mine", url = "http://example.invalid", xtreamServer = "http://example.invalid", xtreamUsername = "u", xtreamPassword = "p")
        assertTrue(login.hasVod && login.importVod)
        val database = OnDemandDatabase(RuntimeEnvironment.getApplication())
        val prefs = mockk<LiveTvPreferences>(relaxed = true) {
            every { this@mockk.settings } returns this@PagesInUseTest.settings
            every { playlists } returns flowOf(listOf(login))
        }
        mockkStatic("com.nuvio.tv.livetv.data.LiveTvPreferencesExtrasKt")
        try {
            coEvery { prefs.onDemandImportTimes() } returns emptyMap()
            coEvery { prefs.setOnDemandImportTime(any(), any()) } returns Unit
            val repository = OnDemandRepository(RuntimeEnvironment.getApplication(), database, prefs, mockk(relaxed = true), mockk(relaxed = true))
            repository.refresh(force = false)
            coVerify(exactly = 0) { prefs.setOnDemandImportTime(any(), any()) }
            // On again: the provider is asked (it can't be reached here, which is noted as a try).
            settings.value = LiveTvSettings()
            repository.refresh(force = false)
            coVerify(exactly = 1) { prefs.setOnDemandImportTime("a", any()) }
            // While the app runs on, it is due again a day after the last import.
            val day = 24 * 60 * 60_000L
            coEvery { prefs.onDemandImportTimes() } returns mapOf("a" to 1_000L)
            assertFalse(repository.catalogDue(now = day))
            assertTrue(repository.catalogDue(now = day + 1_000L))
        } finally {
            unmockkStatic("com.nuvio.tv.livetv.data.LiveTvPreferencesExtrasKt")
        }
    }
}
