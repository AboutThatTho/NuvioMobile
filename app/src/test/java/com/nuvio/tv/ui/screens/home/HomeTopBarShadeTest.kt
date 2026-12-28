package com.nuvio.tv.ui.screens.home

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.nuvio.tv.livetv.sports.GuideKind
import com.nuvio.tv.livetv.sports.guideColor
import com.nuvio.tv.ui.theme.contrast
import org.junit.Assert.assertTrue
import org.junit.Test

/** Words with no button around them stay readable: the clock on a white picture, a game's guide line on a lit row. */
class HomeTopBarShadeTest {
    @Test
    fun `the clock reads on a white picture`() {
        val behind = Color.Black.copy(alpha = TOP_BAR_SHADE).compositeOver(Color.White)
        assertTrue(contrast(Color.White, behind) >= 4.5f)
    }

    @Test
    fun `a later game's guide line reads on a highlighted row`() {
        val blue = Color(0xFF1E88E5)
        val row = blue.copy(alpha = 0.3f).compositeOver(Color(0xFF242426))
        assertTrue(contrast(guideColor(GuideKind.LATER, blue), row) >= 4.5f)
    }
}
