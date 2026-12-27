package com.nuvio.tv.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricWord
import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.MusicLyricsRepository.Lyrics
import com.nuvio.tv.music.MusicLyricsRepository.Search
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
class MusicLyricsSourceTest {
    @get:Rule val compose = createComposeRule()

    private val song = Song("v1", "Song", "Artist", null, durationText = "3:20")
    private val songMs = 200_000L

    private fun lyrics(source: String, firstLineMs: Long, madeForMs: Long? = null, words: Boolean = false) = Lyrics(
        source,
        List(5) { i ->
            val at = firstLineMs + i * 10_000L
            LyricLine(at, "$source line $i", words = if (words) listOf(LyricWord(at, at + 500L, "$source")) else emptyList())
        },
        madeForMs
    )

    @After fun close() = unmockkAll()

    @Test
    fun `lyrics made for another version come after those that fit`() {
        val live = lyrics("Live", 30_000L, madeForMs = 260_000L, words = true)
        val right = lyrics("Right", 12_000L, madeForMs = 201_000L)
        assertEquals(listOf("Right", "Live"), rankLyrics(listOf(live, right), songMs).map { it.source })
        // Without the song's own length there is nothing to compare.
        assertEquals(listOf("Live", "Right"), rankLyrics(listOf(live, right), 0L).map { it.source })
    }

    @Test
    fun `lyrics that go on after the song has ended are for another version`() {
        assertFalse(lyrics("Long", 180_000L).fits(songMs))
        assertTrue(lyrics("Fine", 12_000L).fits(songMs))
    }

    @Test
    fun `word timing goes first and the same timing is offered once`() {
        val found = listOf(lyrics("A", 12_000L), lyrics("B", 12_100L, words = true), lyrics("C", 15_000L))
        assertEquals(listOf("B", "C"), rankLyrics(found, songMs).map { it.source })
    }

    @Test
    fun `trying another source goes round, and the choice is kept for the song`() {
        val a = lyrics("A", 12_000L)
        val b = lyrics("B", 15_000L)
        val search = MutableStateFlow(Search(listOf(a), done = false))
        mockkObject(MusicLyricsRepository)
        every { MusicLyricsRepository.search(any()) } returns search
        val choices = MusicLyricsChoices(ApplicationProvider.getApplicationContext())
        val model = MusicLyricsViewModel(choices)
        compose.setContent {
            val state by model.state.collectAsState()
            NuvioTheme { Box(Modifier.size(460.dp, 430.dp)) { LyricsPanel(state, 0L, LyricsSize.SIDE, onTryAnother = model::tryAnotherSource) } }
        }
        model.load(song)
        compose.waitForIdle()
        compose.onNodeWithText("Lyrics: A").assertExists()
        compose.onNodeWithText("Try Another Source").assertDoesNotExist()

        search.value = Search(listOf(a, b), done = true)
        compose.waitForIdle()
        fun press() { compose.onNodeWithText("Try Another Source").performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle() }
        press()
        compose.onNodeWithText("Lyrics: B").assertExists()
        assertEquals("B", choices.of("v1"))

        // Another visit: it waits for the picked source instead of showing the other one first.
        val again = MusicLyricsViewModel(choices)
        val searchAgain = MutableStateFlow(Search(listOf(a), done = false))
        every { MusicLyricsRepository.search(any()) } returns searchAgain
        again.load(song)
        compose.waitForIdle()
        assertEquals(MusicLyricsViewModel.State.Loading, again.state.value)
        searchAgain.value = Search(listOf(a, b), done = true)
        compose.waitForIdle()
        assertEquals("B", (again.state.value as MusicLyricsViewModel.State.Ready).lyrics.source)

        press()
        compose.onNodeWithText("Lyrics: A").assertExists()
        assertNull(choices.of("v1"))
    }
}
