package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import com.nuvio.tv.livetv.mui.MuiScale
import com.nuvio.tv.livetv.mui.MuiTheme
import com.nuvio.tv.livetv.ondemand.MuiDownloadVideoCard
import com.nuvio.tv.livetv.ondemand.VodDownload
import com.nuvio.tv.livetv.ondemand.VodDownloadStatus
import com.nuvio.tv.ui.screens.home.HomeTopBarHeader
import com.nuvio.tv.ui.screens.home.HomeTopBarTestApp
import com.nuvio.tv.ui.testing.LONG_NAME
import com.nuvio.tv.ui.testing.Screens
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.screens.home.LauncherClockVisibility
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Rows of small round buttons on a phone held sideways, where pages are drawn smaller: each still has a finger's room of its own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = Screens.PHONE_SIDEWAYS, application = HomeTopBarTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallRoundButtonsTest {
    @get:Rule val compose = createComposeRule()

    @Before fun phone() { MobileMode.touchscreen = true }
    @After fun after() { MobileMode.touchscreen = null; MobileMode.phoneDevice = false }

    private fun check(page: @Composable () -> Unit) {
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize()) { page() } } }
        compose.waitForIdle()
        compose.assertTapsFit()
    }

    @Test fun `a downloaded video's buttons`() = check {
        val video = VodDownload("v", LONG_NAME, VodDownloadStatus.COMPLETE, bytes = 9_000_000, video = true, videoId = "a", channel = "Channel", channelId = "c", durationSec = 700)
        MuiTheme { MuiScale { MuiDownloadVideoCard(video, false, Modifier.fillMaxSize(), {}, {}, {}, {}, {}, {}) } }
    }

    /** The menu's button is in the middle of 38 dp there (MainSidebarModern.kt). */
    @Test @Config(qualifiers = Screens.TABLET_SIDEWAYS) fun `Home's bar is level with a tablet's menu button`() {
        check { Box(Modifier.fillMaxSize()) { HomeTopBarHeader({}, {}, Modifier.align(Alignment.TopEnd)) } }
        val gear = compose.onNode(hasContentDescription("Settings") and hasClickAction()).getUnclippedBoundsInRoot()
        assertEquals(38f, (gear.top + gear.bottom).value / 2, 1f)
    }

    @Test fun `Home's bell and settings`() {
        LauncherClockVisibility.setShown(androidx.test.core.app.ApplicationProvider.getApplicationContext(), LauncherClockVisibility.Spot.NOTIFICATIONS_BUTTON, true)
        check { Box(Modifier.fillMaxSize()) { HomeTopBarHeader({}, {}, Modifier.align(Alignment.TopEnd)) } }
    }
}
