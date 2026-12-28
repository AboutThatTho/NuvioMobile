package com.nuvio.tv.music

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.livetv.sync.CloudPreferencePatch
import com.nuvio.tv.livetv.sync.LauncherSettingsSync
import com.nuvio.tv.livetv.sync.MusicListMerge
import com.nuvio.tv.livetv.sync.SyncPart
import com.nuvio.tv.livetv.sync.SyncParts
import com.nuvio.tv.youtube.AccountScope
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Liked Songs, playlists and the Spotify sign-in on their way between two devices. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = MusicScreenTestApp::class)
class MusicLibrarySyncTest {
    private val app get() = ApplicationProvider.getApplicationContext<Context>()
    private val liked = LauncherSettingsSync.PREFIX + "music_library/1.liked"
    private val playlists = LauncherSettingsSync.PREFIX + "music_library/1.playlists"
    private val spotify = LauncherSettingsSync.PREFIX + "music_library/1.spotify"

    @Before fun plainFiles() {
        mockkObject(MusicSecurePreferencesStore.Companion)
        every { MusicSecurePreferencesStore.create(any(), any()) } answers { app.getSharedPreferences(secondArg(), Context.MODE_PRIVATE) }
        (1..6).forEach { MusicLibrarySync.removeProfile(app, it, everywhere = false) }
    }

    @After fun end() = unmockkAll()

    private fun song(id: String, title: String = "Song $id") = StoredSong(id, title, "Artist")
    private fun songs(vararg ids: String) = ids.map { song(it) }
    private fun library() = MusicRuntime(1, AccountScope.MUSIC).musicLibrary.apply { init(app) }
    private fun like(songs: List<StoredSong>) { library().changeLiked { songs }; MusicSaver.finish() }
    private fun likedHere() = library().liked.value
    private fun export() = JSONObject().also { LauncherSettingsSync.exportInto(app, it) }
    private fun restore(data: JSONObject) = LauncherSettingsSync.restoreFrom(app, data)
    private fun entry(songs: List<StoredSong>) = JSONObject().put("t", "str").put("v", Json.encodeToString(songs))
    private fun setup(vararg ids: String) = JSONObject().put(liked, entry(songs(*ids)))
    private fun ids(entry: JSONObject?) = Json.decodeFromString<List<StoredSong>>(entry!!.getString("v")).map { it.videoId }
    private fun sync(base: JSONObject?, there: JSONObject): JSONObject {
        val merged = JSONObject().put(liked, MusicListMerge.merge(liked, base, export(), there))
        restore(merged)
        return merged
    }

    @Test
    fun `thousands of songs from the phone join the few on the TV, and stay in step after that`() {
        val phone = (1..2_306).map { song("sp:t$it") }
        like(songs("a", "b", "c", "d"))
        val there = JSONObject().put(liked, entry(phone))
        assertEquals("a new device keeps what it has", 2_310, ids(MusicListMerge.withLocalItems(there, export()).getJSONObject(liked)).size)
        val first = sync(null, there)
        assertEquals(2_310, likedHere().size)

        // One unliked here, one liked there, and one unliked there.
        like(likedHere().filterNot { it.videoId == "sp:t7" })
        val second = JSONObject().put(liked, entry(songs("new") + Json.decodeFromString<List<StoredSong>>(first.getJSONObject(liked).getString("v")).filterNot { it.videoId == "b" }))
        val merged = ids(sync(first, second).getJSONObject(liked))
        assertEquals(2_309, merged.size)
        assertEquals("new", merged.first())
        assertTrue("sp:t7" !in merged && "b" !in merged)
        assertEquals(merged, likedHere().map { it.videoId })
    }

    @Test
    fun `an older version passed the list on, so what it doesn't have here wasn't taken off`() {
        like(songs("a"))
        assertEquals(setOf("a", "x", "y"), ids(sync(setup("x", "y"), setup("x", "y")).getJSONObject(liked)).toSet())
        like(songs("a", "x"))
        assertEquals("from then on it was", setOf("a", "x"), ids(sync(setup("a", "x", "y"), setup("a", "x", "y")).getJSONObject(liked)).toSet())
    }

