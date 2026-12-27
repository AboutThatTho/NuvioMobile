package com.nuvio.tv.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import com.nuvio.tv.ui.screens.settings.SettingsScreenHarness
import com.nuvio.tv.ui.screens.settings.SettingsTestApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings on an upright phone: an opened page has one title, and going back finds the list where it was. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xhdpi", application = SettingsTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSettingsPagesTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Before fun phone() { MobileMode.phoneDevice = true }

    @After fun clear() { MobileMode.phoneDevice = false }

    /** Where [name] is drawn; the TV's tab rail is there too, with no size. */
    private fun shown(name: String) = compose.onAllNodesWithText(name).fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.width > 0 && it.height > 0 }

    private fun settle() { compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle() }

    private fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle() }

    private fun open(name: String) {
        val harness = SettingsScreenHarness()
        compose.setContent { harness.Content() }
        compose.waitForIdle()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(name))
        compose.waitForIdle()
    }

    private fun openAndBack(name: String) {
        open(name)
        val before = shown(name).single().top
        compose.onNodeWithText(name).performClick()
        settle()
        assertEquals("times $name is written on its page", 1, shown(name).size)
        assertEquals("back arrows", 1, compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().size)
        back()
        assertEquals("where $name is in the list", before, shown(name).single().top, 2f)
    }

    @Test fun `Layout`() = openAndBack("Layout")

    @Test fun `Playback`() = openAndBack("Playback")

    @Test
    fun `a scrolled list stays where it was`() {
        open("Layout")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(6)
        compose.waitForIdle()
        assertTrue("the list is scrolled", shown("Search Settings").isEmpty())
        val before = shown("Playback").single().top
        compose.onNodeWithText("Playback").performClick()
        settle()
        back()
        assertEquals(before, shown("Playback").single().top, 2f)
    }

    @Test
    fun `a page inside a section has its own title, and its arrow goes back to the section where it was`() {
        open("Integrations")
        compose.onNodeWithText("Integrations").performClick()
        settle()
        compose.onNode(hasTestTag(com.nuvio.tv.ui.screens.settings.TrackingSettingsTestTags.OVERVIEW_LIST)).performScrollToNode(hasText("Playback Webhooks", ignoreCase = true))
        settle()
        compose.onNodeWithText("Playback Webhooks", ignoreCase = true).performClick()
        settle()
        assertEquals("the section's name", 0, shown("Integrations").size)
        compose.onNodeWithContentDescription("Back").performClick()
        settle()
        assertEquals("the section's page", 1, compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().size)
        compose.onNodeWithText("Playback Webhooks", ignoreCase = true).assertIsDisplayed()
        compose.onNodeWithText("TMDB").assertIsDisplayed()
    }
}
