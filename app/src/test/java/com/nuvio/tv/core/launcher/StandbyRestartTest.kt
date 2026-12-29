package com.nuvio.tv.core.launcher

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StandbyRestartTest {
    @Test fun `ordinary use never asks for a fresh start`() {
        assertNull(StandbyRestart.grownTooMuch(heapMb = 180, heapLimitMb = 512, pssMb = 520, firstPssMb = 420))
        assertNull("a small box warming up", StandbyRestart.grownTooMuch(heapMb = 90, heapLimitMb = 256, pssMb = 330, firstPssMb = 200))
        assertNull("a big box that grew a little", StandbyRestart.grownTooMuch(heapMb = 200, heapLimitMb = 512, pssMb = 1_250, firstPssMb = 1_000))
    }

    @Test fun `memory that filled up or grew by half does`() {
        assertNotNull(StandbyRestart.grownTooMuch(heapMb = 170, heapLimitMb = 256, pssMb = 400, firstPssMb = 400))
        assertNotNull(StandbyRestart.grownTooMuch(heapMb = 100, heapLimitMb = 512, pssMb = 700, firstPssMb = 420))
    }
}