    @Test
    fun `after this device's own first upload, what is taken off here goes`() {
        like(songs("a", "b"))
        val first = export()
        like(songs("a"))
        assertEquals(listOf("a", "c"), ids(MusicListMerge.merge(liked, first, export(), setup("a", "b", "c"))))
    }

    @Test
    fun `songs from this device's own files stay here, in their place`() {
        val file = song("webdav:1")
        val saved = song("b").copy(localPath = "/music/b.mp3")
        like(listOf(song("a"), file, saved))
        assertEquals(listOf("a", "b"), ids(export().getJSONObject(liked)))
        assertFalse(export().toString().contains("b.mp3"))
        restore(setup("n", "a", "b"))
        assertEquals(listOf("n", "a", "webdav:1", "b"), likedHere().map { it.videoId })
        assertEquals("/music/b.mp3", likedHere().last().localPath)
    }

    @Test
    fun `a Spotify song the other device found isn't here twice, and two of one name stay two`() {
        val found = song("v1", "Same")
        val pending = song("sp:t1", "Same")
        val here = JSONObject().put(liked, entry(listOf(pending, song("a"))))
        val there = JSONObject().put(liked, entry(listOf(found, song("b"))))
        assertEquals(setOf("v1", "a", "b"), ids(MusicListMerge.merge(liked, null, here, there)).toSet())
        val both = JSONObject().put(liked, entry(listOf(found, pending)))
        assertEquals(setOf("v1", "sp:t1", "b"), ids(MusicListMerge.merge(liked, null, both, there)).toSet())
    }

    @Test
    fun `playlists combine by song, and one deleted stays deleted`() {
        fun lists(vararg all: StoredPlaylist) = JSONObject().put(playlists, JSONObject().put("t", "str").put("v", Json.encodeToString(all.toList())))
        fun read(entry: JSONObject?) = Json.decodeFromString<List<StoredPlaylist>>(entry!!.getString("v"))
        val p = StoredPlaylist("p", "Road", songs("a", "b"))
        val q = StoredPlaylist("q", "Old", songs("z"))
        val base = lists(p, q)
        val merged = read(MusicListMerge.merge(playlists, base, lists(p.copy(name = "Road Trip", songs = songs("a", "b", "c"))), lists(p.copy(songs = songs("b", "d")), q)))
        assertEquals(listOf("p"), merged.map { it.id })
        assertEquals("Road Trip", merged[0].name)
        assertEquals(setOf("b", "c", "d"), merged[0].songs.map { it.videoId }.toSet())
        restore(lists(p))
        assertEquals(listOf(p), library().playlists.value)
    }

    @Test
    fun `a removed profile's songs and sign-in don't come back for the next one with its number`() {
        like(songs("a"))
        assertTrue(MusicLibrarySync.export(app).isNotEmpty())
        val before = export()
        app.deleteSharedPreferences("nuvio_music_library_p1")
        MusicLibrarySync.removeProfile(app, 1, everywhere = true)
        val merged = MusicListMerge.merge(liked, before, export(), before)
        assertEquals("[]", merged!!.getString("v"))
        assertEquals("", export().getJSONObject(spotify).getString("v"))
        restore(JSONObject().put(liked, merged))
        assertEquals(emptyList<StoredSong>(), likedHere())
    }

    @Test
    fun `a list that can't be read is left out, and one never made says nothing`() {
        assertFalse(export().has(liked))
        library()
        assertFalse(export().has(liked))
        app.getSharedPreferences("nuvio_music_library_p1", Context.MODE_PRIVATE).edit().putString("liked_songs", "broken").commit()
        assertFalse(export().has(liked))
        assertNull(MusicListMerge.merge(liked, null, export(), setup("a")))
    }

    private fun signedIn(cookie: String, name: String?) = JSONObject().put("t", "str").put("v", JSONObject().put("cookie", cookie).apply { if (name != null) put("name", name) }.toString())
    private fun secret() = app.getSharedPreferences("music_spotify_web_secure_p1", Context.MODE_PRIVATE)

