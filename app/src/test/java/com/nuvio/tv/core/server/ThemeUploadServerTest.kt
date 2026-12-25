package com.nuvio.tv.core.server

import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.ui.theme.NuvioSkins
import com.nuvio.tv.ui.theme.SkinSpec
import com.nuvio.tv.ui.theme.ThemeFile
import com.nuvio.tv.ui.theme.UserTheme
import java.net.HttpURLConnection
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class ThemeUploadServerTest {
    private val got = mutableListOf<UserTheme>()
    private var room = true
    private val server = ThemeUploadServer.start(ApplicationProvider.getApplicationContext(), { theme -> room.also { if (it) got += theme } }, { null })!!

    @After
    fun stop() = server.stop()

    private fun ask(path: String, body: String? = null, header: Boolean = true): Pair<Int, String> {
        val c = URL("http://127.0.0.1:${server.listeningPort}$path").openConnection() as HttpURLConnection
        if (body != null) {
            c.doOutput = true
            if (header) c.setRequestProperty("X-Nuvio-Theme", "1")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        return code to ((if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty())
    }

    @Test
    fun `a saved sample can be sent back as a theme`() {
        for (skin in AppSkin.entries) {
            val (code, file) = ask("/sample/${skin.name.lowercase()}.json")
            assertEquals(200, code)
            assertEquals(200, ask("/api/theme", file).first)
            assertEquals(ThemeFile.write(UserTheme(got.last().name, "", NuvioSkins.spec(skin))), ThemeFile.write(got.last()))
        }
        assertEquals(404, ask("/sample/other.json").first)
    }

    @Test
    fun `what can't be added says why`() {
        val good = ThemeFile.write(UserTheme("One", "", SkinSpec()))
        assertEquals(400, ask("/api/theme", "not a theme").first)
        assertTrue(ask("/api/theme", "x".repeat(ThemeFile.MAX_BYTES + 1)).first >= 400)
        assertEquals("a page on another site can't add one", 404, ask("/api/theme", good, header = false).first)
        assertTrue(got.isEmpty())
        room = false
        assertTrue(ask("/api/theme", good).second.contains("full"))
    }

    @Test
    fun `the page has the samples and its texts`() {
        val (code, page) = ask("/")
        assertEquals(200, code)
        for (part in listOf("Add a Theme", "/sample/glass.json", "/api/theme")) assertTrue(part, page.contains(part))
    }
}
