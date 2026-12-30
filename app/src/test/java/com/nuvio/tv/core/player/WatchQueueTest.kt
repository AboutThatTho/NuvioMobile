package com.nuvio.tv.core.player

import android.content.Context
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The queue of films and shows: what goes in, what plays after what, and whose it is. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class WatchQueueTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val heat = QueuedTitle("tt0113277", "movie", "Heat")
    private val dune = QueuedTitle("tmdb:438631", "movie", "Dune")
    private val show = QueuedTitle("tt0903747", "series", "Breaking Bad")
    private val second = show.copy(videoId = "tt0903747:1:2", season = 1, episode = 2)

    @Before fun empty() {
        listOf(1, 2).forEach { WatchQueue.forget(context, it) }
        WatchQueue.use(context, 1)
    }

    private val names get() = WatchQueue.items.value.map { it.key }

    @Test fun `titles play in the order they were added and leave as they start`() {
        listOf(heat, dune, heat).forEach(WatchQueue::add)
        assertEquals(listOf(heat.key, dune.key), names)
        assertEquals(heat, WatchQueue.next("tt1", "movie", "Something", null, null))
        assertEquals(heat, WatchQueue.take(heat.key))
        assertEquals(dune, WatchQueue.next("tt0113277", "movie", "Heat", null, null))
        WatchQueue.started("tmdb:438631", "movie", "Dune", null, null)
        assertNull(WatchQueue.next("tmdb:438631", "movie", "Dune", null, null))
        assertNull(WatchQueue.take(heat.key))
    }

    @Test fun `what is playing is never what plays next, even under another id`() {
        WatchQueue.add(dune)
        assertNull(WatchQueue.next("tt1160419", "movie", "Dune", null, null))
        assertNotNull("The same name, another film", WatchQueue.next("tmdb:841", "movie", "Dune", null, null))
    }

    @Test fun `one episode of a show follows another`() {
        WatchQueue.add(second)
        assertEquals(second, WatchQueue.next(show.id, "series", show.name, 1, 1))
        assertNull(WatchQueue.next(show.id, "series", show.name, 1, 2))
    }

    @Test fun `music videos, recordings and channels leave it alone`() {
        WatchQueue.add(heat)
        listOf("youtube", "recording", "cloud", "live", null).forEach { assertNull(WatchQueue.next("x", it, "Heat", null, null)) }
        WatchQueue.started("tt0113277", "youtube", "Heat", null, null)
        assertEquals(listOf(heat.key), names)
    }

    @Test fun `each profile has its own, and it is still there after a restart`() {
        WatchQueue.add(heat)
        WatchQueue.use(context, 2)
        assertEquals(emptyList<String>(), names)
        WatchQueue.add(second)
        WatchQueue.use(context, 1)
        assertEquals(listOf(heat.key), names)
        WatchQueue.forget(context, 2)
        WatchQueue.use(context, 2)
        assertEquals(emptyList<String>(), names)
    }

    @Test fun `only films and shows that can be found again go in`() {
        fun card(id: String, type: String) = QueuedTitle.of(
            MetaPreview(id, ContentType.fromString(type), type, "Name", null, PosterShape.POSTER, null, null, null, null, null, emptyList())
        )
        assertNotNull(card("tt1", "movie"))
        assertNotNull(card("kitsu:1", "anime"))
        assertNull(card("yt:abc", "youtube"))
        assertNull(card("", "movie"))
    }
}
