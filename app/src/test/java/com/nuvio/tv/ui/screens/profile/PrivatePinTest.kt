package com.nuvio.tv.ui.screens.profile

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Private PIN Keypad: a row lights up as a whole, and Left, OK or Right types its digit (Discord, Dec 27). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrivatePinTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()

    @After fun clear() { MobileMode.phoneDevice = false; PrivatePin.set(app, false) }

    @Test fun `each digit has its press`() {
        val left = KeyEvent.KEYCODE_DPAD_LEFT; val ok = KeyEvent.KEYCODE_DPAD_CENTER; val right = KeyEvent.KEYCODE_DPAD_RIGHT
        val down = KeyEvent.KEYCODE_DPAD_DOWN; val up = KeyEvent.KEYCODE_DPAD_UP
        val keys = PrivatePinKeys()
        val typed = listOf(up, left, ok, right, down, left, ok, right, down, left, ok, right, down, up, left).mapNotNull(keys::press)
        assertEquals("12345678904", typed.joinToString(""))
        assertEquals("the row stays where it was left", 1, keys.row)
    }

    @Test fun `a held key counts once, and Back deletes before it leaves`() {
        val keys = PrivatePinKeys()
        var pin = ""
        var left = 0
        fun send(code: Int, repeat: Int = 0) = keys.handle(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, repeat), pin.isEmpty(), { pin += it }, { pin = pin.dropLast(1) }, { left++ })
        repeat(5) { send(KeyEvent.KEYCODE_DPAD_CENTER, it) }
        assertEquals("2", pin)
        send(KeyEvent.KEYCODE_BACK)
        assertEquals("" to 0, pin to left)
        send(KeyEvent.KEYCODE_BACK)
        assertEquals(1, left)
    }

    private fun show(page: @Composable () -> Unit) {
        PrivatePin.set(app, true)
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { page() } } }
        compose.mainClock.autoAdvance = false // The box's cursor blinks for ever
        compose.mainClock.advanceTimeBy(1_000)
    }

    @Test fun `a profile's PIN goes in with the arrows, and everything fits`() {
        val sent = mutableListOf<String>()
        show { ProfilePinOverlay(ProfilePinOverlayState.Unlock(UserProfile(6, "Test", "#1E88E5")), false, null, {}, {}, { sent += it }) }
        compose.picture("private pin")
        for (text in listOf("Test", "Up and Down choose")) compose.onNodeWithText(text, substring = true).assertIsDisplayed()
        for (digit in 0..9) compose.onNodeWithText("$digit").assertIsDisplayed()
        for (key in listOf(Key.DirectionLeft, Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionCenter, Key.DirectionRight)) {
            compose.onNode(hasSetTextAction()).performKeyInput { pressKey(key) }
            compose.mainClock.advanceTimeBy(100)
        }
        assertEquals(listOf("1089"), sent)
    }

    @Test fun `the Live TV PIN is checked at its last digit`() {
        val sent = mutableListOf<String>()
        show { PinInputDialog("Enter PIN", "PIN", "OK", length = 5, wrong = false, onDismiss = {}, onConfirm = { sent += it }) }
        compose.picture("private pin live tv")
        repeat(5) {
            compose.onNode(hasContentDescription("PIN", substring = true)).performKeyInput { pressKey(Key.DirectionCenter) }
            compose.mainClock.advanceTimeBy(100)
        }
        assertEquals(listOf("22222"), sent)
    }

    @Test fun `a new Live TV PIN has four digits, typed twice`() {
        val saved = mutableListOf<String>()
        show { NewPinDialog(onDismiss = {}, onSave = { saved += it }) }
        fun type(key: Key) = repeat(4) {
            compose.onNode(hasContentDescription("PIN", substring = true)).performKeyInput { pressKey(key) }
            compose.mainClock.advanceTimeBy(500)
        }
        type(Key.DirectionCenter); type(Key.DirectionLeft)
        compose.onNodeWithText("did not match", substring = true).assertExists()
        type(Key.DirectionCenter)
        assertEquals(emptyList<String>(), saved)
        type(Key.DirectionCenter)
        assertEquals(listOf("2222"), saved)
    }

    /** Android 13 and later hand Back to the window, not to the keys (seen on the Android 14 emulator, Dec 29). */
    @Test fun `Android's own Back deletes a digit, then closes, and a new PIN starts at the first row`() {
        var closed = 0
        val sent = mutableListOf<String>()
        show { PinInputDialog("Enter PIN", "PIN", "OK", length = 4, wrong = false, onDismiss = { closed++ }, onConfirm = { sent += it }) }
        fun type(keys: List<Key>) = keys.forEach { key ->
            compose.onNode(hasContentDescription("PIN", substring = true)).performKeyInput { pressKey(key) }
            compose.mainClock.advanceTimeBy(100)
        }
        fun back() {
            compose.runOnUiThread { (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() }
            compose.mainClock.advanceTimeBy(100)
        }
        type(listOf(Key.DirectionLeft, Key.DirectionRight)); back()
        assertEquals(0, closed)
        type(listOf(Key.DirectionDown, Key.DirectionCenter, Key.DirectionDown, Key.DirectionDown, Key.DirectionLeft))
        type(listOf(Key.DirectionLeft, Key.DirectionLeft, Key.DirectionLeft, Key.DirectionLeft))
        assertEquals(listOf("1507", "1111"), sent)
        back()
        assertEquals(1, closed)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun `a phone keeps its keyboard`() {
        var used = true
        MobileMode.phoneDevice = true
        show { used = rememberPrivatePin() }
        assertEquals(false, used)
    }
}
