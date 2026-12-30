package com.nuvio.tv.livetv.crash

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.stalker.StalkerConfig
import com.nuvio.tv.livetv.model.EpgSource
import com.nuvio.tv.livetv.model.PlaylistSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The phone page adds and edits with the same options as the TV's forms, and never hands out a login. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = android.app.Application::class)
class AddFromPhoneServerTest {
    private val texts = AddFromPhoneServer.Texts.from(ApplicationProvider.getApplicationContext<Context>().resources, "TV")

    private val xtream = PlaylistSource(
        id = "x", name = "Mine", url = "", xtreamServer = "http://main.example:80", xtreamUsername = "joe",
        xtreamPassword = "s3cret", xtreamBackupHosts = listOf("http://b1.example"), importLive = true, guideShiftMinutes = 60
    )
    private val m3u = PlaylistSource(id = "m", name = "List", url = "http://a.example/get.php?username=u&password=hush")
    private val portal = PlaylistSource(
        id = "s", name = "Portal", url = "", sourceType = "stalker",
        stalkerConfig = StalkerConfig("http://p.example/c/", "00:1A:79:00:00:01", password = "pw", serialNumber = "SN1")
    )
    private val guide = EpgSource(id = "g", name = "Guide", url = "http://a.example/xmltv.php?password=hush")

    private fun edit(source: SavedOnTv, vararg fields: Pair<String, String>): AddFromPhoneServer.Entry {
        val (entry, problem) = AddFromPhoneServer.validate(mapOf("kind" to source.kind, "id" to source.id) + fields, texts, source)
        assertNull(problem)
        return checkNotNull(entry)
    }

    @Test
    fun `a new login takes backup servers and the TV form's switches`() {
        val form = mapOf(
            "kind" to "xtream", "server" to "http://main.example", "user" to "joe", "pass" to "p", "ua" to "VLC",
            "backup" to "http://b1.example,\nb2.example:8080", "sports" to "1", "guide" to "0"
        )
        val entry = checkNotNull(AddFromPhoneServer.validate(form, texts).first)
        assertEquals(listOf("http://b1.example", "http://b2.example:8080"), entry.backupHosts)
        assertTrue(entry.sportsOnly)
        assertFalse(entry.useGuide)
        assertEquals("VLC", entry.userAgent)
        assertEquals(texts.backupInvalid, AddFromPhoneServer.validate(form + ("backup" to "http://b.example?x=1"), texts).second)
        assertEquals(texts.credentialsMissing, AddFromPhoneServer.validate(form + ("pass" to ""), texts).second)
    }

    @Test
    fun `backups added to a saved login keep its password and other settings`() {
        val saved = savedOnTv(listOf(xtream), emptyList()).single()
        val entry = edit(saved, "name" to "Mine", "server" to "http://main.example:80", "user" to "joe", "pass" to "",
            "backup" to saved.values.getValue("backup") + ",\nhttp://b2.example", "live" to "1", "vod" to "1", "guide" to "1", "sports" to "0")
        assertEquals(
            xtream.copy(xtreamBackupHosts = listOf("http://b1.example", "http://b2.example")),
            xtream.editedFromPhone(entry)
        )
    }

    @Test
    fun `links and portal identities left empty stay as they are`() {
        val (list, stalker, epg) = savedOnTv(listOf(m3u, portal), listOf(guide))
        assertEquals(m3u.copy(name = "New", sportsOnly = true), m3u.editedFromPhone(edit(list, "name" to "New", "sports" to "1")))
        assertEquals(portal, portal.editedFromPhone(edit(stalker, "name" to "Portal", "portal" to "http://p.example/c/")))
        assertEquals(guide.copy(name = "Other"), guide.editedFromPhone(edit(epg, "name" to "Other")))
        assertEquals("http://n.example/a.m3u", m3u.editedFromPhone(edit(list, "url" to "http://n.example/a.m3u")).url)
    }

    @Test
    fun `the page never gets a password, a link or a MAC address`() {
        val json = AddFromPhoneServer.savedJson(savedOnTv(listOf(xtream, m3u, portal), listOf(guide)))
        assertFalse(listOf("s3cret", "hush", "\"pw\"", "00:1A", "SN1").any { it in json })
        assertTrue("http://b1.example" in json)
        assertEquals("{\"locked\":true,\"items\":[]}", AddFromPhoneServer.savedJson(null))
    }

    /** Over the network, as the phone does it: the list, a change, and nothing while the logins are locked. */
    @Test
    fun `a change reaches the TV only while logins are open`() {
        var locked = false
        val got = mutableListOf<AddFromPhoneServer.Entry>()
        val server = checkNotNull(AddFromPhoneServer.start(texts, "#1E88E5", { null }, { if (locked) null else savedOnTv(listOf(xtream), emptyList()) }, ip = "127.0.0.1") { got += it; "ok" })
        try {
            fun call(path: String, body: String? = null): String {
                val c = java.net.URL(server.url + path).openConnection(java.net.Proxy.NO_PROXY) as java.net.HttpURLConnection
                if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
                return c.inputStream.use { it.readBytes().decodeToString() }
            }
            assertTrue("\"id\":\"x\"" in call("/saved"))
            val change = "id=x&kind=xtream&server=http%3A%2F%2Fmain.example&user=joe&pass=&backup=http%3A%2F%2Fb2.example"
            assertTrue("\"ok\":true" in call("/add", change))
            assertEquals(listOf("http://b2.example"), got.single().backupHosts)
            assertTrue(texts.editGone.take(8) in call("/add", change.replace("id=x", "id=y")))
            locked = true
            assertTrue("\"locked\":true" in call("/saved"))
            assertTrue("\"ok\":false" in call("/add", change))
            assertEquals(1, got.size)
        } finally {
            server.stop()
        }
    }
}
