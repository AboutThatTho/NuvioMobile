package com.nuvio.tv.livetv.ondemand

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.nuvio.tv.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where the app goes when a movie only the provider knows has ended. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class OnDemandAfterPlayTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var nav: NavHostController
    private val provider = "nuviovod:movie:1:1000001"

    @Before fun pages() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, "home") {
                listOf("home", "ondemand", Screen.Stream.route, Screen.Player.route).forEach { page -> composable(page) { Text(page.substringBefore('/')) } }
            }
        }
        compose.waitForIdle()
    }

    private fun open(vararg pages: String) = compose.runOnUiThread { pages.forEach { nav.navigate(it) } }
    private fun page() = compose.runOnIdle { nav.currentDestination?.route }
    private fun leave(id: String?): Boolean = compose.runOnUiThread<Boolean> { nav.leaveProviderTitle(id) }

    @Test fun `it goes back to On Demand, however often the player says it ended`() {
        open("ondemand", "player/a/b")
        repeat(3) { assertTrue(leave(provider)) }
        assertEquals("ondemand", page())
    }

    @Test fun `it goes past the list of sources`() {
        open("ondemand", Screen.Stream.createRoute(videoId = provider, contentType = "movie", title = "A movie"), "player/a/b")
        repeat(2) { leave(provider) }
        assertEquals("ondemand", page())
    }

    @Test fun `any other title goes on as before`() {
        open("ondemand", "player/a/b")
        assertFalse(leave("tt0111161"))
        assertFalse(leave(null))
        assertEquals(Screen.Player.route, page())
    }
}
