package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.nuvio.tv.livetv.ui.SideMenuSize
import com.nuvio.tv.livetv.ui.groupButtonAt
import com.nuvio.tv.livetv.ui.shrinkToFit
import com.nuvio.tv.livetv.ui.sizedAsPages
import com.nuvio.tv.ui.screens.discover.DiscoverHeroFit
import com.nuvio.tv.ui.screens.discover.HERO_LOGO
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.youtube.HeaderAccount
import com.nuvio.tv.youtube.YouTubeAccountState
import com.nuvio.tv.youtube.YtAccount
import com.nuvio.tv.youtube.headerAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What gives way on a phone held sideways, and the phone's Apps page, guide groups and nuTube line. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w840dp-h390dp-land-mdpi", application = LayoutTestApp::class)
class MobileSidewaysTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `pills fill the line, two upright and more sideways`() {
        assertEquals(181.dp, filledPillWidth(379.dp, 258.dp, 16.dp))
        assertEquals(178.dp, filledPillWidth(760.dp, 258.dp, 16.dp))
        // Never wider than the room, whatever the names.
        for (room in 300..900 step 7) {
            val pill = filledPillWidth(room.dp, 440.dp, 16.dp)
            val columns = ((room + 16) / (pill.value + 16)).toInt()
            assertTrue("$room", columns >= 1 && room - (pill.value * columns + 16 * (columns - 1)) <= columns)
        }
    }

    @Test
    fun `the hero's logo takes what is left under the top bar`() {
        assertEquals(86.dp, sidewaysLogoHeight(411.dp, 130.dp, 86.dp))
        assertEquals(58.dp, sidewaysLogoHeight(411.dp, 201.dp, 86.dp))
        assertEquals(32.dp, sidewaysLogoHeight(360.dp, 230.dp, 86.dp))
    }

    @Test
    fun `the groups' line starts with All Groups`() {
        assertNull(groupButtonAt(-1))
        assertEquals(0, groupButtonAt(0))
        assertEquals(6, groupButtonAt(5))
    }

    @Test
    fun `nuTube's line shows the last account until this one is known`() {
        val last = HeaderAccount(true, "old")
        assertEquals(last, headerAccount(YouTubeAccountState(), last))
        assertEquals(HeaderAccount(false, null), headerAccount(YouTubeAccountState(checked = true), last))
        val me = YtAccount(1, "Me", null, "new", selected = true)
        assertEquals(HeaderAccount(true, "new"), headerAccount(YouTubeAccountState(signedIn = true, checked = true, accounts = listOf(me)), last))
    }

    /** The hero's lines on a page with [room] for them: a logo of 56 and 60 of other lines, with 8 between. */
    private fun hero(room: Dp) = compose.setContent {
        Box(Modifier.height(room)) {
            DiscoverHeroFit(8.dp) {
                Box(Modifier.layoutId(HERO_LOGO).testTag("logo").width(100.dp).height(56.dp))
                Box(Modifier.testTag("buttons").size(100.dp, 60.dp))
            }
        }
    }

    @Test
    fun `Discover's logo gets smaller so the names under the buttons stay clear`() {
        hero(104.dp)
        compose.onNodeWithTag("logo").assertHeightIsEqualTo(36.dp)
        assertEquals(104.dp, compose.onNodeWithTag("buttons").getBoundsInRoot().bottom)
    }

    @Test
    fun `Discover's logo keeps its size where there is room`() {
        hero(300.dp)
        compose.onNodeWithTag("logo").assertHeightIsEqualTo(56.dp)
    }

    @Test
    fun `Settings under the menu's pages is as small as they are`() {
        compose.setContent {
            val size = remember { SideMenuSize() }
            Column {
                Box(Modifier.shrinkToFit(true, 300.dp, .5f, size).size(100.dp, 400.dp))
                Box(Modifier.testTag("settings").sizedAsPages(true, size).size(100.dp, 48.dp))
            }
        }
        compose.waitForIdle()
        assertEquals(36f, compose.onNodeWithTag("settings").getBoundsInRoot().height.value, 1f)
    }
}
