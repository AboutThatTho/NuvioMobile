package com.nuvio.tv.music

import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.spotifyweb.SpotifyTrack
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicSpotifyPageTest {
    private val tracks = (0 until 60).map { SpotifyTrack("t$it", "Song $it", "Artist") }

    private val found = MutableStateFlow(mapOf("t1" to Song("yt1", "Song 1", "Artist", null)))

    private class Queue : MusicSpotifyPage.Queue {
        override var songs = emptyList<Song>()
        var index = -1
        override fun play(songs: List<Song>, index: Int) { this.songs = songs; this.index = index }
        override fun add(songs: List<Song>) { this.songs = (this.songs + songs).distinctBy { it.videoId } }
    }

    private fun TestScope.page(queue: Queue = Queue()) =
        MusicSpotifyPage(backgroundScope, found, queue) { onPage -> onPage(tracks.take(40)); delay(1000); onPage(tracks); tracks }.also { it.load(); runCurrent() }

    @Test
    fun `rows show as Spotify lists them, and get their songs as those are found`() = runTest {
        val page = page()
        assertEquals(40, page.state.value.songs.size)
        assertEquals(listOf("sp:t0", "yt1", "sp:t2"), page.state.value.songs.take(3).map { it.videoId })
        found.value += "t2" to Song("yt2", "Song 2", "Artist", null)
        advance()
        assertEquals(listOf("sp:t0", "yt1", "yt2"), page.state.value.songs.take(3).map { it.videoId })
        assertEquals(60, page.state.value.songs.size)
    }

    @Test
    fun `playing starts at once and what is read later joins the queue, also after leaving`() = runTest {
        val queue = Queue()
        val page = page(queue)
        assertTrue(page.play(30))
        assertEquals("sp:t30", queue.songs[queue.index].videoId)
        page.close()
        advance()
        assertEquals(60, queue.songs.size)
        assertEquals("sp:t59", queue.songs.last().videoId)
    }

    @Test
    fun `another queue is left alone`() = runTest {
        val queue = Queue()
        val page = page(queue)
        page.play(0)
        queue.songs = listOf(Song("other", "Other", "Artist", null))
        advance()
        assertEquals(1, queue.songs.size)
    }

    @Test
    fun `shuffle takes every song`() = runTest {
        val queue = Queue()
        val page = page(queue)
        advance()
        assertTrue(page.shuffle())
        assertEquals(0, queue.index)
        assertEquals(60, queue.songs.distinct().size)
    }

    private fun TestScope.advance() { testScheduler.advanceTimeBy(2_000); runCurrent() }
}
