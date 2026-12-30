package com.nuvio.tv.youtube

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The three dots of a Short open a menu that is on the screen, with Download in it on a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xhdpi", application = android.app.Application::class)
class ShortsMoreMenuTest {
    @get:Rule val compose = createComposeRule()

    private val picked = mutableListOf<String>()
    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)
    private fun row(id: Int) = compose.onNodeWithText(text(id))

    private fun open(download: Boolean, info: YtVideoInfo? = null) = compose.setContent {
        NuvioTheme {
            ShortsMoreMenu(
                title = "Little Blep Cat", downloaded = false, info = info, channelHidden = false, speed = 1.75f,
                onSpeed = { picked += "speed" }, onDownload = if (download) ({ picked += "download" }) else null,
                onPlaylists = { picked += "playlists" }, onDislike = {}, onDescription = { picked += "description" }, onHideChannel = {}, onDismiss = {},
            )
        }
    }

    @Test fun `Download is in the menu of an upright phone`() {
        open(download = true)
        row(R.string.nutube_save_to_playlist).assertIsDisplayed()
        row(R.string.nutube_label_dislike).assertIsDisplayed()
        row(R.string.nutube_download).assertIsDisplayed().performClick()
        assertEquals(listOf("download"), picked)
    }

    @Test fun `Description is in the menu, and opening the channel is not`() {
        open(download = false, info = mockk(relaxed = true) { every { channelId } returns "me" })
        row(R.string.nutube_open_channel).assertDoesNotExist()
        row(R.string.iptv_bar_description).assertIsDisplayed().performClick()
        assertEquals(listOf("description"), picked)
    }

    @Test fun `Playback Speed says the speed that is on`() {
        open(download = false)
        compose.onNodeWithText("1.75x", useUnmergedTree = true).assertIsDisplayed()
        row(R.string.player_speed_title).assertIsDisplayed().performClick()
        assertEquals(listOf("speed"), picked)
    }

    @Test fun `beside the Short it has a button of its own instead`() {
        open(download = false)
        row(R.string.nutube_label_dislike).assertIsDisplayed()
        row(R.string.nutube_download).assertDoesNotExist()
    }
}