    @Test
    fun `signing in to Spotify on one device signs in the other, and signing out too`() {
        assertFalse("never signed in here", export().has(spotify))
        restore(JSONObject().put(spotify, signedIn("secret", "Ann")))
        val session = MusicRuntime(1, AccountScope.MUSIC).musicSpotifyWebSession.apply { init(app) }
        assertEquals(SpotifyWebSessionState(true, "Ann"), session.state.value)
        val base = export()
        assertEquals("nothing to pass on again", JSONObject(signedIn("secret", "Ann").getString("v")).toString(), JSONObject(base.getJSONObject(spotify).getString("v")).toString())

        session.clear(app)
        val out = MusicListMerge.merge(spotify, base, export(), base)
        assertEquals("", out!!.getString("v"))
        secret().edit().putString("sp_dc", "secret").commit()
        restore(JSONObject().put(spotify, out))
        assertEquals("", secret().getString("sp_dc", null))
        assertEquals("one signed in wins over one that never agreed", "secret", JSONObject(MusicListMerge.merge(spotify, null, export(), JSONObject().put(spotify, signedIn("secret", null)))!!.getString("v")).getString("cookie"))
    }

    @Test
    fun `only another account forgets what is known of the last one`() {
        val likes = java.io.File(app.filesDir, "music_spotify_likes.json_p1")
        restore(JSONObject().put(spotify, signedIn("one", "Ann")))
        likes.writeText("{}")
        restore(JSONObject().put(spotify, signedIn("renewed", "Ann")))
        assertTrue(likes.exists())
        assertEquals("renewed", secret().getString("sp_dc", null))
        restore(JSONObject().put(spotify, signedIn("two", "Bob")))
        assertFalse(likes.exists())
    }

    @Test
    fun `the sign-in goes with the logins, and never into a backup file`() {
        assertEquals(SyncPart.LOGINS, SyncParts.partOf(spotify))
        assertEquals(SyncPart.LAUNCHER, SyncParts.partOf(liked))
        val data = setup("a").put(spotify, signedIn("secret", null)).put("other", JSONObject().put("t", "b").put("v", true))
        assertTrue("also from a device with no playlists", CloudPreferencePatch.onlyChoices(data).has(spotify))
        assertEquals(setOf(spotify, "other"), MusicListMerge.without(data)!!.keys().asSequence().toSet())
        assertNull(MusicListMerge.without(JSONObject().put(spotify, signedIn("secret", null))))
        MusicListMerge.dropSignIns(data)
        assertEquals(setOf(liked, "other"), data.keys().asSequence().toSet())
    }

    @Test
    fun `a backup adds its songs to the ones here`() {
        like(songs("a"))
        val backup = setup("b")
        MusicListMerge.combineBackup(app, backup)
        restore(backup)
        assertEquals(setOf("a", "b"), likedHere().map { it.videoId }.toSet())
        assertNotNull(MusicLibrarySync.export(app).getValue("1.liked").new)
    }

    @Test
    fun `songs an older version found wrongly wait until Music put them right`() {
        val old = java.io.File(app.filesDir, "music_spotify_songs.json_p1")
        old.writeText("""{"t1":${Json.encodeToString(song("bad"))}}""")
        like(songs("bad", "mine"))
        assertFalse(export().has(liked))
        restore(setup("x"))
        assertEquals("nothing is lost meanwhile", listOf("bad", "mine"), likedHere().map { it.videoId })
        var told = 0
        MusicLibrarySync.observe { told++ }.use { MusicRuntime(1, AccountScope.MUSIC).musicSpotify.forgetGuesses(app) }
        assertTrue(told > 0)
        assertEquals(setOf("sp:t1", "mine", "x"), ids(sync(setup("x"), setup("x")).getJSONObject(liked)).toSet())
    }

    @Test
    fun `more songs than fit stay here`() {
        like((1..10_001).map { song("v$it") })
        assertFalse(export().has(liked))
    }
}
