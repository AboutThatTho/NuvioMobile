package com.nuvio.tv.mobile

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.OnTvChapter
import com.nuvio.tv.core.tvlink.OnTvFilm
import com.nuvio.tv.core.tvlink.TvLinkClient
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** A video started on the phone that goes to the TV opens the phone's page about it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h924dp-port-xhdpi", application = android.app.Application::class)
class OpensRemoteTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val touch = TabletPill(byFinger = true)

    private val living = NearbyTv("a", "Living Room TV", "", 1)
    private val film = TvState("Heat", kind = TvState.Kind.VIDEO, playing = true, positionMs = 60_000, durationMs = 10_000_000, canSkip = true, canSeek = true, film = OnTvFilm(chapters = listOf(OnTvChapter("Opening", 0))))
    private var client: TvLinkClient? = null

    /** A link whose messages go nowhere. */
    private fun link(to: TvLinkClient?) {
        client = to
        PhoneTvLink::class.java.getDeclaredField("client").apply { isAccessible = true }.set(PhoneTvLink, to)
    }

    @Before fun connected() {
        touch.touch()
        val socket = SSLSocketFactory.getDefault().createSocket() as SSLSocket
        val made = TvLinkClient::class.java.declaredConstructors.first { it.parameterCount == 6 }.apply { isAccessible = true }
            .newInstance(socket, DataInputStream(ByteArray(0).inputStream()), DataOutputStream(ByteArrayOutputStream()), "a", "Living Room TV", "phone")
        link(made as TvLinkClient)
        PhoneTvLink.pretend(PhoneTvState(listOf(living), living, connected = true, now = film, heardAt = SystemClock.elapsedRealtime()))
    }

    @After fun clear() {
        PhoneTvPages.close()
        client?.close()
        link(null)
        PhoneTvLink.pretend(PhoneTvState())
    }

    private lateinit var nav: NavHostController

    private fun app() = compose.setContent {
        NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
            nav = rememberNavController()
            NavHost(nav, "home") {
                composable("home") {}
                composable("player/{contentType}/{contentId}") { playsOnTv(nav, it) }
            }
            if (PhoneTvPages.isOpen) MobileSheet(onDismiss = PhoneTvPages::close, fills = true) { TvPages(PhoneTvLink.state.value) {} }
        } }
    }

    @Test fun `a film started here opens the page about it, over the page it was started from`() {
        app()
        compose.runOnIdle { nav.navigate("player/movie/tt1") }
        compose.waitForIdle()
        assertTrue(PhoneTvPages.isOpen)
        assertEquals("home", nav.currentDestination?.route)
        compose.onNodeWithText("Heat").assertIsDisplayed()
        compose.onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(R.string.tv_link_remote)).assertIsDisplayed()
        touch.picture(compose, "opens-remote")
        // Closed by hand it stays closed until something else is started.
        compose.runOnIdle { PhoneTvPages.close() }
        compose.waitForIdle()
        assertFalse(PhoneTvPages.isOpen)
        compose.runOnIdle { nav.navigate("player/youtube/youtube:abc") }
        compose.waitForIdle()
        assertTrue(PhoneTvPages.isOpen)
    }

    @Test fun `what stays on the phone doesn't open it`() {
        app()
        compose.runOnIdle { nav.navigate("player/cloud/x") }
        compose.waitForIdle()
        assertFalse(PhoneTvPages.isOpen)
        assertEquals("player/{contentType}/{contentId}", nav.currentDestination?.route)
    }

    @Test fun `a channel someone picked opens it, a reconnect and songs don't`() {
        assertFalse(PlayOnTv.takesChannel("k", "One", picked = false))
        assertTrue(PlayOnTv.takesSongs(listOf(Song("s", "Song", "Someone", null)), 0))
        assertFalse(PhoneTvPages.isOpen)
        assertTrue(PlayOnTv.takesChannel("k", "One", picked = true))
        assertTrue(PhoneTvPages.isOpen)
    }
}
