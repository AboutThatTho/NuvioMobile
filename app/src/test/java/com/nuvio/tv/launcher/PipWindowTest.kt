package com.nuvio.tv.launcher

import android.view.KeyEvent
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PipWindowTest {
    @Before fun show() = PipWindow.onShowing(true)
    @After fun hide() = PipWindow.onShowing(false)

    private fun key(code: Int, down: Boolean, repeat: Int = 0, heldMs: Long = 0) = PipWindow.onKey(
        mockk<KeyEvent> {
            every { keyCode } returns code
            every { action } returns if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
            every { repeatCount } returns repeat
            every { downTime } returns 1_000L
            every { eventTime } returns 1_000L + heldMs
        }
    )

    @Test fun `every spot can be reached, and the middle is stepped over`() {
        assertEquals(8, PipSpot.entries.size)
        assertEquals(PipSpot.LEFT, PipSpot.RIGHT.moved(-1, 0))
        assertEquals(PipSpot.TOP, PipSpot.BOTTOM.moved(0, -1))
        assertEquals(PipSpot.BOTTOM, PipSpot.BOTTOM_RIGHT.moved(-1, 0))
        assertEquals(PipSpot.BOTTOM_RIGHT, PipSpot.BOTTOM_RIGHT.moved(1, 0))
        assertEquals(PipSpot.TOP, PipSpot.TOP.moved(0, -1))
    }

    @Test fun `a short Back is the page's own`() {
        assertFalse(key(KeyEvent.KEYCODE_BACK, down = true))
        assertFalse(key(KeyEvent.KEYCODE_BACK, down = false, heldMs = 120))
        assertFalse(PipWindow.menuOpen)
    }

    @Test fun `a held Back opens the menu when let go, with or without repeats`() {
        assertFalse(key(KeyEvent.KEYCODE_BACK, down = true))
        assertTrue(key(KeyEvent.KEYCODE_BACK, down = true, repeat = 1, heldMs = 400))
        assertFalse(PipWindow.menuOpen)
        assertTrue(key(KeyEvent.KEYCODE_BACK, down = false, heldMs = 700))
        assertTrue(PipWindow.menuOpen)

        PipWindow.closeMenu()
        key(KeyEvent.KEYCODE_BACK, down = true)
        assertTrue(key(KeyEvent.KEYCODE_BACK, down = false, heldMs = 700))
        assertTrue(PipWindow.menuOpen)
    }

    @Test fun `no window, no keys taken, nor a press begun before it showed`() {
        PipWindow.onShowing(false)
        key(KeyEvent.KEYCODE_BACK, down = true)
        assertFalse(key(KeyEvent.KEYCODE_BACK, down = false, heldMs = 900))
        PipWindow.onShowing(true)
        assertFalse(key(KeyEvent.KEYCODE_BACK, down = false, heldMs = 900))
        assertFalse(PipWindow.menuOpen)
    }

    @Test fun `the release of the OK that shrank the channel is not a click on Home`() {
        PipWindow.onShowing(false)
        PipWindow.swallowHeldOk()
        assertTrue(key(KeyEvent.KEYCODE_DPAD_CENTER, down = false))
        assertFalse(key(KeyEvent.KEYCODE_DPAD_CENTER, down = true))
        assertFalse(key(KeyEvent.KEYCODE_DPAD_CENTER, down = false))
    }

    @Test fun `moving takes the arrows until OK, but not the OK that started it`() {
        PipWindow.startMoving()
        key(KeyEvent.KEYCODE_DPAD_CENTER, down = false)
        assertTrue(PipWindow.moving)
        val from = PipWindow.spot
        assertTrue(key(KeyEvent.KEYCODE_DPAD_UP, down = true))
        assertEquals(from.moved(0, -1), PipWindow.spot)
        assertFalse(key(KeyEvent.KEYCODE_VOLUME_UP, down = true))
        key(KeyEvent.KEYCODE_DPAD_CENTER, down = true)
        key(KeyEvent.KEYCODE_DPAD_CENTER, down = false)
        assertFalse(PipWindow.moving)
    }
}
