package com.nuvio.tv.launcher

import android.content.Context
import android.os.Looper
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.liskovsoft.mediaserviceinterfaces.ServiceManager
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.navigation.youtubeStartRoute
import com.nuvio.tv.youtube.YouTubeAccountScopes
import com.nuvio.tv.youtube.NuTubeLinks
import com.nuvio.tv.youtube.YouTubeProgress
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.openLink
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** However a video is opened, there is never a second player under it: one Back leaves it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television", application = android.app.Application::class)
class OnePlayerTest {
    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var nav: NavHostController

    @Before fun pages() {
        val viewModel = YouTubeViewModel(context, mockk(relaxed = true))
        // YouTube takes a moment to say what the video is
        val youTube = mockk<ServiceManager>(relaxed = true) { every { mediaItemService.getMetadata(any<String>()) } answers { Thread.sleep(400L); null } }
        mockkObject(YouTubeAccountScopes)
        every { YouTubeAccountScopes.engine(any(), any()) } returns youTube
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, Screen.Home.route) {
                composable(Screen.Home.route) { Text("Home page") }
                composable(Screen.YouTube.route) {
                    LaunchedEffect(Unit) {
                        NuTubeLinks.pending.collect { link ->
                            NuTubeLinks.pending.value = null
                            if (link != null) viewModel.openLink(link, {}) { id, title, picture -> nav.openPlayer(youtubeStartRoute(id, title, picture)) }
                        }
                    }
                    Text("nuTube page")
                }
                composable(Screen.Player.route) { Text("Player page") }
            }
        }
        compose.waitForIdle()
    }

    @After fun end() = unmockkObject(YouTubeAccountScopes)

    /** The pages from the top down, by Back. */
    private fun pagesByBack(): List<String> = compose.runOnIdle {
        generateSequence(nav.currentDestination?.route) { if (nav.popBackStack()) nav.currentDestination?.route else null }.map { it.substringBefore('/') }.toList()
    }

    private fun ask(id: String) = compose.runOnUiThread { runBlocking { openAsked(context, nav, PlayOnTvRequest(PlayOnTvRequest.Kind.NUTUBE, id)) } }

    private fun wait(until: () -> Boolean = { false }, ms: Long = 20_000L) {
        val end = System.currentTimeMillis() + ms
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(50L); shadowOf(Looper.getMainLooper()).idle(); compose.waitForIdle() }
    }

    private fun playing(id: String) {
        fun open() = nav.currentBackStackEntry?.arguments?.getString("contentId")
        wait({ open()?.endsWith(id) == true })
        assertEquals("${YouTubeProgress.ID_PREFIX}$id", open())
    }

    @Test fun `a video tapped again on the phone while the TV looks it up`() {
        repeat(3) { ask("aaaaaaaaaaa"); wait(ms = 100L) }
        playing("aaaaaaaaaaa")
        wait(ms = 2_000L) // Whatever else was asked for
        assertEquals(listOf("player", "youtube", "home"), pagesByBack())
    }

    @Test fun `a video asked for after Home was pressed over another`() {
        ask("aaaaaaaaaaa")
        playing("aaaaaaaaaaa")
        compose.runOnUiThread { nav.openMenuPage(Screen.Home.route) }
        compose.waitForIdle()
        ask("bbbbbbbbbbb")
        playing("bbbbbbbbbbb")
        assertEquals(listOf("player", "youtube", "home"), pagesByBack())
    }

    @Test fun `the same card pressed twice`() {
        compose.runOnUiThread { repeat(2) { nav.openPlayer(youtubeStartRoute("aaaaaaaaaaa", "", null)) } }
        compose.waitForIdle()
        assertEquals(listOf("player", "home"), pagesByBack())
    }
}
