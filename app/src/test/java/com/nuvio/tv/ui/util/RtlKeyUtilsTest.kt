package com.nuvio.tv.ui.util

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class RtlKeyUtilsTest {
    @Test
    fun `endDpadKey returns LEFT when RTL is true`() {
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, RtlKeyUtils.endDpadKey(isRtl = true))
    }

    @Test
    fun `endDpadKey returns RIGHT when RTL is false`() {
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, RtlKeyUtils.endDpadKey(isRtl = false))
    }

    @Test
    fun `end and start keys are mirrored in RTL`() {
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, RtlKeyUtils.endDpadKey(isRtl = false))
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, RtlKeyUtils.endDpadKey(isRtl = true))
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, RtlKeyUtils.startDpadKey(isRtl = false))
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, RtlKeyUtils.startDpadKey(isRtl = true))
    }
}
