package com.nuvio.tv.music

import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.spotifyweb.SpotifyTrack
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Liked Songs, kept the same here and on Spotify. Track "t1" is song "v1", and "sp:t1" until that is found. */
class MusicSpotifyLikesTest {
    private var onSpotify = listOf<String>()
    private var here = listOf<StoredSong>()
    private var clock = 1_000_000L
    private var offline = false
    private val known = HashSet<String>()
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
    private val finder = MusicSpotifyLikes.Finder { tracks -> tracks.filter { it.id in known }.associate { it.id to song(it.id.replace('t', 'v')) } }
    private val likes by lazy { MusicSpotifyLikes(remote, finder, { change -> here = change(here) }, saved, { clock }) { saved = it } }
    private fun sync() = runBlocking { likes.sync() }
    private fun found(track: String) = runBlocking {
        val match = song(track.replace('t', 'v'))
        here = here.map { if (it.videoId == "sp:$track") match.toStored() else it }
        likes.found(track, match)
    }
    private fun later() { clock += 60 * 60_000L }

    @Test
    fun `Spotify's likes come in at once, in its order, and what was liked here stays`() {
        onSpotify = (1..500).map { "t$it" }
        known += "t2"
        like("own")
        assertEquals(500, sync())
        assertEquals(listOf("sp:t1", "v2", "sp:t3"), ids.take(3))
        assertEquals("own", ids.last())
        assertEquals("Songs liked before the sign-in stay off Spotify", 500, onSpotify.size)
        onSpotify = listOf("t999") + onSpotify
        sync()
        assertEquals("sp:t999", ids.first())
        assertEquals(502, ids.size)
    }

    @Test
    fun `a song liked here by hand isn't put beside Spotify's`() {
        here = listOf(song("mine").copy(title = "Song t1").toStored())
        onSpotify = listOf("t1")
        sync()
        assertEquals(listOf("mine"), ids)
        onSpotify = listOf("t5")
        sync()
        assertEquals(listOf("sp:t5"), ids)
    }

    @Test
    fun `a song found when it played is still the same like`() {
        onSpotify = listOf("t1", "t2", "t3")
        sync()
        found("t1")
        found("t2")
        sync()
        assertEquals(listOf("v1", "v2", "sp:t3"), ids)
        onSpotify = listOf("t2", "t3")
        sync()
        assertEquals(listOf("v2", "sp:t3"), ids)
        here = here.drop(1)
        runBlocking { likes.changed(song("v2"), false); likes.send() }
        assertEquals(listOf("t3"), onSpotify)
    }

    @Test
    fun `a Spotify song is liked and unliked without its YouTube Music one`() {
        sync()
        like("sp:t7")
        runBlocking { likes.changed(song("sp:t7"), true) }
        found("t7")
        runBlocking { likes.send() }
        assertEquals(listOf("t7"), onSpotify)
        assertEquals("v7", saved.links["t7"])
        onSpotify = listOf("t8") + onSpotify
        sync()
        here = here.drop(1)
        runBlocking { likes.changed(song("sp:t8"), false); likes.send() }
        assertEquals(listOf("t7"), onSpotify)
        assertEquals(listOf("v7"), ids)
    }

    @Test
    fun `liking a song that is here as Spotify's keeps it once`() {
        onSpotify = listOf("t1")
        sync()
        like("v1")
        runBlocking { likes.changed(song("v1"), true); likes.send() }
        assertEquals(listOf("v1"), ids)
        sync()
        assertEquals(listOf("v1"), ids)
    }

    @Test
    fun `an unlike on Spotify is one here, and an empty or failed list is none`() {
        known += listOf("t1", "t2")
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
        known += listOf("t1", "t2")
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
        known += listOf("t1", "t2")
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
        known += listOf("t1", "t2")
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
        known += listOf("t1", "t2")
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
    fun `songs another device of theirs brought in are the same likes`() {
        // Setup Sync came before the first look at Spotify; the other device found t1 already.
        here = listOf(song("v1").copy(title = "Song t1", durationText = "9:59"), song("sp:t2").copy(title = "Song t2")).map { it.toStored() }
        onSpotify = listOf("t1", "t2", "t3")
        sync()
        assertEquals(listOf("v1", "sp:t2", "sp:t3"), ids)
        // The other device found t2 and t3.
        here = here.map { it.copy(videoId = it.videoId.replace("sp:t", "v")) }
        sync()
        assertEquals(listOf("v1", "v2", "v3"), ids)
        onSpotify = listOf("t1", "t3")
        sync()
        assertEquals(listOf("v1", "v3"), ids)
        // Unliked on a device without the sign-in: it doesn't come back, and Spotify keeps it.
        here = here.drop(1)
        sync()
        assertEquals(listOf("v3"), ids)
        assertEquals(listOf("t1", "t3"), onSpotify)
    }
}
