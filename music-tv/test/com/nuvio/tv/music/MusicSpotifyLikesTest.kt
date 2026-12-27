package com.nuvio.tv.music

import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.spotifyweb.SpotifyTrack
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Liked Songs, kept the same here and on Spotify. Track "t1" is song "v1", and so on. */
class MusicSpotifyLikesTest {
    private var onSpotify = listOf<String>()
    private var here = listOf<StoredSong>()
    private var clock = 1_000_000L
    private var offline = false
    private val noSong = HashSet<String>()
    private var searchFails = false
    private val searched = ArrayList<String>()
    private var saved = SpotifyLikesRecord()

    private fun song(id: String) = Song(id, "Song $id", "Artist", "")
    private fun like(vararg ids: String) { here = ids.map { song(it).toStored() } + here }
    private val ids get() = here.map { it.videoId }

    private val remote = object : MusicSpotifyLikes.Remote {
        override suspend fun liked(): List<SpotifyTrack> {
            check(!offline)
            return onSpotify.map { SpotifyTrack(id = it, title = "Song $it", artist = "Artist") }
        }
        override suspend fun find(song: Song) = song.videoId.takeIf { it.startsWith("v") }?.replace('v', 't')
        override suspend fun setLiked(tracks: List<String>, liked: Boolean) {
            check(!offline)
            onSpotify = if (liked) tracks + (onSpotify - tracks.toSet()) else onSpotify - tracks.toSet()
        }
    }
    private val finder = object : MusicSpotifyLikes.Finder {
        override val pauseMs = 0L
        override suspend fun remembered(tracks: List<SpotifyTrack>) = emptyMap<String, Song>()
        override suspend fun look(track: SpotifyTrack): Song? {
            searched += track.id
            if (searchFails) throw SearchFailed()
            return if (track.id in noSong) null else song(track.id.replace('t', 'v'))
        }
        override suspend fun save() = Unit
    }
    private val likes by lazy { MusicSpotifyLikes(remote, finder, { change -> here = change(here) }, saved, { clock }) { saved = it } }
    private fun sync(again: Boolean = false) = runBlocking { likes.sync(again) { _, _ -> } }
    private fun later() { clock += 60 * 60_000L }

    @Test
    fun `Spotify's likes come in, in its order, and what was liked here stays`() {
        onSpotify = (1..50).map { "t$it" }
        like("own")
        var last = 0 to 0
        runBlocking { likes.sync(false) { done, of -> last = done to of } }
        assertEquals((1..50).map { "v$it" } + "own", ids)
        assertEquals(50 to 50, last)
        assertEquals("Songs liked before the sign-in stay off Spotify", 50, onSpotify.size)
        onSpotify = listOf("t99") + onSpotify
        searched.clear()
        sync()
        assertEquals("v99", ids.first())
        assertEquals("Only the new one is looked for", listOf("t99"), searched)
    }

    @Test
    fun `an unlike on Spotify is one here, and an empty or failed list is none`() {
        onSpotify = listOf("t1", "t2")
        like("own")
        sync()
        val before = onSpotify
        onSpotify = emptyList()
        sync()
        offline = true
        assertThrows(IllegalStateException::class.java) { sync() }
        assertEquals(listOf("v1", "v2", "own"), ids)
        offline = false
        onSpotify = before - "t1"
        sync()
        assertEquals(listOf("v2", "own"), ids)
    }

    @Test
    fun `a like and an unlike here go to Spotify`() {
        onSpotify = listOf("t1")
        sync()
        like("v2")
        runBlocking { likes.changed(song("v2"), true); likes.send() }
        assertEquals(listOf("t2", "t1"), onSpotify)
        here = here.filterNot { it.videoId == "v1" }
        runBlocking { likes.changed(song("v1"), false); likes.send() }
        assertEquals(listOf("t2"), onSpotify)
        sync()
        assertEquals(listOf("v2"), ids)
    }

    @Test
    fun `what is changed offline is passed on at the next sync, before anything is read`() {
        onSpotify = listOf("t1")
        sync()
        offline = true
        here = emptyList()
        like("v2")
        runBlocking { likes.changed(song("v1"), false); likes.changed(song("v2"), true) }
        assertThrows(IllegalStateException::class.java) { runBlocking { likes.send() } }
        assertEquals(2, saved.waiting.size)
        offline = false
        sync()
        assertEquals(listOf("t2"), onSpotify)
        assertEquals(listOf("v2"), ids)
        assertTrue(saved.waiting.isEmpty())
    }

    @Test
    fun `an unlike taken back before Spotify heard of it changes nothing there`() {
        onSpotify = listOf("t1")
        sync()
        runBlocking { likes.changed(song("v1"), false); likes.changed(song("v1"), true); likes.send() }
        assertTrue(saved.waiting.isEmpty())
        sync()
        assertEquals(listOf("t1"), onSpotify)
        assertEquals(listOf("v1"), ids)
    }

    @Test
    fun `a song just liked here stays while Spotify's list lags behind`() {
        onSpotify = listOf("t1")
        sync()
        like("v2")
        runBlocking { likes.changed(song("v2"), true); likes.send() }
        onSpotify = listOf("t1")
        sync()
        assertEquals(listOf("v2", "v1"), ids)
        later()
        sync()
        assertEquals("Long after, it was unliked there", listOf("v1"), ids)
    }

    @Test
    fun `a song YouTube Music doesn't have is looked for again only when asked`() {
        onSpotify = listOf("t1", "t2")
        noSong += "t1"
        sync()
        searched.clear()
        sync()
        assertTrue(searched.isEmpty())
        noSong.clear()
        sync(again = true)
        assertEquals(listOf("v1", "v2"), ids)
    }

    @Test
    fun `it gives up when YouTube Music answers nothing, and goes on the next time`() {
        onSpotify = (1..100).map { "t$it" }
        searchFails = true
        assertThrows(SearchFailed::class.java) { sync() }
        assertTrue("${searched.size} searches", searched.size < 50)
        searchFails = false
        sync()
        assertEquals(100, here.size)
    }
}
