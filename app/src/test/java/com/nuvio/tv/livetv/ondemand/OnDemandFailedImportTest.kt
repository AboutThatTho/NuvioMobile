package com.nuvio.tv.livetv.ondemand

import com.nuvio.stalker.StalkerClient
import com.nuvio.stalker.StalkerError
import com.nuvio.stalker.StalkerException
import com.nuvio.stalker.StalkerGroup
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.onDemandImportTimes
import com.nuvio.tv.livetv.data.setOnDemandImportTime
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.LiveUserState
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.stalker.StalkerGateway
import com.nuvio.vpn.android.VpnHttpClient
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** A re-import that fails or breaks off adds what it got and never removes saved titles or groups. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class OnDemandFailedImportTest {
    private lateinit var db: OnDemandDatabase
    private lateinit var repository: OnDemandRepository
    private val server = MockWebServer()
    private val stalker = mockk<StalkerGateway>()
    private val playlists = MutableStateFlow(emptyList<PlaylistSource>())
    private val saved = listOf("1", "2", "3", "4")
    private val file get() = File(RuntimeEnvironment.getApplication().filesDir, "livetv/playlists/p.m3u")
    @Volatile private var importedAt = 0L

    // What the provider answers for movies: its groups, its whole list, and its list of one group.
    @Volatile private var groups: () -> MockResponse = { body("""[{"category_id":"a","category_name":"First"},{"category_id":"b","category_name":"Second"}]""") }
    @Volatile private var whole: () -> MockResponse = { list("1", "2", "3", "4") }
    @Volatile private var ofGroup: (String) -> MockResponse = { body("""{"user_info":{"auth":0}}""") }

    @Volatile private var series: () -> MockResponse = { body("[]") }

    private fun body(text: String) = MockResponse().setBody(text)
    private fun error() = MockResponse().setResponseCode(500)
    private fun noAnswer() = MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)
    private fun groupOf(id: String) = if (id.toInt() % 2 == 1) "a" else "b"
    private fun row(id: String) = """{"stream_id":$id,"name":"Film $id","category_id":"${groupOf(id)}"}"""
    private fun list(vararg ids: String) = body(ids.joinToString(",", "[", "]") { row(it) })
    private fun cutOff(vararg ids: String) = body(ids.joinToString(",", "[") { row(it) } + """,{"stream_id":""")

    @Before fun open() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.requestUrl?.queryParameter("action")) {
                "get_vod_categories" -> groups()
                "get_vod_streams" -> request.requestUrl?.queryParameter("category_id")?.let { ofGroup(it) } ?: whole()
                "get_series" -> series()
                else -> body("[]")
            }
        }
        server.start()
        val app = RuntimeEnvironment.getApplication()
        app.deleteDatabase("livetv_on_demand.db")
        db = OnDemandDatabase(app)
        db.loadPrefixes()
        db.replace("p", VodKind.MOVIE, listOf("a" to "First", "b" to "Second"), saved.asSequence().map { film(it) })
        playlists.value = listOf(PlaylistSource("p", "Provider", "", xtreamServer = server.url("/").toString(), xtreamUsername = "u", xtreamPassword = "p", importVod = true))
        val prefs = mockk<LiveTvPreferences>(relaxed = true)
        every { prefs.settings } returns MutableStateFlow(LiveTvSettings())
        every { prefs.userState } returns MutableStateFlow(LiveUserState())
        every { prefs.titleMatchFixes } returns MutableStateFlow("")
        every { prefs.playlists } returns playlists
        mockkStatic("com.nuvio.tv.livetv.data.LiveTvPreferencesExtrasKt")
        coEvery { prefs.onDemandImportTimes() } returns emptyMap()
        coEvery { prefs.setOnDemandImportTime(any(), any()) } answers { importedAt = thirdArg() }
        // Imports go through the VPN's client, which a test doesn't have.
        mockkStatic(VpnHttpClient::class)
        every { VpnHttpClient.wrapForRefresh(any(), any()) } answers {
            val client = firstArg<OkHttpClient>()
            mockk<VpnHttpClient> { every { newCall(any()) } answers { client.newCall(firstArg()) } }
        }
        repository = OnDemandRepository(app, db, prefs, stalker, mockk(relaxed = true))
    }

    @After fun close() {
        unmockkStatic(VpnHttpClient::class)
        unmockkStatic("com.nuvio.tv.livetv.data.LiveTvPreferencesExtrasKt")
        db.close(); server.shutdown(); file.delete()
    }

    private fun film(id: String) = VodItem("p", VodKind.MOVIE, id, "Film $id", null, groupOf(id), null, null, null, null, 0)
    private fun import() = runBlocking { repository.refresh(force = false) }
    private fun titles() = db.readableDatabase.rawQuery("SELECT id FROM items WHERE pl = 'p' AND kind = ? ORDER BY id", arrayOf(VodKind.MOVIE.key))
        .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    private fun groupNames() = db.categories(VodKind.MOVIE).map { it.name }
    private val problem get() = repository.status.value.message

    /** The problem is shown and the import is tried again in an hour, not in a day. */
    private fun assertToldAndRetried() {
        assertNotNull("the problem is shown", problem)
        val wait = importedAt + 24 * 60 * 60 * 1000L - System.currentTimeMillis()
        assertTrue("tried again in an hour, not in ${wait / 60_000} minutes", wait in 1..60 * 60 * 1000L)
    }

    private fun assertNothingChanged() {
        assertEquals(saved, titles())
        assertEquals(listOf("First", "Second"), groupNames())
        assertToldAndRetried()
    }

    @Test fun `a provider that doesn't answer changes nothing`() {
        groups = ::noAnswer; whole = ::noAnswer; ofGroup = { noAnswer() }
        import()
        assertNothingChanged()
    }

    @Test fun `a provider that answers with an error changes nothing`() {
        whole = ::error; ofGroup = { error() }
        import()
        assertNothingChanged()
    }

    @Test fun `an answer that isn't a list changes nothing`() {
        whole = { body("""{"user_info":{"auth":0}}""") }
        groups = whole
        import()
        assertNothingChanged()
    }

    @Test fun `movies and series that both fail are both named`() {
        db.replace("p", VodKind.SERIES, listOf("s" to "Shows"), sequenceOf(film("7").copy(kind = VodKind.SERIES, categoryId = "s")))
        whole = ::error; ofGroup = { error() }; series = ::error
        import()
        assertEquals(listOf("Couldn't import movies from Provider: HTTP 500", "Couldn't import series from Provider: HTTP 500"), problem!!.lines())
    }

    @Test fun `an account that ran out is named as the cause`() {
        whole = { body("""{"server_info":{"url":"x"},"user_info":{"username":"u","auth":0,"status":"Expired","allowed_output_formats":["ts"]}}""") }
        groups = whole
        import()
        assertEquals("Couldn't import movies from Provider: Account Expired", problem)
    }

    @Test fun `what a login's details say is wrong`() {
        fun problem(json: String) = com.nuvio.tv.livetv.data.xtreamLoginProblem(org.json.JSONObject(json))
        assertEquals(null, problem("""{"auth":1,"status":"Active","exp_date":null}"""))
        assertEquals("Login failed: check the username and password", problem("""{"auth":0}"""))
        assertEquals("Account Banned", problem("""{"auth":0,"status":"Banned"}"""))
        assertTrue(problem("""{"auth":0,"status":"Expired","exp_date":"1500000000"}""")!!.startsWith("Account expired on "))
    }

    @Test fun `a list that breaks off adds what came and removes nothing`() {
        whole = { cutOff("1", "5") }; ofGroup = { error() }
        import()
        assertEquals(saved + "5", titles())
        assertToldAndRetried()
    }

    @Test fun `one failed group removes nothing`() {
        whole = { cutOff("1") }
        ofGroup = { if (it == "a") list("1", "3", "5") else error() }
        import()
        assertEquals(saved + "5", titles())
        assertToldAndRetried()
    }

    @Test fun `every group read removes what the provider dropped`() {
        whole = { cutOff("1") }
        ofGroup = { if (it == "a") list("1", "3") else list("2") }
        import()
        assertEquals(listOf("1", "2", "3"), titles())
        assertEquals(null, problem)
    }

    @Test fun `groups that all come back empty after a failed list remove nothing`() {
        whole = ::error; ofGroup = { body("[]") }
        import()
        assertNothingChanged()
    }

    @Test fun `failed groups keep the saved ones while the titles are updated`() {
        groups = ::error; whole = { list("1", "2", "5") }
        import()
        assertEquals(listOf("1", "2", "5"), titles())
        assertEquals(listOf("First", "Second"), groupNames())
    }

    @Test fun `a complete list removes what the provider dropped, also when it is empty`() {
        whole = { list("1", "2") }
        import()
        assertEquals(listOf("1", "2"), titles())
        whole = { body("[]") }
        import()
        assertEquals(emptyList<String>(), titles())
        assertEquals(null, problem)
    }

    private fun assertNoProblem() {
        assertEquals(null, problem)
        assertTrue("the next import is in a day", System.currentTimeMillis() - importedAt in 0..60_000)
    }

    @Test fun `a provider without series that sends no list is no problem`() {
        series = { body("""{"user_info":{"auth":1}}""") }
        whole = { list("1", "2", "3", "4", "5") }
        import()
        assertEquals(saved + "5", titles())
        assertEquals(0, db.count("p", VodKind.SERIES))
        assertNoProblem()
    }

    @Test fun `saved series stay when the provider sends no list`() {
        db.replace("p", VodKind.SERIES, listOf("s" to "Shows"), sequenceOf(film("7").copy(kind = VodKind.SERIES, categoryId = "s")))
        series = { body("""{"user_info":{"auth":1}}""") }
        import()
        assertEquals(1, db.count("p", VodKind.SERIES))
        assertEquals(listOf("Shows"), db.categories(VodKind.SERIES).map { it.name })
        assertEquals(saved, titles())
        assertToldAndRetried()
    }

    private fun usePlaylistLink(entries: String, vodInPlaylist: Boolean = true) {
        playlists.value = listOf(PlaylistSource("p", "Provider", server.url("/get.php?username=u&password=p").toString(), importVod = true, vodInPlaylist = vodInPlaylist))
        file.parentFile!!.mkdirs()
        file.writeText("#EXTM3U\n$entries")
    }
    private val entry = "#EXTINF:-1 group-title=\"Listed\",Listed Film\nhttp://example.test/movie/u/p/9.mp4\n"

    @Test fun `a playlist link whose provider fails keeps the provider's titles`() {
        usePlaylistLink(entry)
        whole = ::error; ofGroup = { error() }
        import()
        assertNothingChanged()
    }

    @Test fun `with nothing saved, a playlist link is read when its provider sends no list`() {
        usePlaylistLink(entry)
        db.replace("p", VodKind.MOVIE, emptyList(), emptySequence())
        whole = { body("""{"user_info":{"auth":0}}""") }
        import()
        assertEquals(listOf("m3u:http://example.test/movie/u/p/9.mp4"), titles())
        assertNoProblem()
    }

    @Test fun `playlist titles are still read from the playlist when the provider fails`() = listOf(true, false).forEach { known ->
        usePlaylistLink(entry, vodInPlaylist = known)
        db.replace("p", VodKind.MOVIE, listOf("Old" to "Old"), sequenceOf(film("1").copy(id = "m3u:old", categoryId = "Old")))
        whole = ::error; ofGroup = { error() }
        import()
        assertEquals(listOf("m3u:http://example.test/movie/u/p/9.mp4"), titles())
        assertEquals(listOf("Listed"), groupNames())
    }

    @Test fun `a Stalker portal that fails part-way changes nothing`() {
        playlists.value = listOf(mockk<PlaylistSource>(relaxed = true) {
            every { id } returns "p"; every { name } returns "Provider"; every { enabled } returns true
            every { hasVod } returns true; every { importVod } returns true; every { isStalker } returns true
        })
        val client = mockk<StalkerClient>()
        coEvery { client.vodCategories() } returns listOf(StalkerGroup("a", "Other"))
        coEvery { client.movies() } throws StalkerException(StalkerError.PAGINATION_FAILED)
        coEvery { client.seriesCategories() } returns emptyList()
        coEvery { client.series() } returns emptyList()
        coEvery { stalker.client(any()) } returns client
        import()
        assertNothingChanged()
    }
}
