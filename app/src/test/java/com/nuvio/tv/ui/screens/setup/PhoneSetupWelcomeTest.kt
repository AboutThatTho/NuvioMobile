package com.nuvio.tv.ui.screens.setup

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.DeviceAction
import com.nuvio.tv.core.launcher.LocalAdbSetup
import com.nuvio.tv.core.launcher.PhonePairingSession
import com.nuvio.tv.core.launcher.SetupStep
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The setup's first screen: the QR code, "Not Now", and everything else behind the "?" or shown when it's needed. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSetupWelcomeTest {
    @get:Rule val compose = createComposeRule()

    private object NoSetup : LocalAdbSetup {
        override suspend fun setUp(pairingPort: Int?, pairingCode: String?, connectPort: Int?, onStep: (SetupStep) -> Unit) = Result.success(Unit)
        override suspend fun run(action: DeviceAction, connectPort: Int?) = Result.success("")
    }

    private val session = PhonePairingSession(ApplicationProvider.getApplicationContext<Context>(), NoSetup)
    private val calls = mutableListOf<String>()

    private fun show() {
        compose.setContent {
            NuvioTheme { PhoneSetupWelcome(session, false, {}, { emptyList() }, null, {}, { calls += "tv" }, { calls += "skip" }, { calls += "done" }) }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    private val help = hasContentDescription("Need Help?") and hasClickAction()
    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())

    @After fun stop() = session.stop()

    @Test fun `the focus starts on the help, with Not Now beside it`() {
        show()
        compose.onNode(help).assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        button("Skip Launcher Setup").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(listOf("skip"), calls)
    }

    @Test fun `the help has the check of the TV and the setup without a phone`() {
        show()
        compose.onNode(help).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(500)
        button("Check TV Settings").assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        button("Set Up Without a Phone").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(listOf("tv"), calls)
    }

    @Test fun `a phone that connects while debugging is off brings up the TV's switches`() {
        session.startPhoneServer()
        val url = session.phoneUrl
        assumeNotNull(url) // A machine without a network has no page to open.
        assumeFalse(session.readSwitches().debugging) // An emulator on this machine answers on the debugging port.
        show()
        compose.onNodeWithText("Check TV Settings").assertDoesNotExist()
        URL(url).readText()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Check TV Settings")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `a phone still on the service's page after signing in is called back, until it is`() {
        session.startPhoneServer()
        val url = session.phoneUrl
        assumeNotNull(url)
        URL("$url/api/status?away=1").readText()
        show()
        val callBack = hasText("Connected. Close the sign-in page on your phone, or scan this code again.")
        compose.waitUntil(5_000) { compose.onAllNodes(callBack).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5_000) { URL("$url/api/status").readText(); compose.onAllNodes(callBack).fetchSemanticsNodes().isEmpty() }
    }

    @Test fun `the longest Fire TV texts leave nothing cut off`() {
        val failure = "\"Allow debugging?\" wasn't answered on the TV. Try again, tick Always allow, then choose OK. If the TV doesn't ask, turn ADB debugging off and on first."
        var failed by mutableStateOf(false)
        compose.setContent {
            NuvioTheme {
                PhoneSetupPage(
                    phoneUrl = "http://192.168.100.100:8091",
                    body = stringResource(if (failed) R.string.setup_failed_retry else R.string.setup_scan_body),
                    status = if (failed) stringResource(R.string.self_setup_failed, failure) else stringResource(R.string.preflight_debug_fire_note),
                    tone = if (failed) PhoneSetupTone.FAILED else PhoneSetupTone.BUSY,
                    helpFocus = remember { FocusRequester() }, onSkip = {}, onHelp = {}
                )
            }
        }
        compose.waitForIdle()
        compose.assertNothingCutOff { compose.waitForIdle() }
        failed = true
        compose.waitForIdle()
        compose.assertNothingCutOff { compose.waitForIdle() }
    }
}
