package com.nuvio.tv.music

import com.music.bitchord.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicLibraryGroupsTest {
    private fun song(id: String, title: String, artist: String, album: String?) = Song(id, title, artist, null, albumName = album)

    private val songs = listOf(
        song("sp:1", "Colors", "Black Pumas", "Black Pumas"),
        song("sp:2", "Strangers", "Black Pumas, Lucius", "Black Pumas (Deluxe Edition)"),
        song("video1", "More Than a Love Song", "Black Pumas", "Chronicles of a Diamond"),
        song("sp:3", "Alone", "Someone Else", null),
        song("sp:4", "!", "!!!", "???")
    )

    @Test fun `songs of both services are with their artist, one song is enough`() {
        val artists = byArtist(songs)
        assertEquals(listOf("Black Pumas", "Someone Else", "!!!"), artists.map { it.name })
        assertEquals(listOf("sp:1", "sp:2", "video1"), artists.first().songs.map { it.videoId })
    }

    @Test fun `editions of an album are one`() {
        assertEquals(listOf("Black Pumas" to 2, "Chronicles of a Diamond" to 1, "???" to 1), byAlbum(songs).map { it.name to it.songs.size })
    }

    @Test fun `an artist's page has their songs and albums, which open to the same songs`() {
        val (own, sections) = libraryPage(byArtist(songs).first().pageId, songs, "Albums")
        assertEquals(3, own.size)
        val album = sections.single().items.first()
        assertTrue(isLibraryPage(album.browseId!!))
        assertEquals(listOf("sp:1", "sp:2"), libraryPage(album.browseId!!, songs, "Albums").first.map { it.videoId })
    }
}
