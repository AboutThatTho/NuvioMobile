package com.nuvio.tv.livetv.ui

import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.components.PosterCardStyle
import com.nuvio.tv.ui.components.fittedTo
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every page's cards are as big as Home's (Modern) at each of the six sizes in Settings > Layout. */
class HomeCardSizeTest {
    private val sizes = listOf(104, 112, 120, 126, 134, 140)

    @Test
    fun `posters and wide cards are Home's at every size`() = sizes.forEach { size ->
        val style = homePosterCardStyle(size, 12.dp)
        assertEquals(size * 0.84f * 1.08f, style.width.value, 0.01f)
        assertEquals(size * 1.5f * 0.84f * 1.08f, style.height.value, 0.01f)
        assertEquals(size * 1.24f * 1.34f, style.landscapeWidth.value, 0.01f)
        assertEquals(homeWideCardSize(size).width, style.landscapeWidth)
    }

    @Test
    fun `a grid of wide cards never makes them bigger than Home's`() = sizes.forEach { size ->
        val style = homePosterCardStyle(size, 12.dp)
        val fitted = style.fittedTo(860.dp, 12.dp, landscape = true).landscapeWidth
        assert(fitted <= style.landscapeWidth && fitted >= style.landscapeWidth * 0.919f) { "$size: $fitted" }
    }

    @Test
    fun `Classic and Grid Home keep their own wide card`() {
        assertEquals(189.dp, PosterCardStyle(width = 126.dp, height = 189.dp).landscapeWidth)
    }
}
