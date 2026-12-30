package com.nuvio.tv.ui.pages

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.text.TextLayoutResult
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ondemand.ManageVodGroupsPanel
import com.nuvio.tv.livetv.ondemand.VodGroupEntry
import com.nuvio.tv.livetv.ondemand.VodKind
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.testing.LONG_NAME
import com.nuvio.tv.ui.testing.Screens
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertLooksAsSaved
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Manage VOD Groups with long names: by touch on a phone held either way, and as it always was on a TV and a sideways tablet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = Screens.PHONE, application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ManageVodGroupsPanelTest {
    @get:Rule val compose = createComposeRule()
    private var saved: List<VodGroupEntry>? = null

    @After fun reset() { MobileMode.touchscreen = null; MobileMode.phoneDevice = false }

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun show(name: String, touch: Boolean = true, saves: Boolean = true) {
        if (touch) MobileMode.touchscreen = true else asTelevision()
        val groups = (1..24).map { i ->
            val name = if (i == 2) LONG_NAME else "Group $i"
            VodGroupEntry("movie:p:$i", name, name, visible = i != 3, kind = if (i > 12) VodKind.SERIES else VodKind.MOVIE, sort = if (i == 4) "NAME_AZ" else null)
        }
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize()) {
            ManageVodGroupsPanel(groups, "Recently added", onDone = { edited, _ -> saved = edited }, onReset = {}, onDismiss = {})
        } } }
        compose.waitForIdle()
        if (saves) compose.assertLooksAsSaved("manage groups $name")
    }

    /** How many whole lines of groups are on screen at once, and that a name isn't squeezed to a letter or two. */
    private fun assertReadable(least: Int) {
        val names = (1..24).flatMap { i -> compose.onAllNodesWithText(if (i == 2) LONG_NAME else "Group $i", useUnmergedTree = true).fetchSemanticsNodes(false) }
        assertTrue("only ${names.size} groups on screen", names.size >= least)
        val long = compose.onNodeWithText(LONG_NAME, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("the name has ${long.size.width / 2} dp", long.size.width / 2 >= 200)
    }

    @Test fun `on an upright phone`() {
        show("phone")
        compose.assertTapsFit()
        assertReadable(5)
    }

    @Test @Config(qualifiers = Screens.PHONE_SIDEWAYS) fun `on a phone held sideways`() {
        show("phone sideways")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        compose.assertTapsFit()
        assertReadable(3)
    }

    @Test fun `the last group is reached, switched and saved by finger`() {
        show("phone", saves = false)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(24) // The first line is the buttons for the whole list
        compose.onNode(hasContentDescription("Group 24")).performClick()
        compose.onAllNodesWithText(text(R.string.iptv_od_done)).onFirst().performClick()
        compose.waitForIdle()
        assertEquals(listOf("movie:p:3", "movie:p:24"), saved?.filter { !it.visible }?.map { it.uid })
    }

    @Test @Config(qualifiers = Screens.TV) fun `on a TV`() = show("tv", touch = false)
    @Test @Config(qualifiers = Screens.TABLET_SIDEWAYS) fun `on a tablet held sideways`() = show("tablet sideways")
}
