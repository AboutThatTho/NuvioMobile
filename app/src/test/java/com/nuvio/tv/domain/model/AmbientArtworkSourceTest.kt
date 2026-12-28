package com.nuvio.tv.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AmbientArtworkSourceTest {
    @Test fun `what is saved comes back`() {
        val chosen = setOf(AmbientArtworkSource.WATCHLIST, AmbientArtworkSource.TRENDING_SHOWS)
        assertEquals(chosen, AmbientArtworkSource.decode(AmbientArtworkSource.encode(chosen)))
    }

    @Test fun `nothing chosen means the catalogs`() {
        listOf(null, "", "A_NEWER_SOURCE").forEach { assertEquals(AmbientArtworkSource.DEFAULT, AmbientArtworkSource.decode(it)) }
    }
}
