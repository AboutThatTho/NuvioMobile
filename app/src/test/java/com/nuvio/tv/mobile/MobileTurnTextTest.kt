package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Turning a phone while a text box is being typed in: the page moves to the other layout and what was typed stays.
 * The crash itself (UI-133) doesn't happen in a test, only on a phone: turn it with the keyboard open in Search.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MobileTurnTextTest {
    @get:Rule val compose = createComposeRule()

    private var size by mutableStateOf(IntSize(1080, 2400))

    /** Only a box that was tapped has the magnifier; a test's taps count as a keyboard's. */
    private val finger = object : InputModeManager {
        override val inputMode = InputMode.Touch
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private fun typeAndTurn() {
        compose.setContent {
            val real = LocalWindowInfo.current
            val window = remember(real) { object : WindowInfo by real {
                override val isWindowFocused get() = true
                override val containerSize get() = size
            } }
            var text by remember { mutableStateOf("") }
            val pages = remember { movableContentOf {
                TurnSafeTextBoxes { LazyColumn { item { BasicTextField(text, { text = it }, Modifier.testTag("box")) } } }
            } }
            val density = LocalDensity.current
            val scale = if (size.height > size.width) 1f else .9f // Pages are drawn at another scale sideways
            CompositionLocalProvider(LocalWindowInfo provides window, LocalInputModeManager provides finger, LocalDensity provides Density(density.density * scale, density.fontScale)) {
                // As rememberUprightLayout: the pages move a moment after the turn.
                var shape by remember { mutableStateOf(size) }
                LaunchedEffect(size) { if (shape != size) repeat(2) { withFrameNanos { } }; shape = size }
                if (shape.height > shape.width) BoxWithConstraints { pages() } else Box { BoxWithConstraints { pages() } }
            }
        }
        compose.onNodeWithTag("box").performTouchInput { click() }
        compose.onNodeWithTag("box").performTextInput("dune")
        compose.waitForIdle()
        repeat(3) {
            size = IntSize(size.height, size.width)
            compose.waitForIdle()
            compose.onNodeWithTag("box").assertTextEquals("dune")
        }
    }

    @Test fun `what was typed stays`() = typeAndTurn()
}
