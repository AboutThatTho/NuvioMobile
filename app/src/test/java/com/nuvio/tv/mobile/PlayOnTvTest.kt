package com.nuvio.tv.mobile

import androidx.core.os.bundleOf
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

    @Test fun `without a TV a channel plays here`() {
        assertFalse(PlayOnTv.takesChannel("k", "One", picked = true))
        assertFalse(PlayOnTv.hasChannel)
    }
}
