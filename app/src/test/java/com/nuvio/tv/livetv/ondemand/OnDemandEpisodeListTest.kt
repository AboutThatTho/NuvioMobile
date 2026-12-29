package com.nuvio.tv.livetv.ondemand

import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.LiveUserState
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.data.onDemandImportTimes
import com.nuvio.tv.livetv.data.setOnDemandImportTime
import com.nuvio.vpn.android.VpnHttpClient
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowSystemClock

/** A show's episodes as an Xtream provider sends them: new ones while the app is open, and both shapes of the list. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class OnDemandEpisodeListTest {
    private lateinit var db: OnDemandDatabase
    private lateinit var repository: OnDemandRepository
    private val server = MockWebServer()
    private val show = VodItem("p", VodKind.SERIES, "7", "Morning Teacup Daily", null, "a", null, null, null, null, 0)
    @Volatile private var episodes = bySeason(1..5)
    @Volatile private var down = false
    @Volatile private var asked = 0

    @Before fun open() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.requestUrl?.queryParameter("action")) {
                "get_series_info" -> {
                    asked++
                    if (down) MockResponse().setResponseCode(500) else MockResponse().setBody("""{"info":{},"episodes":$episodes}""")
                }
                "get_series_categories" -> MockResponse().setBody("""[{"category_id":"a","category_name":"Shows"}]""")
                "get_series" -> MockResponse().setBody("""[{"series_id":7,"name":"${show.name}","category_id":"a"}]""")
                else -> MockResponse().setBody("[]")
            }
        }
        server.start()
        val app = RuntimeEnvironment.getApplication()
        app.deleteDatabase("livetv_on_demand.db")
        db = OnDemandDatabase(app)
        db.loadPrefixes()
        db.replace("p", VodKind.SERIES, listOf("a" to "Shows"), sequenceOf(show))
        while (db.fillTitleKeys(50) > 0) Unit
        val prefs = mockk<LiveTvPreferences>(relaxed = true)
        every { prefs.settings } returns MutableStateFlow(LiveTvSettings())
        every { prefs.userState } returns MutableStateFlow(LiveUserState())
        every { prefs.titleMatchFixes } returns MutableStateFlow("")
        every { prefs.playlists } returns MutableStateFlow(listOf(PlaylistSource("p", "Provider", "",
            xtreamServer = server.url("/").toString(), xtreamUsername = "u", xtreamPassword = "p", importVod = true)))
        mockkStatic("com.nuvio.tv.livetv.data.LiveTvPreferencesExtrasKt")
        coEvery { prefs.onDemandImportTimes() } returns emptyMap()
        coEvery { prefs.setOnDemandImportTime(any(), any()) } just Runs
        val languages = mockk<OnDemandLanguages>(relaxed = true)
        coEvery { languages.names(any(), any()) } returns null
        // Imports go through the VPN's client, which a test doesn't have.
        mockkStatic(VpnHttpClient::class)
        every { VpnHttpClient.wrapForRefresh(any(), any()) } answers {
            val client = firstArg<OkHttpClient>()
            mockk<VpnHttpClient> { every { newCall(any()) } answers { client.newCall(firstArg()) } }
        }
        repository = OnDemandRepository(app, db, prefs, mockk(), languages)
    }

    @After fun close() { unmockkStatic(VpnHttpClient::class); unmockkStatic("com.nuvio.tv.livetv.data.LiveTvPreferencesExtrasKt"); db.close(); server.shutdown() }

    private fun row(season: Int?, n: Int) = """{"id":"${season ?: 0}0$n","episode_num":$n,"title":"Day $n"${season?.let { ",\"season\":$it" } ?: ""}}"""
    private fun list(season: Int?, numbers: IntRange) = numbers.joinToString(",", "[", "]") { row(season, it) }
    private fun bySeason(numbers: IntRange) = """{"1":${list(1, numbers)}}"""

    /** The provider's id of the episode offered, or null. */
    private fun offered(season: Int, episode: Int) = runBlocking {
        repository.sourcesFor("series", null, show.name, null, season, episode).singleOrNull()?.episodeId
    }
    private fun later() = ShadowSystemClock.advanceBy(Duration.ofMinutes(30))

    @Test fun `an episode the provider added while the app was open is found`() {
        assertEquals("105", offered(1, 5))
        episodes = bySeason(1..6)
        later()
        assertEquals("106", offered(1, 6))
    }

    @Test fun `an episode already in the list asks nothing, and a missing one asks once in a while`() {
        assertEquals("105", offered(1, 5))
        later()
        assertEquals("105", offered(1, 5))
        assertEquals("nothing new to ask", 1, asked)
        repeat(3) { assertEquals(null, offered(1, 9)) }
        assertEquals("asked once more, not on every open", 2, asked)
        later()
        down = true
        repeat(2) { assertEquals(null, offered(1, 9)) }
        assertEquals("a provider that fails isn't asked over and over", 3, asked)
        assertEquals("and the list it gave before stays", "105", offered(1, 5))
        assertEquals(3, asked)
    }

    @Test fun `the automatic import forgets the old episode lists`() {
        assertEquals("105", offered(1, 5))
        episodes = bySeason(1..6)
        runBlocking { repository.refresh(force = false) }
        assertEquals("the import worked", null, repository.status.value.message)
        assertEquals("106", offered(1, 6))
    }

    @Test fun `episodes sent as a list of seasons are found`() {
        episodes = "[[],${list(1, 1..3)},${list(2, 1..3)}]"
        assertEquals("103", offered(1, 3))
        assertEquals("202", offered(2, 2))
        assertEquals(null, offered(3, 1))
    }

    @Test fun `seasons sent as a list without numbers are only used when there is no doubt`() {
        // One season: it can only be that one.
        episodes = "[${list(null, 1..3)}]"
        assertEquals("003", offered(1, 3))
    }

    @Test fun `several seasons without numbers are left out instead of guessed`() {
        episodes = "[${list(null, 1..3)},${list(null, 1..3)}]"
        assertEquals(null, offered(1, 3))
    }
}
