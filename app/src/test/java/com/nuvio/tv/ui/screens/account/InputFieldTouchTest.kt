package com.nuvio.tv.ui.screens.account

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTouchInput
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The text box on a phone: one tap and you can type. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-port-xhdpi")
class InputFieldTouchTest {
    @get:Rule(order = 0) val finger = TabletPill(byFinger = true)
    @get:Rule(order = 1) val compose = createComposeRule()
    private var text by mutableStateOf("")
    private val page = FocusRequester()

    @Before fun phone() { MobileMode.phoneDevice = true }

    private fun show() = compose.setContent {
        NuvioTheme { Column { InputField(text, { text = it }, "Search Settings", modifier = Modifier.focusRequester(page)) } }
    }
    private fun tapOnce() {
        compose.onNode(hasSetTextAction()).performTouchInput { click() }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test fun `the first tap starts typing`() { show(); tapOnce() }

    @Test fun `the first tap starts typing when the page had highlighted the box`() {
        show()
        compose.runOnIdle { page.requestFocus() }
        compose.onNode(hasSetTextAction()).assertIsFocused() // Its frame can't keep the focus
        tapOnce()
    }
}
