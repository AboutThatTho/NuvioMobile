package com.nuvio.tv.mobile

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MobileEscapeKeyTest {
    private var backs = 0
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get().apply {
        onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) { override fun handleOnBackPressed() { backs++ } })
    }

    @After fun reset() { MobileMode.phoneDevice = false }

    private fun press(key: Int, handled: Boolean = false) =
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).map { activity.escapeIsBack(KeyEvent(it, key), handled) }

    @Test fun `Esc goes back once on a phone or tablet`() {
        MobileMode.phoneDevice = true
        assertTrue(press(KeyEvent.KEYCODE_ESCAPE).all { it })
        assertEquals(1, backs)
    }

    @Test fun `Esc stays with a page that used it, and other keys are left alone`() {
        MobileMode.phoneDevice = true
        assertTrue(press(KeyEvent.KEYCODE_ESCAPE, handled = true).all { it })
        assertFalse(press(KeyEvent.KEYCODE_A).any { it })
        assertEquals(0, backs)
    }

    @Test fun `a TV is left as it was`() {
        assertFalse(press(KeyEvent.KEYCODE_ESCAPE).any { it })
        assertEquals(0, backs)
    }
}
