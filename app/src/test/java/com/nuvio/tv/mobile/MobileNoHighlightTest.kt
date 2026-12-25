package com.nuvio.tv.mobile

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port", application = android.app.Application::class)
class MobileNoHighlightTest {
    /** Before the window opens: it asks once whether the device is being touched. */
    @get:Rule(order = 0)
    val touchMode = TestRule { base, test ->
        object : Statement() {
            override fun evaluate() {
                InstrumentationRegistry.getInstrumentation().setInTouchMode(test.methodName.startsWith("by touch"))
                base.evaluate()
            }
        }
    }

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val button = FocusRequester()
    private val box = FocusRequester()
    private var buttonSeen = false
    private var buttonOn = false
    private var boxOn = false

    private fun show() {
        compose.setContent {
            Column(Modifier.fillMaxSize().mobileSemanticTap()) {
                Box(Modifier.size(80.dp).focusRequester(button).onFocusChanged { buttonOn = it.isFocused; buttonSeen = buttonSeen || it.isFocused }.focusable())
                BasicTextField("", {}, Modifier.size(200.dp, 40.dp).focusRequester(box).onFocusChanged { boxOn = it.isFocused })
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `by touch a button is never highlighted`() {
        show()
        compose.runOnIdle { button.requestFocus() }
        compose.waitForIdle()
        assertFalse(buttonOn)
        assertFalse(buttonSeen)
    }

    /** The keyboard takes half the window: the page made in the app is then no longer most of it. */
    @Test
    fun `by touch a web page keeps the keyboard when it is small`() {
        lateinit var page: android.webkit.WebView
        compose.setContent {
            Column(Modifier.fillMaxSize().mobileSemanticTap()) {
                AndroidView({ android.webkit.WebView(it).apply { isFocusable = true; isFocusableInTouchMode = true; page = this } }, Modifier.size(300.dp, 200.dp))
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false // The look-out while typing never ends
        var took = false
        compose.runOnUiThread {
            page.layout(0, 0, 300, 200) // Robolectric leaves it without a size, and then it can't take the focus
            took = page.requestFocus()
        }
        assertTrue("the test's page can be typed in", took)
        compose.mainClock.advanceTimeBy(300)
        assertTrue(page.hasFocus())
    }

    @Test
    fun `by touch a text box can be typed in and its highlight does not move on`() {
        show()
        compose.mainClock.autoAdvance = false // The look-out while typing never ends
        compose.runOnUiThread { box.requestFocus() }
        compose.mainClock.advanceTimeBy(300)
        assertTrue(boxOn)
        compose.runOnUiThread { button.requestFocus() }
        compose.mainClock.advanceTimeBy(500)
        assertFalse(buttonOn)
    }

    @Test
    fun `keys highlight as on a TV`() {
        show()
        compose.runOnIdle { button.requestFocus() }
        compose.waitForIdle()
        assertTrue(buttonOn)
    }
}
