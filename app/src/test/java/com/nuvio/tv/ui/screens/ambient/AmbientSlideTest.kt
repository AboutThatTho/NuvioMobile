package com.nuvio.tv.ui.screens.ambient

import org.junit.Assert.assertEquals
import org.junit.Test

class AmbientSlideTest {
    private fun slide(year: String?, genres: List<String>) = AmbientSlide(
        id = "movie:test", title = "Test", backdropUrl = "test", logoUrl = null,
        genres = genres, year = year
    )

    @Test
    fun yearAndGenresUseSeparateDividers() {
        assertEquals("2024  |  Drama  •  Comedy", slide("2024", listOf("Drama", "Comedy")).metadataLine)
    }

    @Test
    fun missingMetadataDoesNotLeaveStrayDividers() {
        assertEquals("2024", slide("2024", emptyList()).metadataLine)
        assertEquals("Drama", slide(null, listOf("Drama")).metadataLine)
        assertEquals("", slide(null, emptyList()).metadataLine)
    }
}
