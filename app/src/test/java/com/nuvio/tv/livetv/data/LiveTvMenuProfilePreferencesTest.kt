package com.nuvio.tv.livetv.data

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.mobile.OwnMenu
import com.nuvio.tv.mobile.PhoneOwnMenu
import com.nuvio.vpn.android.VpnBackup
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Sidebar choices are kept per profile: one profile's menu never changes another's. */
class LiveTvMenuProfilePreferencesTest {
    private lateinit var tempDir: File
    private lateinit var preferences: LiveTvPreferences
    private lateinit var activeProfile: MutableStateFlow<Int>

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("live_tv_menu_profile_prefs_test").toFile()
        val context = mockk<Context>(relaxed = true) {
            every { applicationContext } returns this
            every { filesDir } returns tempDir
            every { getExternalFilesDir(any()) } returns null
        }
        activeProfile = MutableStateFlow(1)
        val profileManager = mockk<ProfileManager> {
            every { activeProfileId } returns this@LiveTvMenuProfilePreferencesTest.activeProfile
            every { profiles } returns MutableStateFlow(
                listOf(
                    UserProfile(1, "Primary", "#1E88E5"),
                    UserProfile(2, "Second", "#43A047"),
                    UserProfile(3, "Third", "#FB8C00")
                )
            )
        }
        preferences = LiveTvPreferences(context, profileManager, mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true) { every { changes } returns kotlinx.coroutines.flow.flowOf(Unit) }, sharingNative = io.mockk.mockk(relaxed = true))
        mockkStatic(VpnBackup::class)
        every { VpnBackup.prepareExport(any<Context>(), null) } returns "{\"version\":1,\"profiles\":[]}"
        every { VpnBackup.restoreSetup(any<Context>(), any<String>()) } just Runs
    }

    @Test
    fun sportsOnlySyncAndHistory() = runTest {
        val source = com.nuvio.tv.livetv.model.PlaylistSource("evt", "Events", "https://example.invalid/events", sportsOnly = true)
        preferences.updatePlaylists { listOf(source) }
        assertTrue(preferences.currentPlaylists().single().sportsOnly)
        preferences.recordWatched("main|abc|ABC")
        preferences.recordWatched("evt|espn|ESPN")
        assertEquals("main|abc|ABC", preferences.userState.first().lastChannelKey)
        val saved = preferences.exportForSync()
        assertTrue(org.json.JSONArray(saved.getJSONObject("playlists").getString("v")).getJSONObject(0).getBoolean("sportsOnly"))
        preferences.updatePlaylists { listOf(source.copy(sportsOnly = false)) }
        assertFalse(preferences.currentPlaylists().single().sportsOnly)
        preferences.importFromSync(saved)
        assertTrue(preferences.currentPlaylists().single().sportsOnly)
    }

    @Test
    fun `a backup does not become the channel to go back to`() = runTest {
        preferences.recordWatched("main|x|X")
        preferences.recordWatched("main|a|A")
        // A won't play and its backup B takes over, then B's own backup C.
        preferences.recordWatched("main|b|B", backupOf = "main|a|A")
        preferences.recordWatched("main|c|C", backupOf = "main|b|B")
        var state = preferences.userState.first()
        assertEquals("main|c|C", state.lastChannelKey)
        assertEquals("main|x|X", state.previousChannelKey)
        // A channel picked by hand is a change of channel as before.
        preferences.recordWatched("main|d|D")
        state = preferences.userState.first()
        assertEquals("main|d|D", state.lastChannelKey)
        assertEquals("main|c|C", state.previousChannelKey)
    }

    @After
    fun tearDown() {
        // Stop its stores and background jobs first: left running, they kept its files open (Windows can't delete
        // or replace an open file) and slowed the next test.
        kotlinx.coroutines.runBlocking { preferences.close() }
        unmockkStatic(VpnBackup::class)
        (1..3).forEach(PhoneOwnMenu::drop)
        PhoneOwnMenu.shown = null
        tempDir.deleteRecursively()
    }

    @Test
    fun `a phone's own menu never reaches the launcher, and switching back takes the launcher's`() = runTest {
        preferences.updateSettings { it.copy(sideMenuOrder = "HOME,SPORTS", openOn = "HOME", showChannelLogos = true) }
        val launcher = preferences.exportForSync().toString()
        PhoneOwnMenu.start(1, OwnMenu(sports = true).from(preferences.currentSettings()))
        assertEquals("HOME,SPORTS", preferences.currentSettings().sideMenuOrder)

        preferences.updateSettings { it.copy(openOn = "YOUTUBE", sideMenuOrder = "YOUTUBE,HOME", showInSidebar = false, onDemandEnabled = false) }
        preferences.setSportsShowInSidebar(false)
        assertEquals("YOUTUBE", preferences.currentSettings().openOn)
        assertFalse(preferences.currentSettings().showInSidebar)
        assertFalse(preferences.sportsShowInSidebarNow())
        assertEquals(launcher, preferences.exportForSync().toString())

        // Other settings are still shared, and leave both menus alone.
        preferences.updateSettings { it.copy(showChannelLogos = false) }
        preferences.editSportsSettings { SportsSettings.fromJson(it).copy(hideScores = true, showInSidebar = false).toJson() }
        val shared = preferences.exportForSync()
        assertFalse(shared.getJSONObject("show_channel_logos").getBoolean("v"))
        assertEquals("HOME", shared.getJSONObject("open_on").getString("v"))
        val sports = SportsSettings.fromJson(shared.getJSONObject("sports").getString("v"))
        assertTrue(sports.hideScores && sports.showInSidebar)
        assertEquals("YOUTUBE", preferences.currentSettings().openOn)

        // The launcher changes its menu: the phone keeps its own until it is switched back.
        shared.getJSONObject("open_on").put("v", "MUSIC")
        preferences.importFromSync(shared)
        assertEquals("YOUTUBE", preferences.currentSettings().openOn)
        activeProfile.value = 2
        assertEquals("MUSIC", preferences.currentSettings().openOn)
        activeProfile.value = 1
        PhoneOwnMenu.follow(1)
        assertEquals("MUSIC", preferences.currentSettings().openOn)
        assertEquals("HOME,SPORTS", preferences.currentSettings().sideMenuOrder)
        assertTrue(preferences.currentSettings().showInSidebar && preferences.currentSettings().onDemandEnabled)
        assertTrue(preferences.sportsShowInSidebarNow())
    }

    @Test
    fun `a phone's first change to its menu stays on the phone, other settings don't`() = runTest {
        preferences.updateSettings { it.copy(sideMenuOrder = "HOME,SPORTS") }
        PhoneOwnMenu.shown = 1 to OwnMenu(sports = true).from(preferences.currentSettings())
        preferences.updateSettings { it.copy(showChannelLogos = !it.showChannelLogos) }
        assertEquals(null, PhoneOwnMenu.of(1))
        val launcher = preferences.exportForSync().toString()

        preferences.updateSettings { it.copy(sideMenuOrder = "SPORTS,HOME") }
        assertEquals("SPORTS,HOME", preferences.currentSettings().sideMenuOrder)
        assertEquals("SPORTS,HOME", PhoneOwnMenu.of(1)?.order)
        assertEquals(launcher, preferences.exportForSync().toString())
    }

    @Test
    fun `a phone set to follow the launcher shares its changes`() = runTest {
        PhoneOwnMenu.shown = 1 to OwnMenu()
        PhoneOwnMenu.follow(1)
        PhoneOwnMenu.startNew(1, OwnMenu())
        preferences.updateSettings { it.copy(openOn = "MUSIC") }
        assertEquals(null, PhoneOwnMenu.of(1))
        assertEquals("MUSIC", preferences.exportForSync().getJSONObject("open_on").getString("v"))
    }

    @Test
    fun `a new phone takes the synced menu once, then keeps its own`() = runTest {
        preferences.updateSettings { it.copy(openOn = "MUSIC") }
        val synced = MutableStateFlow(false)
        val layout = io.mockk.mockk<com.nuvio.tv.data.local.LayoutPreferenceDataStore> {
            every { discoverLocation } returns MutableStateFlow(com.nuvio.tv.domain.model.DiscoverLocation.IN_SIDEBAR)
        }
        val watch = launch { com.nuvio.tv.mobile.watchNewMenus(preferences, layout, MutableStateFlow(emptyList()), synced) }
        withContext(Dispatchers.Default) { withTimeout(10_000) { while (PhoneOwnMenu.shown == null) delay(20) } }
        assertEquals(null, PhoneOwnMenu.of(1))

        preferences.updateSettings { it.copy(sideMenuFit = false) } // On this phone, before any sync
        assertEquals(false, PhoneOwnMenu.of(1)?.fit)
        PhoneOwnMenu.drop(1)

        val tv = preferences.exportForSync()
        tv.put("side_menu_order", org.json.JSONObject(tv.getJSONObject("open_on").toString()).put("v", "MUSIC,HOME"))
        preferences.importFromSync(tv)
        synced.value = true
        withContext(Dispatchers.Default) { withTimeout(10_000) { while (PhoneOwnMenu.of(1) == null) delay(20) } }
        assertEquals("MUSIC,HOME", PhoneOwnMenu.of(1)?.order)
        assertEquals("IN_SIDEBAR", PhoneOwnMenu.of(1)?.discover)

        tv.getJSONObject("side_menu_order").put("v", "HOME,MUSIC")
        preferences.importFromSync(tv)
        assertEquals("MUSIC,HOME", preferences.currentSettings().sideMenuOrder)
        watch.cancel()
    }

    @Test
    fun `a phone's own menu is read back as it was saved`() {
        val menu = OwnMenu("YOUTUBE,HOME", "APPS", "YOUTUBE", false, false, false, false, true, false, false, false, "OFF", "a.b\nc.d")
        assertEquals(menu, OwnMenu.decode(menu.encode()))
        assertEquals(null, OwnMenu.decode("not json"))
    }

    @Test
    fun `a profile follows the first profile's menu choice until it has its own`() = runTest {
        assertTrue(preferences.currentSettings().sideMenuFit)
        preferences.updateSettings { it.copy(sideMenuFit = false) }
        activeProfile.value = 2
        assertFalse(preferences.currentSettings().sideMenuFit)
        preferences.updateSettings { it.copy(sideMenuFit = true) }
        assertTrue(preferences.currentSettings().sideMenuFit)
        activeProfile.value = 1
        assertFalse(preferences.currentSettings().sideMenuFit)
        preferences.copyProfileChoices(sourceId = 1, targetId = 2)
        activeProfile.value = 2
        assertFalse(preferences.currentSettings().sideMenuFit)
    }

    @Test
    fun `menu choices made on one profile do not change another profile`() = runTest {
        preferences.updateSettings {
            it.copy(showInSidebar = false, sideMenuOrder = "HOME,SPORTS", openOn = "SPORTS", onDemandEnabled = false)
        }

        activeProfile.value = 2
        // A profile that hasn't chosen yet starts from the first profile's menu.
        val inherited = preferences.currentSettings()
        assertFalse(inherited.showInSidebar)
        assertEquals("HOME,SPORTS", inherited.sideMenuOrder)
        assertEquals("SPORTS", inherited.openOn)
        assertFalse(inherited.onDemandEnabled)

        preferences.updateSettings {
            it.copy(showInSidebar = true, sideMenuOrder = "HOME,LIVE_TV", openOn = "HOME", onDemandEnabled = true)
        }
        val second = preferences.currentSettings()
        assertTrue(second.showInSidebar)
        assertEquals("HOME,LIVE_TV", second.sideMenuOrder)
        assertEquals("HOME", second.openOn)
        assertTrue(second.onDemandEnabled)

        activeProfile.value = 1
        val first = preferences.currentSettings()
        assertFalse(first.showInSidebar)
        assertEquals("HOME,SPORTS", first.sideMenuOrder)
        assertEquals("SPORTS", first.openOn)
        assertFalse(first.onDemandEnabled)
    }

    @Test
    fun `saving a shared setting on one profile leaves every profile's menu alone`() = runTest {
        preferences.updateSettings { it.copy(showInSidebar = false, sideMenuOrder = "HOME,SPORTS") }

        activeProfile.value = 2
        preferences.updateSettings { it.copy(showChannelNumbers = false) }

        // The shared setting changed for everyone; the menus did not move.
        assertFalse(preferences.currentSettings().showChannelNumbers)
        assertFalse(preferences.currentSettings().showInSidebar)
        assertEquals("HOME,SPORTS", preferences.currentSettings().sideMenuOrder)

        activeProfile.value = 1
        assertFalse(preferences.currentSettings().showChannelNumbers)
        assertFalse(preferences.currentSettings().showInSidebar)
        assertEquals("HOME,SPORTS", preferences.currentSettings().sideMenuOrder)
    }

    @Test
    fun `copying settings carries the whole menu setup`() = runTest {
        preferences.updateSettings {
            it.copy(
                showInSidebar = false, onDemandEnabled = false, recordingsInSidebar = false,
                sideMenuOrder = "HOME,SPORTS", openOn = "SPORTS", sideMenuHidden = "SEARCH",
                calendarInMenu = true, sideMenuLine = false, sideMenuFit = false
            )
        }
        preferences.setSportsShowInSidebar(false)

        preferences.copyProfileChoices(sourceId = 1, targetId = 2)

        activeProfile.value = 2
        val copied = preferences.currentSettings()
        assertFalse(copied.showInSidebar)
        assertFalse(copied.onDemandEnabled)
        assertFalse(copied.recordingsInSidebar)
        assertEquals("HOME,SPORTS", copied.sideMenuOrder)
        assertEquals("SPORTS", copied.openOn)
        assertEquals("SEARCH", copied.sideMenuHidden)
        assertTrue(copied.calendarInMenu)
        assertFalse(copied.sideMenuLine)
        assertFalse(copied.sideMenuFit)
        assertFalse(preferences.sportsShowInSidebarNow())

        // The copy is the second profile's own from then on.
        preferences.updateSettings { it.copy(showInSidebar = true) }
        activeProfile.value = 1
        assertFalse(preferences.currentSettings().showInSidebar)
    }

    @Test
    fun `sports on off is per profile and the shared settings keep the first profile's choice`() = runTest {
        assertTrue(preferences.sportsShowInSidebarNow())

        activeProfile.value = 2
        preferences.setSportsShowInSidebar(false)
        assertFalse(preferences.sportsShowInSidebarNow())

        // The shared Sports settings still say what the first profile chose.
        assertTrue(SportsSettings.fromJson(preferences.sportsSettingsJson.first()).showInSidebar)

        activeProfile.value = 1
        assertTrue(preferences.sportsShowInSidebarNow())

        preferences.setSportsShowInSidebar(false)
        assertFalse(preferences.sportsShowInSidebarNow())
        assertFalse(SportsSettings.fromJson(preferences.sportsSettingsJson.first()).showInSidebar)

        activeProfile.value = 2
        assertFalse(preferences.sportsShowInSidebarNow())
        preferences.setSportsShowInSidebar(true)
        assertTrue(preferences.sportsShowInSidebarNow())
        // Turning Sports back on for the second profile doesn't touch the first profile's choice.
        assertFalse(SportsSettings.fromJson(preferences.sportsSettingsJson.first()).showInSidebar)
    }

    @Test
    fun `editing sports settings on another profile does not move the first profile's on off`() = runTest {
        activeProfile.value = 2
        preferences.editSportsSettings { SportsSettings.fromJson(it).copy(showInSidebar = false, hideScores = true).toJson() }

        assertFalse(preferences.sportsShowInSidebarNow())
        val shared = SportsSettings.fromJson(preferences.sportsSettingsJson.first())
        assertTrue(shared.showInSidebar)
        assertTrue(shared.hideScores)

        activeProfile.value = 1
        assertTrue(preferences.sportsShowInSidebarNow())
    }

    @Test
    fun `toggling sports through sports settings works when the profile's own choice differs from the first profile's`() = runTest {
        // First profile: Sports on, so the shared settings say on.
        preferences.setSportsShowInSidebar(true)

        // Second profile: Sports off (its own choice differs from the shared settings).
        activeProfile.value = 2
        preferences.setSportsShowInSidebar(false)
        assertFalse(preferences.sportsShowInSidebarNow())

        // Toggle on the way SportsRepository.updateSettings does: start from what this
        // profile sees (its own on/off overlaid), then flip the on/off.
        val flagBeforeOn = preferences.sportsShowInSidebarNow()
        preferences.editSportsSettings { raw ->
            SportsSettings.fromJson(raw).copy(showInSidebar = flagBeforeOn).copy(showInSidebar = true).toJson()
        }
        assertTrue(preferences.sportsShowInSidebarNow())
        // The shared settings still keep the first profile's choice.
        assertTrue(SportsSettings.fromJson(preferences.sportsSettingsJson.first()).showInSidebar)
        activeProfile.value = 1
        assertTrue(preferences.sportsShowInSidebarNow())

        // The other way round: shared settings say off, second profile's own choice is on.
        preferences.setSportsShowInSidebar(false)
        activeProfile.value = 2
        preferences.setSportsShowInSidebar(true)
        assertTrue(preferences.sportsShowInSidebarNow())

        val flagBeforeOff = preferences.sportsShowInSidebarNow()
        preferences.editSportsSettings { raw ->
            SportsSettings.fromJson(raw).copy(showInSidebar = flagBeforeOff).copy(showInSidebar = false).toJson()
        }
        assertFalse(preferences.sportsShowInSidebarNow())
        assertFalse(SportsSettings.fromJson(preferences.sportsSettingsJson.first()).showInSidebar)
        activeProfile.value = 1
        assertFalse(preferences.sportsShowInSidebarNow())
    }

    @Test
    fun `matched profiles share one menu until they stop matching`() = runTest {
        preferences.updateSettings { it.copy(showInSidebar = false, sideMenuOrder = "HOME,SPORTS") }
        preferences.matchProfiles(sourceId = 1, targetId = 2)

        activeProfile.value = 2
        assertFalse(preferences.currentSettings().showInSidebar)
        assertEquals("HOME,SPORTS", preferences.currentSettings().sideMenuOrder)

        // Changing the menu while matched changes it for the whole group.
        preferences.updateSettings { it.copy(showInSidebar = true) }
        activeProfile.value = 1
        assertTrue(preferences.currentSettings().showInSidebar)

        // Stopping matching keeps a copy, then each profile goes its own way.
        preferences.stopMatching(2, keepCopy = true)
        activeProfile.value = 2
        assertTrue(preferences.currentSettings().showInSidebar)
        preferences.updateSettings { it.copy(showInSidebar = false) }
        activeProfile.value = 1
        assertTrue(preferences.currentSettings().showInSidebar)
    }
}
