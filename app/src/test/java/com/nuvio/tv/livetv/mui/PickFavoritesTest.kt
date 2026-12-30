package com.nuvio.tv.livetv.mui

import com.nuvio.tv.livetv.model.ChannelGroup
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PickFavoritesTest {
    @Test fun `a category offers it but Favorites, Recently Watched and a search do not`() {
        assertTrue(canPickFavorites("p:News"))
        assertTrue(canPickFavorites(ChannelGroup.ALL))
        for (id in listOf("", ChannelGroup.FAVORITES, ChannelGroup.RECENT, ChannelGroup.SEARCH)) assertFalse(canPickFavorites(id))
    }
}
