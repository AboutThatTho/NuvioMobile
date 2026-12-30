package com.nuvio.tv.mobile

import androidx.core.os.bundleOf
import com.music.bitchord.data.model.Song
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a page of sources or a player asks the TV to play. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlayOnTvTest {
    @Test fun `an episode goes over with all its page needs`() = assertEquals(
        PlayOnTvRequest(
            PlayOnTvRequest.Kind.TITLE, "tt0903747", "Breaking Bad", "series", "tt0903747:1:2", "Breaking Bad", 1, 2, "Cat's in the Bag...",
            poster = "p", year = "2008", runtime = 48, fromStart = true, chooseSource = true
        ),
        PlayOnTv.requestOf(
            bundleOf(
                "contentId" to "tt0903747", "contentType" to "series", "videoId" to "tt0903747:1:2", "title" to "Breaking Bad", "season" to "1", "episode" to "2",
                "episodeName" to "Cat's in the Bag...", "poster" to "p", "backdrop" to "", "year" to "2008", "runtime" to "48", "startFromBeginning" to "true", "manualSelection" to "true"
            )
        )
    )

    @Test fun `a nuTube video goes by its own id`() = assertEquals(
        PlayOnTvRequest(PlayOnTvRequest.Kind.NUTUBE, "dQw4w9WgXcQ", "A song"),
        PlayOnTv.requestOf(bundleOf("contentId" to "youtube:dQw4w9WgXcQ", "contentType" to "youtube", "title" to "A song"))
    )

    @Test fun `what only the phone has stays on the phone`() {
        assertNull(PlayOnTv.requestOf(bundleOf("contentType" to "cloud", "contentId" to "x", "title" to "File")))
        assertNull(PlayOnTv.requestOf(bundleOf("contentType" to "movie", "title" to "A recording")))
        assertNull(PlayOnTv.requestOf(bundleOf("contentType" to "movie", "contentId" to "tt1", "downloadMode" to "true")))
    }

    private fun song(id: String, uri: String? = null) = Song(id, "Song $id", "Someone", null, localUri = uri, localPath = uri)

    @Test fun `songs go over from the one picked, without the files only this phone has`() {
        val songs = listOf(song("a"), song("local:1", "content://1"), song("b", "content://download"), song("navidrome:2", "http://home/2"))
        val sent = PlayOnTv.requestOf(songs, 2)!!
        assertEquals(listOf("a", "b", "navidrome:2"), sent.songs.map { it.videoId })
        assertEquals("b", sent.songs[sent.startAt].videoId)
        assertEquals(listOf(null, null, "http://home/2"), sent.songs.map { it.localUri })
        assertNull("A file on this phone plays here", PlayOnTv.requestOf(songs, 1))
        assertFalse("Without a TV songs play here", PlayOnTv.takesSongs(songs, 0))
    }

    @Test fun `of a very long list the part around the song goes over`() {
        val sent = PlayOnTv.requestOf(List(3_000) { song("s$it") }, 1_000)!!
        assertEquals("s1000", sent.songs[sent.startAt].videoId)
        assertEquals(500, sent.songs.size)
        assertEquals("s2", PlayOnTv.requestOf(List(3) { song("s$it") }, 2)!!.run { songs[startAt].videoId })
    }

    @Test fun `without a TV a channel plays here`() {
        assertFalse(PlayOnTv.takesChannel("k", "One", picked = true))
        assertFalse(PlayOnTv.hasChannel)
    }
}
