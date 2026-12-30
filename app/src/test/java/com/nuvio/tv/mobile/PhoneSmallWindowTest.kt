package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import com.nuvio.tv.launcher.PipFrame
import com.nuvio.tv.launcher.PipWindow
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
import org.robolectric.annotation.Config

/** Nuvio's small window going on as Android's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port", application = android.app.Application::class)
class PhoneSmallWindowTest {
    @get:Rule val compose = createComposeRule()

    @Before fun show() { MobileMode.heldView = null; PipWindow.onShowing(true) }
    @After fun hide() = PipWindow.onShowing(false)

    @Test fun `the picture fills Android's window alone, and is the same picture back in its corner`() {
        var outside by mutableStateOf(false)
        var pictures = 0
        compose.setContent {
            NuvioTheme {
                Box(Modifier.fillMaxSize().testTag("all")) {
                    PipFrame(playing = true, outside = outside) {
                        DisposableEffect(Unit) { pictures++; onDispose {} }
                        Box(Modifier.fillMaxSize().testTag("picture"))
                    }
                }
            }
        }
        fun picture() = compose.onNodeWithTag("picture", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val corner = picture()
        compose.runOnIdle { PipWindow.focus(); outside = true }
        compose.waitForIdle()
        assertEquals(compose.onNodeWithTag("all").getUnclippedBoundsInRoot(), picture())
        compose.onNodeWithContentDescription("Pause").assertDoesNotExist()
        compose.runOnIdle { PipWindow.leave(); outside = false }
        compose.waitForIdle()
        assertEquals(corner, picture())
        assertEquals("It would load again", 1, pictures)
    }

    /** Android's window is wide while the app behind it stays upright: that is no phone turning back. */
    @Test @Config(qualifiers = "w228dp-h128dp-land") fun `nothing covers the picture in Android's window`() {
        MobileMode.heldView = true
        PhoneSmallWindow.outside = true
        compose.setContent { NuvioTheme { MobileRotationCover("home") } }
        compose.onNodeWithTag("turning cover").assertDoesNotExist()
        compose.runOnIdle { PhoneSmallWindow.outside = false }
        compose.onNodeWithTag("turning cover").assertExists()
        MobileMode.heldView = null
    }

    /** The player's page closes after the window has its video. */
    @Test fun `a player that closes leaves the window its turn`() {
        val page = Any()
        val window = Any()
        PhoneSmallWindow.wants(null, page, true)
        PhoneSmallWindow.wants(null, window, true)
        PhoneSmallWindow.wants(null, page, false)
        assertTrue(MobileMode.pipReady)
        PhoneSmallWindow.wants(null, window, false)
        assertFalse(MobileMode.pipReady)
    }
}
