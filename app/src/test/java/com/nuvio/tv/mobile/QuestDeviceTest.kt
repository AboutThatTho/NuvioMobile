package com.nuvio.tv.mobile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestDeviceTest {
    @Test fun `every Quest is one, a TV, a phone and other Meta devices are not`() {
        assertTrue(QuestDevice.matches("Oculus", "oculus", "Quest"))
        assertTrue(QuestDevice.matches("Oculus", "oculus", "Quest 2"))
        assertTrue(QuestDevice.matches("Meta", "meta", "Quest 3"))
        assertFalse(QuestDevice.matches("NVIDIA", "NVIDIA", "SHIELD Android TV"))
        assertFalse(QuestDevice.matches("AYN", "AYN", "Thor"))
        assertFalse(QuestDevice.matches("Facebook", "Facebook", "Portal TV"))
        assertFalse(QuestDevice.matches(null, null, null))
    }
}
