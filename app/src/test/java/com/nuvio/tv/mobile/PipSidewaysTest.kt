package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.nuvio.tv.launcher.PipFrame
import com.nuvio.tv.launcher.PipWindow
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The small window on a phone held sideways. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w915dp-h412dp-land", application = android.app.Application::class)
class PipSidewaysTest {
    @get:Rule val compose = createComposeRule()

    @Before fun show() {
        MobileMode.heldView = null
        PipWindow.onShowing(true)
        repeat(3) { PipWindow.move(1, 0); PipWindow.move(0, 1) }
    }

    @After fun hide() = PipWindow.onShowing(false)

    /** Those of a title's page end 222 dp down. */
    @Test fun `it stays under a title page's row of buttons`() {
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize()) { PipFrame(playing = true) { Box(Modifier.fillMaxSize().testTag("picture")) } } } }
        val window = compose.onNodeWithTag("picture", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$window", window.top.value > 224f)
        assertTrue("$window", window.right.value - window.left.value > 260f)
    }
}
