package com.nuvio.tv.livetv.data

import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.LiveUserState
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.ondemand.OnDemandDatabase
import com.nuvio.tv.livetv.ondemand.OnDemandRepository
import com.nuvio.tv.livetv.sports.FollowedTeam
import com.nuvio.tv.livetv.sports.GameAlertPick
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.SportsPlaybackPolicy
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.SportsWatchRules
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A page switched off in Settings → Sidebar stops only what nothing else uses. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PagesInUseTest {
    private val settings = MutableStateFlow(LiveTvSettings())

    private val sportsPage = MutableStateFlow(true)
    private val sportsJson = MutableStateFlow<String?>(null)
    private val mine = MutableStateFlow<String?>(null)
    private val homeRows = MutableStateFlow<String?>(null)
    private val lists = MutableStateFlow(listOf(PlaylistSource(id = "a", name = "Mine", url = "http://example.invalid")))
    private val prefs = mockk<LiveTvPreferences> {
        every { this@mockk.settings } returns this@PagesInUseTest.settings
        every { userState } returns flowOf(LiveUserState())
        every { calendarPlans } returns flowOf("")
        every { playlists } returns lists
        every { sportsSettingsJson } returns sportsJson
        every { sportsMineJson } returns mine
        every { homeRowsJson } returns homeRows
        every { sportsShowInSidebar } returns sportsPage
        coEvery { sportsShowInSidebarNow() } answers { sportsPage.value }
    }
    private val team = SportsFollows(teams = listOf(FollowedTeam("nfl", "3", "Bears", "CHI", null, null)))

    @Test fun `a row added to Home stays while its page is off the menu`() {
        val rows = listOf(
            HomeLiveRow.channels("g"), HomeLiveRow.sports(), HomeLiveRow.vod("v"), HomeLiveRow.nuTube("n"),
            HomeLiveRow.music(), HomeLiveRow.downloads(), HomeLiveRow.recordings()
        )
        fun shown(s: LiveTvSettings) = rows.filter { it.staysOnHome(s) }.map { it.kind }
        val all = rows.map { it.kind }
        assertEquals(all, shown(LiveTvSettings()))
        // Every page of the menu, alone and with every other one: nuTube's and Music's rows don't depend on any.
        for (a in SideMenuPages.DEFAULT_ORDER) for (b in SideMenuPages.DEFAULT_ORDER) {
            val hidden = SideMenuPages.withHidden(SideMenuPages.withHidden("", a, true), b, true)
            assertEquals("$a and $b off", all, shown(LiveTvSettings(sideMenuHidden = hidden)))
        }
        assertEquals(all - HomeLiveRow.KIND_VOD, shown(LiveTvSettings(onDemandEnabled = false)))
        assertEquals(
            listOf(HomeLiveRow.KIND_NUTUBE, HomeLiveRow.KIND_MUSIC, HomeLiveRow.KIND_DOWNLOADS, HomeLiveRow.KIND_RECORDINGS),
            shown(LiveTvSettings(showInSidebar = false))
        )
    }

    @Test fun `Sports off goes on for Live TV, followed teams and a Home row`() = runBlocking {
        assertTrue(prefs.sportsInUse.first())
        sportsPage.value = false
        // Live TV on, with channels: the scores while watching.
        assertTrue(prefs.sportsInUse.first())
        lists.value = emptyList()
        assertFalse("no channels to show a score on", prefs.sportsInUse.first())
        lists.value = listOf(PlaylistSource(id = "a", name = "Mine", url = "http://example.invalid"))
        sportsJson.value = SportsSettings(scoreOnInfoBar = false, pinnedScores = false).toJson()
        assertFalse("scores in Live TV switched off too", prefs.sportsInUse.first())
        homeRows.value = HomeLiveRow.encode(listOf(HomeLiveRow.sports()))
        assertTrue("a Sports row on Home", prefs.sportsInUse.first())
        // Live TV off as well: nothing left, until a team is followed.
        settings.value = LiveTvSettings(showInSidebar = false)
        assertFalse(prefs.sportsInUse.first())
        mine.value = team.toJson()
        assertTrue("a followed team", prefs.sportsInUse.first())
        mine.value = SportsFollows(alertGames = listOf(GameAlertPick("g", "nfl", 1L))).toJson()
        assertTrue("score alerts for one game", prefs.sportsInUse.first())
        mine.value = null
        assertFalse(prefs.sportsInUse.first())
        sportsPage.value = true
        assertTrue("back on without a restart", prefs.sportsInUse.first())
    }

    @Test fun `with the Sports page off, games and scores still work where they are needed`() {
        val off = SportsSettings(showInSidebar = false)
        assertFalse(off.inUse)
        val needed = off.copy(stillNeeded = true)
        assertTrue(needed.inUse)
        assertFalse("never saved", needed.toJson().contains("stillNeeded"))
        val channel = LiveChannel("k", "a", "Mine", "One", null, null, null, "g", "g", 1, "http://example.invalid")
        fun rules(s: SportsSettings) = SportsWatchRules(LiveUserState(), LiveTvSettings(), s, emptySet(), emptySet())
        assertTrue(rules(needed).permits(channel))
        assertFalse(rules(off).permits(channel))
        val game = SportsEvent("g", "nfl", 1L, true, GameState.LIVE, "Game", null, null, null, null)
        assertEquals(setOf("nfl"), SportsPlaybackPolicy.requiredLeagues(needed, SportsFollows(), listOf(game), listOf("g"), 1L))
        assertEquals(emptySet<String>(), SportsPlaybackPolicy.requiredLeagues(off, SportsFollows(), listOf(game), listOf("g"), 1L))
    }

    @Test fun `Settings can always be reached`() {
        val hidden = setOf(SideMenuPages.SETTINGS)
        assertTrue(SideMenuPages.settingsInMenu(emptySet(), homeHidden = false))
        assertFalse("Home's gear opens it", SideMenuPages.settingsInMenu(hidden, homeHidden = false))
        assertTrue("no Home, no gear", SideMenuPages.settingsInMenu(hidden, homeHidden = true))
    }

    @Test fun `nuTube's and Music's own code never asks which pages are in the menu`() {
        val folders = listOf(File("src/main/java/com/nuvio/tv/youtube"), File("../music-tv/kotlin"))
        val switches = Regex("sideMenuHidden|SideMenuPages|staysOnHome")
        for (folder in folders) {
            val sources = folder.walkTopDown().onEnter { it.name != "build" }.filter { it.extension == "kt" || it.extension == "java" }.toList()
            assertTrue("$folder has sources", sources.isNotEmpty())
            assertEquals(emptyList<String>(), sources.filter { switches.containsMatchIn(it.readText()) }.map { it.path })
        }
    }

    @Test fun `Live TV off only keeps up to date for Sports or something already set`() = runBlocking {
        var recordings = false
        sportsPage.value = false
        val repository = mockk<LiveTvRepository>()
        every { repository.prefs } returns prefs
        every { repository.recordingsSet } returns { recordings }
        assertTrue(repository.inUse())
        settings.value = LiveTvSettings(showInSidebar = false)
        assertFalse(repository.inUse())
        recordings = true
        assertTrue(repository.inUse())
        recordings = false
        mine.value = team.toJson()
        assertTrue("a followed team's games need the channels", repository.inUse())
        assertTrue("from the start, for its reminders", repository.neededForWhatIsSet())
        mine.value = null
        sportsPage.value = true
        assertTrue(repository.inUse())
    }

    @Test fun `Live TV and Sports switched on again catch up without a restart`() = runBlocking {
        sportsPage.value = false
        settings.value = LiveTvSettings(showInSidebar = false)
        val repository = mockk<LiveTvRepository>(relaxed = true)
        every { repository.prefs } returns prefs
        every { repository.recordingsSet } returns { false }
        mockkStatic("com.nuvio.tv.livetv.data.LiveTvRepositoryGuideRangesKt")
        coEvery { repository.releaseOffScreenGuide() } returns Unit
        val following = launch(Dispatchers.Default) { repository.followPageSwitch() }
        delay(300)
        sportsPage.value = true
        verify(timeout = 3_000, exactly = 1) { repository.refreshIfStale() }
        sportsPage.value = false
        delay(300)
        settings.value = LiveTvSettings()
        verify(timeout = 3_000, exactly = 2) { repository.refreshIfStale() }
        following.cancel()
        unmockkStatic("com.nuvio.tv.livetv.data.LiveTvRepositoryGuideRangesKt")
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
