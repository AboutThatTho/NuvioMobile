package com.nuvio.tv

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.tv.material3.Text
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** nuTube's name with the Nuvio logo's "nu" in it, in the side menu and Settings. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class NuTubeLabelTest {
    @get:Rule val compose = createComposeRule()

    private fun nuBeforeTube(direction: LayoutDirection): Boolean {
        var laid: TextLayoutResult? = null
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Text(sidebarLabelText(NUTUBE_LABEL), inlineContent = sidebarLabelInline(Color.White), onTextLayout = { laid = it })
            }
        }
        compose.waitForIdle()
        val text = laid!!
        val tube = text.getBoundingBox(text.layoutInput.text.text.indexOf("Tube"))
        return text.placeholderRects.single()!!.left < tube.left
    }

    @Test fun `the name keeps its order in a language read from the right`() = assertTrue(nuBeforeTube(LayoutDirection.Rtl))

    @Test fun `and in one read from the left`() = assertTrue(nuBeforeTube(LayoutDirection.Ltr))
}
