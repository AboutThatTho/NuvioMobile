package com.nuvio.tv.livetv.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ClockInOrderTest {
    @Test fun `an English AM or PM keeps its place in Arabic and Hebrew`() {
        assertEquals("\u20667:00 PM\u2069", inOrder("7:00 PM", Locale("ar")))
        assertEquals("\u20667:00 PM\u2069", inOrder("7:00 PM", Locale("iw")))
    }

    @Test fun `any other time is left as it is`() {
        assertEquals("7:00 PM", inOrder("7:00 PM", Locale.US))
        assertEquals("7:00 م", inOrder("7:00 م", Locale("ar")))
        assertEquals("19:00", inOrder("19:00", Locale("ar")))
    }
}
