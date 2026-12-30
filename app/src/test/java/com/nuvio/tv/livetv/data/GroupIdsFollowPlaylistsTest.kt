package com.nuvio.tv.livetv.data

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.livetv.model.ChannelPlacement
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.sync.PlaybackSettingsBackup
import com.nuvio.vpn.android.VpnBackup
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class GroupIdsFollowPlaylistsTest {
    private lateinit var directory: File
    private lateinit var preferences: LiveTvPreferences

    @Before fun setUp() {
        // As the app does at start: sharing choices saved in memory for the test.
        com.nuvio.tv.settings.sharing.SharingPolicy.install(null) { true }
        directory = Files.createTempDirectory("group-ids-prefs").toFile()
        val context = mockk<Context>(relaxed = true) {
            every { applicationContext } returns this
            every { filesDir } returns directory
            every { getExternalFilesDir(any()) } returns null
        }
        val profileManager = mockk<ProfileManager> {
            every { activeProfileId } returns MutableStateFlow(1)
            every { profiles } returns MutableStateFlow(listOf(UserProfile(1, "Primary", "#1E88E5")))
        }
        val playbackBackup = mockk<PlaybackSettingsBackup>(relaxed = true) {
            every { exportDeviceSettings() } answers { JSONObject() }
        }
        preferences = LiveTvPreferences(
            context, profileManager, mockk(relaxed = true), playbackBackup,
            sharedSettings = mockk(relaxed = true), preferenceSettings = mockk(relaxed = true)
        , sharingNative = io.mockk.mockk(relaxed = true))
        mockkStatic(VpnBackup::class)
        every { VpnBackup.prepareExport(any<Context>(), null) } returns "{\"version\":1,\"profiles\":[]}"
        every { VpnBackup.restoreSetup(any<Context>(), any<String>()) } just Runs
    }

    @After fun tearDown() {
        unmockkStatic(VpnBackup::class)
        kotlinx.coroutines.runBlocking { preferences.close() } // Stop its stores and jobs before the folder goes
        directory.deleteRecursively()
    }

    private val mine = PlaylistSource("11111111-1111-1111-1111-111111111111", "Mine", "https://fixture.invalid/a.m3u")
    private val addon = PlaylistSource("22222222-2222-2222-2222-222222222222", "Add-on", "https://fixture.invalid/b.m3u")
    private fun channel(source: PlaylistSource, group: String, several: Boolean) = LiveChannel(
        key = "${source.id}||One", sourceId = source.id, sourceName = source.name, name = "One", tvgId = null, tvgName = null, logo = null,
        groupId = if (several) "${source.id}::$group" else group, group = group, number = 1, url = "https://fixture.invalid/1"
    )
    private suspend fun user() = preferences.userState.first()

    @Test fun `hidden, starred, locked and arranged groups stay when a second playlist comes and goes`() = runTest {
        val copy = ChannelPlacement.keyFor("${mine.id}||One", "News")
        preferences.updateHiddenGroups(emptySet(), setOf("News", "custom:abc"))
        preferences.setGroupFavorite("Sports", true)
        preferences.setGroupLocked("Late", true)
        preferences.setGroupLocked("vod:movie:x:1", true)
        preferences.setGroupName("Sports", "My Sports")
        preferences.setChannelOrder("Sports", listOf("${mine.id}||One", copy))
        preferences.setChannelHidden(copy, true)
        preferences.setLastGroup("Sports")
        val before = user()

        preferences.followGroupIds(listOf(mine, addon), listOf(channel(mine, "News", several = false)))
        val two = user()
        assertEquals(setOf("${mine.id}::News", "custom:abc"), two.hiddenGroups)
        assertEquals(setOf("${mine.id}::Sports"), two.favoriteGroups)
        assertEquals(setOf("${mine.id}::Late", "vod:movie:x:1"), two.lockedGroups)
        assertEquals(mapOf("${mine.id}::Sports" to "My Sports"), two.groupNames)
        val moved = ChannelPlacement.keyFor(copy, "${mine.id}::News")
        assertEquals(mapOf("${mine.id}::Sports" to listOf("${mine.id}||One", moved)), two.channelOrder)
        assertEquals(setOf(moved), two.hiddenChannels)
        assertEquals("${mine.id}::Sports", two.lastGroupId)

        // The second one is turned off again.
        preferences.followGroupIds(listOf(mine, addon.copy(enabled = false)), listOf(channel(mine, "News", several = true)))
        assertEquals(before, user())
    }

    @Test fun `the names belong to the playlist that had them, wherever it stands in the list`() = runTest {
        preferences.setGroupHidden("News", true)
        preferences.followGroupIds(listOf(addon, mine), listOf(channel(mine, "News", several = false)))
        assertEquals(setOf("${mine.id}::News"), user().hiddenGroups)
    }

    @Test fun `groups lost before this are found again, and what was chosen since stays`() = runTest {
        preferences.setGroupHidden("News", true)
        preferences.setGroupName("News", "Old")
        preferences.setGroupName("${mine.id}::News", "New")
        repeat(2) { preferences.followGroupIds(listOf(mine, addon), listOf(channel(mine, "News", several = true))) }
        assertEquals(setOf("${mine.id}::News"), user().hiddenGroups)
        assertEquals(mapOf("${mine.id}::News" to "New"), user().groupNames)
    }

    @Test fun `a playlist switched for another keeps its groups for when it is back`() = runTest {
        preferences.setGroupHidden("News", true)
        preferences.followGroupIds(listOf(mine.copy(enabled = false), addon), listOf(channel(mine, "News", several = false)))
        assertEquals(setOf("${mine.id}::News"), user().hiddenGroups)
        preferences.followGroupIds(listOf(mine, addon.copy(enabled = false)), listOf(channel(addon, "News", several = false)))
        assertEquals(setOf("News"), user().hiddenGroups)
    }

    @Test fun `only a playlist's own groups get its id`() {
        val move = GroupIdMove(mine.id, null, setOf(mine.id, addon.id))
        assertEquals("${mine.id}::US::News", move.group("US::News"))
        assertEquals("__all__", move.group("__all__"))
        assertEquals("${addon.id}::News", move.group("${addon.id}::News"))
    }
}
