package com.nuvio.tv.livetv.ondemand

import com.nuvio.tv.core.util.formatRuntimeMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProviderRuntimeTest {
    @Test fun `a provider's clock time and its minutes read as every other length`() {
        assertEquals(formatRuntimeMinutes(90), providerRuntime("01:30:00"))
        assertEquals(formatRuntimeMinutes(90), providerRuntime("90"))
        assertEquals(formatRuntimeMinutes(47), providerRuntime(" 0:47:12 "))
    }

    @Test fun `anything else is left alone`() {
        assertEquals("1h 30min", providerRuntime("1h 30min"))
        assertNull(providerRuntime(" "))
        assertNull(providerRuntime(null))
    }
}
