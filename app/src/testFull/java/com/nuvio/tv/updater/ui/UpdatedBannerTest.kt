package com.nuvio.tv.updater.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The "Updated to ..." banner by remote and by touch. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpdatedBannerTest {
    @get:Rule val compose = createComposeRule()

    private var opened = 0
    private var dismissed = 0
    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private fun settle() {
        Snapshot.sendApplyNotifications()
        repeat(4) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun show(tv: Boolean = true, paused: Boolean = false) {
        if (tv) asTelevision()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalInputModeManager provides remote) {
                    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                        UpdatedBanner("1.3.0-beta.2", { opened++ }, { dismissed++ }, paused)
                    }
                }
            }
        }
        repeat(2) { settle() }
    }

    @Test
    fun `OK opens the release notes, which have the highlight`() {
        show()
        compose.picture("updated banner tv")
        compose.onNodeWithText("Release Notes").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        assertEquals(1, opened)
        assertEquals(0, dismissed)
    }

    @Test
    fun `Down gives the remote back and the banner stays`() {
        show()
        compose.onNodeWithText("Release Notes").performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        compose.onNodeWithText("Release Notes").assertExists().assertIsNotFocused()
        compose.onNodeWithText("Dismiss").assertIsNotFocused()
        assertEquals(0, dismissed)
        compose.picture("updated banner tv let go")
    }

    @Test
    fun `it closes by itself after 20 seconds`() {
        show()
        compose.mainClock.advanceTimeBy(15_000)
        assertEquals(0, dismissed)
        compose.mainClock.advanceTimeBy(6_000)
        assertEquals(1, dismissed)
    }

    @Test
    fun `its time holds while the release notes are open`() {
        show(paused = true)
        compose.mainClock.advanceTimeBy(30_000)
        assertEquals(0, dismissed)
    }

    @Test
    fun `nothing is cut off`() {
        show(paused = true)
        compose.onNodeWithText("Release Notes").performKeyInput { pressKey(Key.DirectionRight) }
        settle()
        compose.onNodeWithText("Dismiss").assertIsFocused()
        compose.picture("updated banner tv last")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-television-xhdpi")
    fun `nothing is cut off with the longest names`() {
        show(paused = true)
        compose.picture("updated banner tv ru")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun `a tap opens the release notes on a phone, where nothing is highlighted`() {
        show(tv = false)
        compose.picture("updated banner phone")
        compose.assertTapsFit()
        compose.onNodeWithText("Release Notes").assertIsNotFocused().performTouchInput { down(center); up() }
        repeat(3) { settle() }
        assertEquals(1, opened)
    }

    @Test
    @Config(qualifiers = "ru-w360dp-h740dp-port-xhdpi")
    fun `the longest names fit a narrow phone`() {
        show(tv = false)
        compose.picture("updated banner phone ru")
        compose.assertTapsFit()
    }
}
