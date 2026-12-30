package com.nuvio.tv.core.tvlink

import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyChat
import com.nuvio.tv.core.party.PartyChatMessage
import com.nuvio.tv.core.party.PartyError
import com.nuvio.tv.core.party.PartyMedia
import com.nuvio.tv.core.party.PartyMember
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.core.party.PartyUiState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvWatchPartyTest {
    private val movie = PartyMedia("movie", "tt1", "movie", title = "The Lantern Keeper")
    private val other = PartyMedia("movie", "tt2", "movie", title = "Another")
    private val state = MutableStateFlow(PartyUiState())
    private val said = MutableStateFlow<List<PartyChatMessage>>(emptyList())
    private val canUse = MutableStateFlow(true)
    private val chat = mockk<PartyChat> { every { messages } returns said }
    private val repository = mockk<PartyRepository> {
        every { state } returns this@TvWatchPartyTest.state
        every { available } returns MutableStateFlow(true)
        every { canUse } returns this@TvWatchPartyTest.canUse
        every { chat } returns this@TvWatchPartyTest.chat
    }
    private val tv = TvWatchParty(repository)

    private fun player(media: PartyMedia?, at: Long = 0L, behind: Boolean = false) = mockk<WatchedOnTv> {
        every { partyMedia() } returns media
        every { state() } returns TvState(positionMs = at)
        every { behindParty() } returns behind
    }
    private fun inParty(media: PartyMedia = movie) {
        state.value = PartyUiState(ActiveParty("p", "K7P4XD", "me", "mia", listOf(PartyMember("me", "Sam"), PartyMember("mia", "Mia")), emptyMap(), media, 3, connected = true))
    }
    private fun message(id: Long, at: Long, mine: Boolean = false, guest: String? = null) =
        PartyChatMessage("id:$id", id, if (mine) "me" else "mia", if (mine) "Sam" else "Mia", "message $id", id, mine, guest, momentMs = at, mediaKey = movie.key)

    @Test fun `a party can start from what plays, once signed in`() {
        assertTrue(tv.look(player(movie)).canStart)
        assertFalse(tv.look(player(null)).canStart)
        assertFalse(tv.look(null).canStart)
        canUse.value = false
        assertEquals(PartyError.SignInRequired, tv.look(player(movie)).blocked)
        assertFalse(tv.look(player(movie)).canStart)
    }

    @Test fun `joining opens the party's title, unless it plays already`() = runBlocking {
        coEvery { repository.join("K7P4XD") } answers { inParty(); null }
        val join = PhoneSays.WatchParty(WatchPartyChange.JOIN, "K7P4XD")
        assertFalse(tv.change(join, player(movie)))
        assertTrue(tv.change(join, player(other)))
        assertTrue(tv.change(join, null))
        coEvery { repository.join("K7P4XD") } returns PartyError.Full
        assertFalse(tv.change(join, null))
        assertEquals(PartyError.Full, tv.look(null).problem)
    }

    @Test fun `starting takes what plays`() = runBlocking {
        coEvery { repository.create(movie) } returns null
        assertFalse(tv.change(PhoneSays.WatchParty(WatchPartyChange.START), player(movie)))
        coVerify { repository.create(movie) }
    }

    @Test fun `behind the party, the phone gets no message that would spoil what comes`() {
        inParty()
        said.value = listOf(message(1, at = 100), message(2, at = 900), message(3, at = 950, mine = true))
        val behind = tv.look(player(movie, at = 500, behind = true))
        assertEquals(listOf("id:1", "id:3"), behind.messages.map { it.key })
        assertEquals(1, behind.waiting)
        assertEquals(3, tv.look(player(movie, at = 500)).messages.size)
    }

    @Test fun `a guest at this TV is named, and is not you`() {
        inParty()
        said.value = listOf(message(1, at = 0, mine = true, guest = "Alex"))
        val shown = tv.look(player(movie)).messages.single()
        assertEquals("Alex", shown.name)
        assertTrue(shown.guest)
        assertFalse(shown.mine)
    }
}
