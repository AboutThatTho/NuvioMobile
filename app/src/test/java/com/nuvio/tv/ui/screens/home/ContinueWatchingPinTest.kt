package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinueWatchingPinTest {
    private fun progress(id: String, watched: Long, type: String = "movie", part: Float = .4f) = WatchProgress(
        contentId = id, contentType = type, name = id, poster = null, backdrop = null, logo = null, videoId = id,
        season = null, episode = null, episodeTitle = null, position = (part * 1000).toLong(), duration = 1000, lastWatched = watched
    )
    private fun card(id: String, watched: Long) = ContinueWatchingItem.InProgress(progress(id, watched))
    private fun ids(items: List<ContinueWatchingItem>) = items.map { it.contentId() }

    @Test fun `the pinned title is first, the others keep their order`() {
        val state = HomeUiState(continueWatchingItems = listOf(card("a", 3), card("b", 2), card("c", 1)))
        val overlay = ContinueWatchingPinOverlay()
        assertEquals(listOf("c", "a", "b"), ids(overlay.apply(state, "c").continueWatchingItems))
        assertSame(state.continueWatchingItems, overlay.apply(state, null).continueWatchingItems)
        assertSame(state.continueWatchingItems, overlay.apply(state, "not here").continueWatchingItems)
    }

    @Test fun `a pinned show waiting for its next episode comes out of Upcoming`() {
        val state = HomeUiState(continueWatchingItems = listOf(card("a", 3)), upcomingItems = listOf(card("u", 2), card("v", 1)))
        val placed = ContinueWatchingPinOverlay().apply(state, "u")
        assertEquals(listOf("u", "a"), ids(placed.continueWatchingItems))
        assertEquals(listOf("v"), ids(placed.upcomingItems))
    }

    @Test fun `an old pinned title is ahead of everything newer`() {
        assertEquals(listOf("old", "new", "mid"), listOf(progress("mid", 5), progress("old", 1), progress("new", 9)).sortedWith(pinnedThenNewest("old")).map { it.contentId })
    }

    @Test fun `a finished film gives up its pin, a show keeps it`() {
        assertTrue(pinnedFilmFinished(listOf(progress("f", 1, part = .99f)), "f"))
        assertFalse(pinnedFilmFinished(listOf(progress("f", 1, part = .99f), progress("f", 2, part = .1f)), "f"))
        assertFalse(pinnedFilmFinished(listOf(progress("s", 1, type = "series", part = .99f)), "s"))
    }
}
