package com.nuvio.tv.livetv.sync

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.music.MusicLibrarySync
import com.nuvio.tv.music.MusicRuntime
import com.nuvio.tv.music.MusicSaver
import com.nuvio.tv.music.MusicSecurePreferencesStore
import com.nuvio.tv.music.StoredSong
import com.nuvio.tv.settings.sharing.SharingPolicy
import com.nuvio.tv.youtube.AccountScope
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Whole rounds of Setup Sync between a phone and a TV: the songs and the sign-in Spotify brought to one reach the other. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MusicBetweenDevicesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val saved = Saved()

    /** The one saved setup both devices share. */
    private class Saved { var data: JSONObject? = null; var version = 0 }

    /** One device: its own files, its own Setup Sync, the real merge and the real Music lists. */
    private inner class Device(val name: String, playlist: String?) {
        val dir: File = temporary.newFolder(name)
        val context: Context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = dir
            override fun getApplicationInfo() = ApplicationInfo(baseContext.applicationInfo).also { it.dataDir = dir.path }
            override fun createConfigurationContext(configuration: android.content.res.Configuration): Context = this
            override fun getSharedPreferences(file: String, mode: Int): SharedPreferences = baseContext.getSharedPreferences("$name $file", mode)
        }
        private val account = MutableStateFlow<DriveAccount?>(null)
        private var setup = JSONObject().apply { if (playlist != null) put("playlists", text(JSONArray().put(JSONObject().put("id", playlist)).toString())) }
        private val prefs = mockk<LiveTvPreferences> {
            every { changes } returns flowOf()
            coEvery { exportForSync() } answers { JSONObject(setup.toString()).also { LauncherSettingsSync.exportInto(this@Device.context, it) } }
            coEvery { exportForBackup(any()) } answers { JSONObject() }
            coEvery { removedSourceIds() } returns emptySet()
            coEvery { forgetRemovedSources(any()) } just Runs
            every { syncHasSources(any()) } answers { firstArg<JSONObject?>()?.optJSONObject("playlists")?.optString("v").orEmpty().length > 2 }
        }
        private val drive = io.mockk.spyk(LiveTvDriveSync(context, prefs, mockk())).also {
            every { it.account } returns account
            every { it.state } returns MutableStateFlow(DriveSyncState(available = true, connected = true))
            coEvery { it.savedCopy() } answers { saved.data?.let { data -> DriveCopy(saved.version.toString(), JSONObject(data.toString())) } }
            coEvery { it.saveCopy(any(), any()) } answers { saved.data = JSONObject(secondArg<JSONObject>().toString()); saved.version++; DriveSave.SAVED }
            coEvery { it.applyLocally(any(), any()) } answers {
                val data = firstArg<JSONObject>()
                LauncherSettingsSync.restoreFrom(this@Device.context, data)
                setup = JSONObject().apply { data.keys().forEach { key -> if (!LauncherSettingsSync.isKey(key)) put(key, data.get(key)) } }
            }
        }
        val cloud = LiveTvCloudSync(context, prefs, drive)

        fun <T> here(what: () -> T): T {
            current = this
            for (cache in listOf("opened", "exported")) (MusicLibrarySync::class.java.getDeclaredField(cache).apply { isAccessible = true }.get(MusicLibrarySync) as MutableMap<*, *>).clear()
            return what()
        }

        fun connect() = here {
            account.value = DriveAccount("ann", null)
            LiveTvCloudSync::class.java.getDeclaredField("userId").apply { isAccessible = true }.set(cloud, "ann")
            round("decideFirstTime", true)
        }
        fun sync() = here { round("reconcileAndReport", null) }

        private fun round(name: String, second: Any?) = runBlocking {
            kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<Any?> { next ->
                LiveTvCloudSync::class.java.declaredMethods.single { it.name == name && it.parameterCount == 3 }.apply { isAccessible = true }.invoke(cloud, "ann", second, next)
            }
        }
        fun like(vararg ids: String) = here {
            MusicRuntime(1, AccountScope.MUSIC).musicLibrary.apply { init(context) }.changeLiked { old -> ids.map { StoredSong(it, "Song $it", "Artist") } + old }
            MusicSaver.finish()
        }
        fun signIn(cookie: String) = here { MusicRuntime(1, AccountScope.MUSIC).musicSpotifyWebSession.save(context, cookie) }
        fun liked() = here { MusicRuntime(1, AccountScope.MUSIC).musicLibrary.apply { init(context) }.liked.value.map { it.videoId } }
        fun cookie() = here { MusicRuntime(1, AccountScope.MUSIC).musicSpotifyWebSession.cookie(context) }
    }

    private var current: Device? = null
    private fun text(value: String) = JSONObject().put("t", "str").put("v", value)

    @Before fun start() {
        SharingPolicy.install(null) { true }
        mockkStatic(com.nuvio.vpn.android.VpnBackup::class)
        every { com.nuvio.vpn.android.VpnBackup.sealCache(any<String>()) } answers { firstArg() }
        every { com.nuvio.vpn.android.VpnBackup.openCache(any<String>()) } answers { firstArg() }
        mockkObject(MusicSecurePreferencesStore.Companion)
        every { MusicSecurePreferencesStore.create(any(), any()) } answers {
            val device = current!!
            File(device.dir, "shared_prefs").mkdirs()
            File(device.dir, "shared_prefs/${secondArg<String>()}.xml").createNewFile()
            device.context.getSharedPreferences(secondArg(), Context.MODE_PRIVATE)
        }
    }
    @After fun end() = unmockkAll()

    private fun reaches(phonePlaylist: String?, tvPlaylist: String?, tvOpenedMusic: Boolean) {
        val phone = Device("phone", phonePlaylist)
        val tv = Device("tv", tvPlaylist)
        if (tvOpenedMusic) { tv.like("yt"); tv.cookie() }
        phone.like("mine")
        phone.connect()
        tv.connect()
        // The TV has a setup of its own: it was asked, and combined.
        if (tv.cloud.state.value.prompt != null) tv.here {
            tv.cloud.answerChoose(CloudChoice.Combine)
            runBlocking { withTimeout(10_000) { while (!tv.cloud.state.value.enabled) kotlinx.coroutines.delay(20) } }
        }
        tv.sync(); phone.sync()

        phone.signIn("secret")
        phone.like("sp:1", "sp:2")
        phone.sync()
        tv.sync()
        assertEquals("the sign-in", "secret", tv.cookie())
        assertTrue("the songs: ${tv.liked()}", tv.liked().containsAll(listOf("sp:1", "sp:2", "mine") + if (tvOpenedMusic) listOf("yt") else emptyList()))
    }

    @Test fun `from a phone with playlists to a TV with playlists`() = reaches("a", "b", true)
    @Test fun `from a phone without playlists to a TV with them`() = reaches(null, "b", true)
    @Test fun `from a phone with playlists to a TV without them`() = reaches("a", null, true)
    @Test fun `between two devices without playlists`() = reaches(null, null, true)
    @Test fun `to a TV that never opened Music`() = reaches("a", "b", false)
}
