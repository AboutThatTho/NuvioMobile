package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where a page's settings panel drops down from. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-land-mdpi-television")
class NuvioSettingsDropTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `the panel gets the place of the button just pressed, once`() {
        var opened = 0
        lateinit var button: SettingsButtonPlace
        compose.setContent {
            button = rememberSettingsButton { opened++ }
            Box(Modifier.offset(100.dp, 20.dp).then(button.modifier).size(40.dp))
        }
        compose.waitForIdle()
        assertNull("nothing was pressed yet", SettingsButtonPlace.take())
        button.onClick()
        assertEquals(1, opened)
        val pressed = SettingsButtonPlace.take()
        assertSame(button, pressed)
        assertEquals(Rect(100f, 20f, 140f, 60f), pressed!!.bounds)
        assertNull("a panel opened another way must not drop from it", SettingsButtonPlace.take())
    }

    @Test fun `a button with its name showing is taken by its round end`() {
        val wide = Rect(100f, 20f, 300f, 60f)
        assertEquals(Rect(260f, 20f, 300f, 60f), endCircle(wide, rtl = false))
        assertEquals(Rect(100f, 20f, 140f, 60f), endCircle(wide, rtl = true))
        val round = Rect(0f, 0f, 40f, 40f)
        assertEquals(round, endCircle(round, rtl = false))
    }
}
