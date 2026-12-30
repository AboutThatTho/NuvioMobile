package com.nuvio.tv.ui.screens.detail

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** A title's words over its picture. */
class TitleShadeTest {
    /** The description and the row of buttons end here on a TV, as a part of the page's width (1,115 of 1,920 px). */
    private val wordsEnd = 0.58f

    @Test fun `white words are readable on a white picture as far as they go`() {
        val shade = titleShade(Color(0xFF0D0D0D)).map { Color(it) }
        for (step in 0..58) {
            val at = (step / 100f).coerceAtMost(wordsEnd) / LEFT_GRADIENT_FADE_FRACTION
            val next = TITLE_SHADE_STOPS.indexOfFirst { it >= at }.coerceAtLeast(1)
            val from = TITLE_SHADE_STOPS[next - 1]
            val alpha = lerp(shade[next - 1], shade[next], (at - from) / (TITLE_SHADE_STOPS[next] - from)).alpha
            val behind = Color(0xFF0D0D0D).copy(alpha = alpha).compositeOver(Color.White)
            val contrast = 1.05f / (behind.luminance() + 0.05f)
            assertTrue("at $step% of the page: $contrast", contrast >= 4.5f)
        }
    }
}
