package com.nuvio.tv.core.util

import org.junit.Assert.assertEquals
import org.junit.Test

class BoundedCacheTest {
    @Test
    fun `the entry used longest ago goes first`() {
        val cache = boundedCache<Int, String>(2)
        cache[1] = "a"
        cache[2] = "b"
        cache[1]
        cache[3] = "c"
        assertEquals(setOf(1, 3), cache.keys.toSet())
    }
}
