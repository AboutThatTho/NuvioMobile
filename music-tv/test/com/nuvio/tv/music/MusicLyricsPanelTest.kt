package com.nuvio.tv.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.lyrics.LyricLine
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
class MusicLyricsPanelTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `the last line stays at the top as the song moves on`() {
        val words = List(12) { "Line number $it" }.toTypedArray()
        var position by mutableLongStateOf(5_000L)
        val state = MusicLyricsViewModel.State.Ready(MusicLyricsRepository.Lyrics("LRCLIB", lines(*words)))
        compose.setContent { NuvioTheme { Box(Modifier.size(460.dp, 430.dp)) { LyricsPanel(state, position, LyricsSize.SIDE) } } }
        fun assertTop(line: Int) {
            compose.waitForIdle()
            fun top(n: Int) = compose.onNodeWithText("Line number $n").getUnclippedBoundsInRoot().top
            assertTrue("line $line is at ${top(line)}", top(line) in 0.dp..10.dp)
            assertTrue(top(line + 1) > top(line))
        }
        assertTop(4)
        position = 6_000L
        assertTop(5)
        position = 11_000L
        compose.waitForIdle()
        assertTrue(compose.onNodeWithText("Line number 10").getUnclippedBoundsInRoot().top < 10.dp)
    }

    private fun lines(vararg text: String) = text.mapIndexed { index, line -> LyricLine(index * 1_000L, line) }

    @Test
    fun `lines are counted from the one being sung`() {
        assertEquals(listOf(-2, -1, 0, 1, 2), lyricSteps(lines("a", "b", "c", "d", "e"), 2))
    }

    @Test
    fun `an instrumental stretch is passed over`() {
        assertEquals(listOf(-1, null, 0, null, 1), lyricSteps(lines("a", "", "b", "", "c"), 2))
    }

    @Test
    fun `during an instrumental stretch the last line and the next ones stay`() {
        assertEquals(listOf(-2, -1, null, 1, 2), lyricSteps(lines("a", "b", "", "c", "d"), 2))
        assertEquals(listOf(null, 1, 2), lyricSteps(lines("", "a", "b"), 0))
    }
}
