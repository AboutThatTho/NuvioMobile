package com.nuvio.tv.youtube

import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

/** The row under the player's buttons holds the playlist that plays, and other videos when there is none. */
class NuTubePlayerRowTest {
    private fun videos(vararg ids: String) = ids.map { YtItem(
        kind = YtKind.VIDEO, videoId = it, title = it, author = null, thumbnail = null, badge = null, isLive = false,
        channelId = null, percentWatched = 0, source = mockk<MediaItem>(relaxed = true)
    ) }
    private fun row(videoId: String, playlist: List<YtItem>) = playerRowFor(videoId, playlist, videos("x", "y")).let { (row, at) -> row.map { it.videoId } to at }

    @Test fun `a playlist's other videos, opening on the next one`() = assertEquals(listOf("a", "b", "d") to 2, row("c", videos("a", "b", "c", "d")))
    @Test fun `on its last video the row opens at its end`() = assertEquals(listOf("a", "b") to 1, row("c", videos("a", "b", "c")))
    @Test fun `without a playlist, videos like it`() = assertEquals(listOf("x", "y") to 0, row("c", emptyList()))
    @Test fun `a playlist of one video, videos like it`() = assertEquals(listOf("x", "y") to 0, row("c", videos("c")))
}
