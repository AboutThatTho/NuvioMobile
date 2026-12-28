package com.nuvio.tv.ui.testing

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createComposeRule
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A name as long as they come, for pages drawn in a test. */
const val LONG_NAME = "The Long Way Home After Midnight, Live From the Old Harbour Hall"

/**
 * A page drawn on all five screens (docs/THEME.md, "Checks on five screens"): on the TV nothing is cut off and the remote reaches
 * everything; on a phone and a tablet, both ways up, everything can be tapped. Then it is compared with its saved picture.
 * Draw it with [LONG_NAME] and made-up data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = Screens.TV, application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class EveryScreen(private val name: String) {
    @get:Rule val compose = createComposeRule()

    @Composable protected abstract fun Page()

    /** What the remote isn't meant to get to, or what lies over something on purpose. */
    protected open fun skip(control: String) = false

    @After fun everyScreenAfter() { MobileMode.touchscreen = null; MobileMode.phoneDevice = false }

    @Test fun `on a TV`() {
        asTelevision()
        show()
        compose.assertLooksAsSaved("$name tv")
        compose.assertNothingCutOff(::skip) { settle() }
        compose.assertRemoteReachesAll(::skip) { settle() }
    }

    @Test @Config(qualifiers = Screens.PHONE) fun `on a phone`() = touched("phone")
    @Test @Config(qualifiers = Screens.PHONE_SIDEWAYS) fun `on a phone held sideways`() = touched("phone sideways")
    @Test @Config(qualifiers = Screens.TABLET) fun `on a tablet`() = touched("tablet")
    @Test @Config(qualifiers = Screens.TABLET_SIDEWAYS) fun `on a tablet held sideways`() = touched("tablet sideways")

    private fun touched(screen: String) {
        MobileMode.touchscreen = true
        show()
        compose.assertLooksAsSaved("$name $screen")
        compose.assertTapsFit()
    }

    private fun show() {
        val remote = object : InputModeManager {
            override val inputMode = InputMode.Keyboard
            override fun requestInputMode(inputMode: InputMode) = true
        }
        compose.setContent { NuvioTheme { CompositionLocalProvider(LocalInputModeManager provides remote) {
            Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { Page() }
        } } }
        settle()
    }

    private fun settle() { compose.mainClock.advanceTimeBy(600); compose.waitForIdle() }
}
