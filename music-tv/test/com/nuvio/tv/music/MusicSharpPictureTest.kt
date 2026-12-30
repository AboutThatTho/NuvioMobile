package com.nuvio.tv.music

import coil3.network.HttpException
import coil3.network.NetworkResponse
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The hero asks for the largest picture there is, and goes down to the card's own. */
class MusicSharpPictureTest {
    private fun still(id: String, name: String) = "https://i.ytimg.com/vi/$id/$name.jpg"

    @Test fun `a video's larger stills come first, its own last`() {
        val own = "https://i.ytimg.com/vi/abcDEF_-123/hq720.jpg?sqp=-oaymwEXCNUGE&rs=AMzJ"
        assertEquals(listOf(still("abcDEF_-123", "maxresdefault"), still("abcDEF_-123", "hq720"), still("abcDEF_-123", "sddefault"), own), sharpestPictures(own, 1440))
        assertEquals(still("abcDEF_-123", "maxresdefault"), sharpestPictures("https://i.ytimg.com/vi_webp/abcDEF_-123/hqdefault.webp", 1440).first())
    }

    @Test fun `a cover is asked for larger, and anything else left alone`() {
        assertEquals(listOf("https://lh3.googleusercontent.com/abc=w1440-h1440-l90-rj"), sharpestPictures("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj", 1440))
        listOf("https://i.scdn.co/image/ab67616d0000b273", "file:///music/cover.jpg", "https://i.ytimg.com/vi/abcDEF_-123/hqdefault_live.jpg").forEach { assertEquals(listOf(it), sharpestPictures(it, 1440)) }
    }

    @Test fun `one YouTube doesn't have isn't asked for again`() {
        val own = still("missing_one", "hqdefault")
        val first = SharpPicture(own)
        assertEquals(still("missing_one", "maxresdefault"), first.model)
        assertFalse(first.failed(HttpException(NetworkResponse(code = 404))))
        assertEquals(still("missing_one", "hq720"), first.model)
        assertEquals(still("missing_one", "hq720"), SharpPicture(own).model)
    }

    @Test fun `a lost connection goes down to the card's own picture, and tries the large one next time`() {
        val own = still("offline_one", "hqdefault")
        val picture = SharpPicture(own)
        repeat(3) { assertFalse(picture.failed(IOException())) }
        assertEquals(own, picture.model)
        assertTrue(picture.failed(IOException()))
        assertEquals(still("offline_one", "maxresdefault"), SharpPicture(own).model)
    }
}
