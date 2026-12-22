package com.nuvio.tv.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The picture-in-picture window as drawn: its buttons, and the slide between spots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land", application = android.app.Application::class)
class PipFrameTest {
    @get:Rule val compose = createComposeRule()

    @Before fun show() {
        PipWindow.onShowing(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme {
                Box(Modifier.fillMaxSize()) { PipFrame(playing = true) { Box(Modifier.fillMaxSize().testTag("picture")) } }
            }
        }
        settle()
    }

    @After fun hide() = PipWindow.onShowing(false)

    private fun settle(ms: Long = 1_000) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    private fun left() = compose.onNodeWithTag("picture").getUnclippedBoundsInRoot().left.value

    @Test fun `the buttons are up only while the window has the highlight, pause first`() {
        compose.onNodeWithContentDescription("Pause").assertDoesNotExist()
        PipWindow.focus()
        settle()
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed().assertIsSelected()
        PipWindow.press(PipControl.MOVE)
        settle()
        compose.onNodeWithContentDescription("Pause").assertDoesNotExist()
    }

    @Test fun `a move slides across quickly instead of jumping`() {
        val start = left()
        val dx = if (PipWindow.spot.column == 0) 1 else -1
        PipWindow.focus()
        PipWindow.move(dx, 0)
        settle(80)
        val midway = left()
        settle(400)
        val end = left()
        settle()
        assertTrue("$start $midway $end", (midway - start) * dx > 1f && (end - midway) * dx > 1f)
        assertEquals("still sliding after half a second", left(), end, 1f)
    }
}
