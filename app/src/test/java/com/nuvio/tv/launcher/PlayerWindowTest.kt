package com.nuvio.tv.launcher

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.player.PlaybackTimelineState
import com.nuvio.tv.ui.screens.player.PlayerUiState
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A player that goes on without its page: which ones can, and the way out and back on a TV. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television", application = android.app.Application::class)
class PlayerWindowTest {
    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var nav: NavHostController
    private var shown by mutableStateOf(true)

    private fun player(nuTube: Boolean = true, state: PlayerUiState = PlayerUiState(), time: PlaybackTimelineState = PlaybackTimelineState(duration = 60_000L)) =
        mockk<PlayerViewModel>(relaxed = true) {
            every { isYouTubePlayback() } returns nuTube
            every { exoPlayer } returns mockk<ExoPlayer>(relaxed = true)
            every { uiState } returns MutableStateFlow(state)
            every { playbackTimeline } returns MutableStateFlow(time)
        }

    @Before fun pages() {
        compose.setContent {
            if (!shown) return@setContent
            nav = rememberNavController()
            PlayerWindow.NavEffect(nav)
            Box(Modifier.fillMaxSize()) {
                NavHost(nav, "home") {
                    composable("home") { Text("Home page") }
                    composable(Screen.Player.route) { Text("Player page") }
                }
            }
        }
        openPlayer()
    }

    @After fun end() { compose.runOnIdle { PlayerWindow.session?.close() } }

    private fun openPlayer() {
        compose.runOnIdle { nav.navigate(Screen.Player.createRoute(streamUrl = "https://example.com/v", title = "A video")) }
        compose.onNodeWithText("Player page").assertIsDisplayed()
    }

    @Test fun `a TV's window is for nuTube, not for films`() {
        assertFalse(MobileMode.phoneDevice)
        assertTrue(PlayerWindow.canShrink(player()))
        assertFalse(PlayerWindow.canShrink(player(nuTube = false)))
    }

    @Test fun `a live video without a length can go too, one that hasn't started can't`() {
        assertTrue(PlayerWindow.canShrink(player(time = PlaybackTimelineState(isLive = true))))
        assertFalse(PlayerWindow.canShrink(player(time = PlaybackTimelineState())))
    }

    @Test fun `a picture that can't move keeps the old way`() {
        assertFalse(PlayerWindow.canShrink(player(state = PlayerUiState(tunnelingEnabled = true))))
        assertFalse(PlayerWindow.canShrink(player(state = PlayerUiState(internalPlayerEngine = InternalPlayerEngine.MVP_PLAYER))))
    }

    @Test fun `to the window and back it is the same page, and the player is never stopped`() {
        val player = player()
        val page = compose.runOnIdle { nav.currentBackStackEntry!!.id }
        compose.runOnIdle { assertTrue(PlayerWindow.shrink(context, player)) }
        compose.onNodeWithText("Home page").assertIsDisplayed()
        assertTrue(PlayerWindow.keeps(player) && PlayerWindow.shows(player))
        compose.runOnIdle { PlayerWindow.session!!.expand() }
        compose.onNodeWithText("Player page").assertIsDisplayed()
        assertEquals(page, compose.runOnIdle { nav.currentBackStackEntry!!.id })
        assertNull(PlayerWindow.session)
        verify(exactly = 0) { player.stopAndRelease() }
    }

    @Test fun `the window stays where it was put on a TV`() {
        PipWindow.load(context)
        PipWindow.move(0, -1)
        PipWindow.saveSpot(context)
        val spot = PipWindow.spot
        compose.runOnIdle { PlayerWindow.shrink(context, player()) }
        PipWindow.load(context)
        assertEquals(spot, PipWindow.spot)
    }

    @Test fun `sound alone goes on without a window`() {
        val player = player()
        compose.runOnIdle { assertTrue(PlayerWindow.keepSound(player)) }
        assertTrue(PlayerWindow.keeps(player))
        assertFalse(PlayerWindow.shows(player))
        compose.runOnIdle { PlayerWindow.session!!.close() }
        verify(exactly = 1) { player.stopAndRelease() }
    }

    @Test fun `it stops when the pages go, for another profile`() {
        val player = player()
        compose.runOnIdle { PlayerWindow.shrink(context, player) }
        shown = false
        compose.waitForIdle()
        assertNull(PlayerWindow.session)
        verify(exactly = 1) { player.stopAndRelease() }
    }

    @Test fun `another video opening stops it`() {
        val player = player()
        compose.runOnIdle { PlayerWindow.shrink(context, player) }
        openPlayer()
        compose.waitForIdle()
        assertNull(PlayerWindow.session)
        verify(exactly = 1) { player.stopAndRelease() }
    }
}
