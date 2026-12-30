package com.nuvio.tv.youtube

import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** nuTube's and Music's search box with a remote: Back puts the keyboard away for good, and the recent searches can be reached. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class NuTubeSearchBoxTest {
    @get:Rule val compose = createComposeRule()

    private val state = NuTubeSearchState()
    private val searched = mutableListOf<String>()
    private var keyboardUp = false
    private lateinit var view: View

    private fun openBox(recent: List<String> = listOf("lofi", "trailers")) {
        val keyboard = object : SoftwareKeyboardController {
            override fun show() { keyboardUp = true }
            override fun hide() { keyboardUp = false }
        }
        compose.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                NuvioTheme {
                    val page = remember { FocusRequester() }
                    Column {
                        Row { NuTubeSearchBox(state, recent, page, {}, { searched += it }) }
                        NuTubeSearchSuggestions(state, recent, page, { searched += it }, {})
                        NuvioActionButton("First Card", {}, Modifier.focusRequester(page))
                    }
                }
            }
        }
        compose.runOnIdle { state.open() }
        settle()
        assertTrue(keyboardUp && state.editing)
    }

    private fun settle() { compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle() }

    /** A remote's key goes past the keyboard first; [passedOn] is one that only comes after it, as a phone's does. */
    private fun press(code: Int, passedOn: Boolean = false) {
        compose.runOnIdle {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                val event = KeyEvent(action, code)
                if (passedOn || !view.dispatchKeyEventPreIme(event)) view.dispatchKeyEvent(event)
            }
        }
        settle()
    }

    private fun backThenRecent(passedOn: Boolean) {
        openBox()
        press(KeyEvent.KEYCODE_BACK, passedOn)
        assertFalse(keyboardUp)
        assertTrue(state.expanded && !state.editing)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNode(hasText("lofi")).assertIsFocused()
        assertFalse(keyboardUp)
        press(KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(keyboardUp && state.editing)
    }

    @Test fun `Back puts the keyboard away and Down reaches the recent searches`() = backThenRecent(passedOn = false)

    @Test fun `so does a Back the keyboard passed on`() = backThenRecent(passedOn = true)

    @Test fun `Next with nothing typed goes to the recent searches`() {
        openBox()
        compose.onNode(hasSetTextAction()).performImeAction()
        settle()
        assertFalse(keyboardUp)
        compose.onNode(hasText("lofi")).assertIsFocused()
        assertEquals(emptyList<String>(), searched)
    }

    @Test fun `Next with words searches for them`() {
        openBox()
        compose.onNode(hasSetTextAction()).performTextInput("dune")
        compose.onNode(hasSetTextAction()).performImeAction()
        settle()
        assertFalse(keyboardUp)
        assertEquals(listOf("dune"), searched)
    }

    @Test fun `with no recent searches the box keeps the highlight, and Down goes to the page`() {
        openBox(recent = emptyList())
        press(KeyEvent.KEYCODE_BACK)
        assertTrue(state.expanded && !keyboardUp)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNode(hasText("First Card")).assertIsFocused()
        assertFalse(state.expanded)
    }

    @Test fun `a second Back closes the search`() {
        openBox()
        press(KeyEvent.KEYCODE_BACK)
        compose.runOnIdle { for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) view.rootView.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_BACK)) }
        settle()
        assertFalse(state.expanded || state.shown || keyboardUp)
    }
}
