package com.nuvio.tv.livetv.data

import com.nuvio.tv.livetv.data.LiveTvPosterResolver.Companion.searchTitleFor
import com.nuvio.tv.livetv.data.LiveTvPosterResolver.Companion.typeHint
import com.nuvio.tv.livetv.model.EpgProgram
import org.junit.Assert.assertEquals
import org.junit.Test

class ShowOrFilmTest {
    private fun listing(title: String, minutes: Long) = EpgProgram(startMs = 0L, stopMs = minutes * 60_000L, title = title, description = null, icon = null)
    private fun kind(title: String, minutes: Long) = typeHint(listing(title, minutes), null)?.kind

    @Test
    fun `a season in the title is a show, however long the block`() {
        val show = LiveTvPosterResolver.Kind.SERIES
        assertEquals(show, kind("Invincible Fight Girl (Season 1)", 690))
        assertEquals(show, kind("Invincible Fight Girl (Season 1)", 100))
        assertEquals(show, kind("The Show - Season 2", 100))
        assertEquals(show, kind("The Show S01E04", 100))
        assertEquals("Invincible Fight Girl", searchTitleFor(listing("Invincible Fight Girl (Season 1)", 690), null))
    }

    @Test
    fun `a film stays a film, a block of many hours is a show`() {
        assertEquals(LiveTvPosterResolver.Kind.MOVIE, kind("Open Season 2", 100))
        assertEquals("Open Season 2", searchTitleFor(listing("Open Season 2", 100), null))
        assertEquals(LiveTvPosterResolver.Kind.MOVIE, kind("Gone with the Wind", 270))
        assertEquals(LiveTvPosterResolver.Kind.SERIES, kind("Bob's Burgers", 480))
    }

    @Test
    fun `a long game is not a film`() {
        assertEquals(null, kind("LIVE: NFL Football", 180))
        assertEquals(null, kind("NFL Football ᴸᴵⱽᴱ", 180))
        assertEquals(null, kind("Lakers vs Celtics", 150))
    }
}
