package com.nuvio.tv.youtube

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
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

    private fun open(download: Boolean) = compose.setContent {
        NuvioTheme {
            ShortsMoreMenu(
                title = "Little Blep Cat", downloaded = false, info = null, channelHidden = false,
                onDownload = if (download) ({ picked += "download" }) else null,
                onPlaylists = { picked += "playlists" }, onDislike = {}, onChannel = { _, _ -> }, onHideChannel = {}, onDismiss = {},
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

    @Test fun `beside the Short it has a button of its own instead`() {
        open(download = false)
        row(R.string.nutube_label_dislike).assertIsDisplayed()
        row(R.string.nutube_download).assertDoesNotExist()
    }
}
