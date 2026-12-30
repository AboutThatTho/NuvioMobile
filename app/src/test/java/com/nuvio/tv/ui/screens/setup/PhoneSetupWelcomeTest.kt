package com.nuvio.tv.ui.screens.setup

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.launcher.DeviceAction
import com.nuvio.tv.core.launcher.LocalAdbSetup
import com.nuvio.tv.core.launcher.PairingCodeNeededException
import com.nuvio.tv.core.launcher.PhonePairingSession
import com.nuvio.tv.core.launcher.PhonePairingSession.State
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

    /** What the TV's own setup answers. */
    private var result: Result<Unit> = Result.success(Unit)
    private var runs = 0
    private val setup = object : LocalAdbSetup {
        override suspend fun setUp(pairingPort: Int?, pairingCode: String?, connectPort: Int?, onStep: (SetupStep) -> Unit): Result<Unit> {
            runs++
            onStep(SetupStep.CONNECT)
            return result
        }
        override suspend fun run(action: DeviceAction, connectPort: Int?) = Result.success("")
    }

    private val session = PhonePairingSession(ApplicationProvider.getApplicationContext<Context>(), setup)
    private val calls = mutableListOf<String>()

    private fun show() {
        compose.setContent {
            NuvioTheme { PhoneSetupWelcome(session, false, { true }, {}, { calls += "tv" }, { calls += "skip" }, { calls += "done" }) }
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

    @Test fun `once a phone has the page the TV shows the steps, and the code again when asked, until it is scanned`() {
        session.startPhoneServer()
        val url = session.phoneUrl
        assumeNotNull(url)
        show()
        compose.onNodeWithText("Scan to Get Started").assertExists()
        URL(url).readText()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Setting Up Your TV")).fetchSemanticsNodes().isNotEmpty() }
        result = Result.failure(PairingCodeNeededException())
        session.submit(null)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Show the QR Code")).fetchSemanticsNodes().isNotEmpty() }
        button("Show the QR Code").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Scan to Get Started")).fetchSemanticsNodes().isNotEmpty() }
        URL(url).readText()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Setting Up Your TV")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `a run that fails says why on the TV, and Try Again runs it once more without the phone`() {
        session.startPhoneServer()
        val url = session.phoneUrl
        assumeNotNull(url)
        result = Result.failure(IllegalStateException("The TV closed the connection."))
        URL(url).readText()
        show()
        session.submit(null)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Setup Didn't Finish")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(SetupStep.CONNECT, (session.state.value as PhonePairingSession.State.Failed).step)
        button("Try Again").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { runs == 2 }
    }

    @Test fun `every moment of the steps leaves nothing cut off, and its buttons work`() {
        val long = "\"Allow debugging?\" wasn't answered on the TV. Try again, tick Always allow, then choose OK. If the TV doesn't ask, turn ADB debugging off and on first."
        val moments = listOf(
            State.Idle to SignInMark.WAITING, State.NeedsCode to SignInMark.WAITING,
            State.Working(SetupStep.PROMPTS_AHEAD) to SignInMark.WAITING, State.Working(SetupStep.NOTIFICATIONS) to SignInMark.DONE,
            State.Failed(long, SetupStep.CONNECT) to SignInMark.WAITING, State.Done() to SignInMark.WAITING, State.Done(incomplete = true) to SignInMark.SKIPPED
        )
        var now by mutableStateOf(moments.first())
        compose.setContent {
            NuvioTheme {
                SetupProgressPage(now.first, now.second, false, { calls += "retry" }, { calls += "code" }, { calls += "switches" }, { calls += "skip sign-in" }, { calls += "skip" }, { calls += "help" })
            }
        }
        for (moment in moments) {
            now = moment
            compose.waitForIdle()
            compose.assertNothingCutOff { compose.waitForIdle() }
        }
        fun press(text: String) = button(text).performSemanticsAction(SemanticsActions.OnClick)
        now = moments[4]; compose.waitForIdle(); press("Try Again"); press("Skip Launcher Setup")
        now = moments[5]; compose.waitForIdle(); press("Show the QR Code"); press("Skip Sign-In")
        now = moments[0]; compose.waitForIdle(); press("Check TV Settings")
        assertEquals(listOf("retry", "skip", "code", "skip sign-in", "switches"), calls)
    }
}
