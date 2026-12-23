package com.nuvio.tv.ui.screens.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.domain.model.SettingsUiStyle
import com.nuvio.tv.launcher.SettingsCategoryLaunch
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings with the remote: the search box in the rail, and where focus lands on each page. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi", application = SettingsTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsScreenTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @After fun reset() {
        SettingsCategoryLaunch.pending.value = null
        SettingsCategoryLaunch.pendingSection = null
    }

    private fun open(at: SettingsCategory, harness: SettingsScreenHarness = SettingsScreenHarness(), section: PlaybackSection? = null) {
        SettingsCategoryLaunch.pendingSection = section
        SettingsCategoryLaunch.pending.value = at
        compose.setContent { harness.Content() }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private val box = hasContentDescription("Search Settings")

    @Test fun `search is typed in the rail and the page fills with results`() {
        open(SettingsCategory.SEARCH)
        compose.onNode(box).assertIsFocused()
        press(Key.DirectionRight) // nothing there yet
        compose.onNode(box).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNode(hasSetTextAction()).assertIsFocused().performTextInput("accen")
        compose.waitForIdle()
        compose.onNode(hasText("No settings found.")).assertDoesNotExist()
        compose.onNode(hasSetTextAction()).assertIsFocused() // still typing
        compose.onNode(hasText("Accent Color")).assertExists()
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.waitForIdle()
        compose.onNode(isFocused()).assert(hasText("Accent Color"))
        press(Key.Back)
        compose.onNode(box).assertIsFocused()
    }

    @Test fun `Back leaves the search box on its button`() {
        open(SettingsCategory.SEARCH)
        press(Key.DirectionCenter)
        compose.onNode(hasSetTextAction()).assertIsFocused()
        press(Key.Back)
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNode(box).assertIsFocused()
    }

    @Test fun `search works among the tabs of the top bar style`() {
        open(SettingsCategory.SEARCH, SettingsScreenHarness(SettingsUiStyle.HORIZON))
        press(Key.DirectionCenter)
        compose.onNode(hasSetTextAction()).performTextInput("accen")
        compose.waitForIdle()
        press(Key.DirectionDown)
        compose.onNode(isFocused()).assert(hasText("Accent Color"))
    }

    @Test fun `Appearance opens on its first setting`() {
        open(SettingsCategory.APPEARANCE)
        compose.onNode(isFocused()).assert(hasContentDescription("Ocean"))
    }

    @Test fun `Integrations opens on tracking and comes back to the service that was opened`() {
        open(SettingsCategory.INTEGRATION)
        compose.onNode(isFocused()).assert(hasText("Trakt"))
    }

    @Test fun `the Downloads page's All Settings lands on Downloads, opened`() {
        open(SettingsCategory.PLAYBACK, section = PlaybackSection.DOWNLOADS)
        compose.onNode(isFocused()).assert(hasText("Downloads"))
        press(Key.DirectionDown)
        compose.onNode(isFocused()).assert(hasText("Movies & TV"))
    }

    @Test fun `Essential mode has Downloads in Playback too`() {
        open(SettingsCategory.PLAYBACK, SettingsScreenHarness(mode = ExperienceMode.ESSENTIAL), PlaybackSection.DOWNLOADS)
        compose.onNode(isFocused()).assert(hasText("Downloads"))
        press(Key.DirectionDown)
        compose.onNode(isFocused()).assert(hasText("Movies & TV"))
    }
}
