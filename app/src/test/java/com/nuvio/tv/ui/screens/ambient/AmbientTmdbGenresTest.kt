package com.nuvio.tv.ui.screens.ambient

import org.junit.Assert.assertEquals
import org.junit.Test

class AmbientTmdbGenresTest {
    @Test
    fun movieGenresPreserveOrder() {
        assertEquals(listOf("Science Fiction", "Adventure", "Drama"), ambientTmdbGenreNames(listOf(878, 12, 18)))
    }

    @Test
    fun tvGenresUseExistingCombinedLabels() {
        assertEquals(listOf("Sci-Fi & Fantasy", "Action & Adventure"), ambientTmdbGenreNames(listOf(10765, 10759)))
    }

    @Test
    fun unknownAndDuplicateGenresAreOmitted() {
        assertEquals(listOf("Comedy"), ambientTmdbGenreNames(listOf(-1, 35, 35)))
        assertEquals(emptyList<String>(), ambientTmdbGenreNames(emptyList()))
    }
}
