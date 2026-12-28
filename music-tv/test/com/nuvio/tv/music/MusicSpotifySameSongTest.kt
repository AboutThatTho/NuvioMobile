package com.nuvio.tv.music

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.TrackMatcher
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which of YouTube Music's answers is the song that was picked. A wrong one would play under the picked song's name. */
class MusicSpotifySameSongTest {
    private fun row(id: String, title: String, artist: String, length: String?) = Song(id, title, artist, null, length)
    private fun pick(title: String, artist: String, seconds: Int?, vararg rows: Song) =
        MusicSpotifyMatcher.sameSong(rows.toList(), TrackMatcher.Target(title, artist, seconds))?.videoId

    @Test
    fun `none rather than a different song`() {
        assertEquals(null, pick("Grease", "Flo Morrissey, Matthew E. White", 262,
            row("a", "Look At What The Light Did Now", "Flo Morrissey, Matthew E. White", "4:20"), row("b", "Summer Nights", "John Travolta", "3:36")))
        assertEquals(null, pick("Touch The Sky", "Black Pumas", 278, row("a", "Touch the Sky", "Kanye West", "3:57")))
        assertEquals("As long, but someone else's", null, pick("Touch The Sky", "Black Pumas", 278, row("a", "Touch The Sky", "Some Cover Band", "4:38")))
    }

    @Test
    fun `the song itself, though another is listed first`() {
        assertEquals("right", pick("Touch The Sky", "Black Pumas", 278,
            row("a", "Colors", "Black Pumas", "4:06"), row("b", "Touch The Sky (Live)", "Black Pumas", "4:38"), row("right", "Touch the Sky", "Black Pumas", "4:38")))
    }

    @Test
    fun `a longer title by the same artist is another song unless it is as long`() {
        assertEquals("right", pick("Dancing", "King Harvest", 180, row("a", "Dancing In The Moonlight", "King Harvest", "3:01"), row("right", "Dancing", "King Harvest", "3:20")))
        assertEquals(null, pick("Dancing", "King Harvest", 180, row("a", "Dancing In The Moonlight", "King Harvest", "3:20")))
        assertEquals("same", pick("Willie and Laura Mae Jones", "Tony Joe White", 297, row("same", "Willie and Laura Mae Jones Story", "Tony Joe White", "4:57")))
    }

    @Test
    fun `an artist written in another script counts when the length agrees`() {
        assertEquals("a", pick("Gruppa Krovi", "Kino", 286, row("a", "Gruppa Krovi", "Кино", "4:46")))
        assertEquals(null, pick("Gruppa Krovi", "Kino", 286, row("a", "Gruppa Krovi", "Кино", "4:20")))
    }

    @Test
    fun `Spotify's notes behind a title don't matter`() {
        assertEquals("a", pick("Dancing in the Moonlight - 2004 Remaster", "Toploader", 232, row("a", "Dancing in the Moonlight", "Toploader", "3:53")))
        assertEquals("a", pick("Higher Ground - Single Version", "Stevie Wonder", null, row("a", "Higher Ground", "Stevie Wonder", null)))
        assertEquals("a", pick("Song - Acoustic", "Artist", 200, row("a", "Song", "Artist", "3:20")))
        assertEquals(null, pick("Song - Acoustic", "Artist", 200, row("a", "Song", "Artist", "4:00")))
    }
}
