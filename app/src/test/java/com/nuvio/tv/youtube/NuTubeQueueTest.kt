package com.nuvio.tv.youtube

import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class NuTubeQueueTest {
    private fun video(id: String, live: Boolean = false, short: Boolean = false) = YtItem(
        kind = YtKind.VIDEO, videoId = id, title = id, author = null, thumbnail = null, badge = null, isLive = live, isShorts = short,
        channelId = null, percentWatched = 0, source = mockk<MediaItem>(relaxed = true)
    )

    private fun ids() = NuTubeQueue.items.value.map { it.videoId }

    @After fun empty() = NuTubeQueue.items.value.forEach { NuTubeQueue.remove(it.videoId) }

    @Test fun `play next goes first, add goes last, nothing is there twice`() {
        NuTubeQueue.add(video("a")); NuTubeQueue.add(video("b")); NuTubeQueue.add(video("a"))
        assertEquals(listOf("a", "b"), ids())
        NuTubeQueue.playNext(video("b"))
        assertEquals(listOf("b", "a"), ids())
    }

    @Test fun `the video on now is never its own next`() {
        assertNull(NuTubeQueue.after("a"))
        NuTubeQueue.add(video("a"))
        assertNull(NuTubeQueue.after("a"))
        NuTubeQueue.add(video("b"))
        assertEquals("b", NuTubeQueue.after("a")?.videoId)
    }

    @Test fun `live and Shorts stay out`() {
        assertFalse(NuTubeQueue.canHold(video("a", live = true)))
        assertFalse(NuTubeQueue.canHold(video("a", short = true)))
    }
}
