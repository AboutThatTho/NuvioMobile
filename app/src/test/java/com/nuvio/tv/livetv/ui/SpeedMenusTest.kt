package com.nuvio.tv.livetv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.ui.screens.player.SpeedSelectionDialog
import com.nuvio.tv.ui.testing.MenuPage
import com.nuvio.tv.ui.testing.assertNothingCutOff
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The speed menus: More on catch-up and recordings, its Playback Speed page, and the other players' dialog. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class SpeedMenusTest {
    @get:Rule val compose = createComposeRule()
    private val page = MenuPage(compose)

    @Composable private fun Gear(startPage: String, speed: Float?) = GearPanel(
        startPage = startPage, speed = speed,
        audioOptions = emptyList(), subtitleOptions = emptyList(), moreSubtitleOptions = emptyList(), subtitleNote = null,
        onPickAudio = {}, onPickSubtitle = {}, onPickSleep = {}, streamInfo = { emptyList() }, bottom = 120.dp, background = "",
        isFavorite = false, recording = false, audioLabel = "English", captionsOn = false, sizeLabel = "Fit",
        sizeOptions = listOf("Fit" to true), onPickSize = {}, sleepLabel = "Off", timeAction = "Back to live", hidden = emptySet(),
        quickSettings = LiveTvSettings(), quickGroups = { emptyList() }, onQuickUpdate = {}, onBackground = {}, onToggle = {},
        onReset = {}, onRecord = {}, onFavorite = {}, onTimeAction = {}, onPrevious = {}, onSearch = {}, onReload = {},
        onHide = {}, onSettings = {}, onDismiss = {}, onMultiview = {}, channelName = "A channel with a long name"
    )

    private fun count(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun `More on catch-up has the speed, and nothing is cut off`() {
        page.show { Gear("", 1.75f) }
        assertEquals(1, count("1.75x"))
        compose.assertNothingCutOff { page.settle() }
    }

    @Test fun `More on a live channel has no speed`() {
        page.show { Gear("", null) }
        assertEquals(0, count("Playback Speed"))
    }

    @Test fun `every speed is on the page, and nothing is cut off`() {
        page.show { Gear("speed", 1.5f) }
        for (speed in listOf("0.25x", "0.5x", "0.75x", "Normal", "1.25x", "1.5x", "1.75x", "2.0x")) assertEquals(speed, 1, count(speed))
        compose.assertNothingCutOff { page.settle() }
    }

    @Test fun `nothing is cut off in the other players' dialog`() {
        page.show { SpeedSelectionDialog(currentSpeed = 1.75f, onSpeedSelected = {}, onDismiss = {}) }
        compose.assertNothingCutOff { page.settle() }
    }
}
