package com.nuvio.tv.ui.screens.discover

import com.nuvio.tv.core.discover.DiscoverReadyMixes
import com.nuvio.tv.core.discover.DiscoverReadyTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DiscoverReadyTilesTest {
    private val mixes = DiscoverReadyMixes.tab(DiscoverReadyTab.YEAR, false, LocalDate.of(2026, 11, 13), "AU")

    private fun tile(index: Int, vararg arts: String) =
        DiscoverReadyTileState(mixes[index], art = arts.firstOrNull(), arts = arts.toList(), loaded = true)

    @Test
    fun `tiles side by side do not repeat one picture`() {
        val tiles = discoverDistinctArt(listOf(tile(0, "riverdale", "simpsons"), tile(1, "riverdale", "office"), tile(2, "riverdale", "friends")))
        assertEquals(listOf("riverdale", "office", "friends"), tiles.map { it.art })
    }

    @Test
    fun `a tile with no other picture keeps its own`() {
        val tiles = discoverDistinctArt(listOf(tile(0, "riverdale"), tile(1, "riverdale")))
        assertEquals(listOf("riverdale", "riverdale"), tiles.map { it.art })
    }

    @Test
    fun `a tile still loading stays as it is`() {
        val waiting = DiscoverReadyTileState(mixes[1])
        assertEquals(listOf("riverdale", null), discoverDistinctArt(listOf(tile(0, "riverdale"), waiting)).map { it.art })
    }

    @Test
    fun `the page says so only when no channel got an answer`() {
        val nothing = mixes.take(3).map { DiscoverReadyTileState(it, loaded = true) }
        assertTrue(DiscoverReadyState(tiles = nothing).failed)
        assertFalse(DiscoverReadyState(tiles = nothing.map { it.copy(loaded = false) }).failed)
        assertFalse(DiscoverReadyState(tiles = nothing.drop(1) + nothing[0].copy(names = listOf("Cheers"))).failed)
        assertFalse(DiscoverReadyState().failed)
    }

    @Test
    fun `two shows with one name are named once`() {
        assertEquals(listOf("Doctor Who", "Sherlock"), discoverDistinctNames(listOf("Doctor Who", "Sherlock", "Doctor Who ")))
    }
}
