package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class FocusScrollingTextLinesTest {
    @get:Rule val compose = createComposeRule()

    /** On a touchscreen the text never scrolls, and it stopped mid-sentence with nothing to say so. */
    @Test fun `a long description at rest ends with dots`() {
        val words = "Walter fights with Jesse over his drug use, causing him to leave Walter alone. ".repeat(4)
        compose.setContent { FocusScrollingText(words, focused = false, TextStyle(fontSize = 14.sp, lineHeight = 20.sp), maxLines = 2, Modifier.width(200.dp)) }
        val found = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(words).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(found) }
        assertEquals(2, found[0].lineCount)
        assertTrue(found[0].isLineEllipsized(1))
    }
}
