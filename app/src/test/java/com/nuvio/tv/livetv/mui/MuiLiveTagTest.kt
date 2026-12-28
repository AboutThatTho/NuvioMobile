package com.nuvio.tv.livetv.mui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class MuiLiveTagTest {
    /** It was a darker red on 68% black: about 2:1 on a yellow card. */
    @Test fun `LIVE on a game's card is readable on any team's colour`() {
        for (card in listOf(Color.White, Color(0xFFD2BE00), Color(0xFFA0C800), Color.Black)) {
            val pill = Mui.LivePill.compositeOver(card).luminance()
            val contrast = (Mui.Live.luminance() + 0.05f) / (pill + 0.05f)
            assertTrue("$card: $contrast", contrast >= 4.5f)
        }
    }
}
