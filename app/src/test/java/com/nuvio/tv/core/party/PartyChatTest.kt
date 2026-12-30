package com.nuvio.tv.core.party

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PartyChatTest {
    private class Room(override val partyId: String = "p", override val memberId: String = "me") : PartyChatRoom {
        override val name = "Sam"
        val bodies = mutableListOf<String>()
        val history = mutableListOf<PartyChatPayload>()
        var online = true
        override suspend fun send(body: String, clientId: String): PartyChatSendResult {
            check(online) { "offline" }
            bodies += body
            return PartyChatSendResult(PartyChatPayload(100L + bodies.size, memberId, "Sam", body, clientId, 5L))
        }
        override suspend fun list(after: Long?) = PartyChatHistory(history.filter { it.id > (after ?: 0L) })
        override fun momentAt(at: Long) = at * 10 to "movie"
    }

    private val chat = PartyChat(TestScope(UnconfinedTestDispatcher())) { 5L }
    private fun from(id: Long, body: String, at: Long = id) = PartyChatPayload(id, "mia", "Mia", body, sentAt = at)
    private fun words() = chat.messages.value.map { it.body }

    @Test fun `what was said before is there, and a message that comes twice shows once`() {
        val room = Room().apply { history += from(1, "hi") }
        chat.start(room)
        chat.receive(from(2, "there"))
        chat.receive(from(2, "there"))
        assertEquals(listOf("hi", "there"), words())
        assertNull(chat.messages.value.first().momentMs)
        assertEquals(20L, chat.messages.value.last().momentMs)
    }

    @Test fun `your own message shows once, also when the server sends it to you too`() {
        val room = Room()
        chat.start(room)
        chat.send("  hello ")
        val sent = chat.messages.value.single()
        assertEquals(PartyChatStatus.Sent, sent.status)
        chat.receive(PartyChatPayload(101L, "me", "Sam", "hello", sent.clientId, 5L))
        assertEquals(listOf("hello"), words())
        assertEquals(true, chat.messages.value.single().mine)
    }

    @Test fun `a message that didn't go out says so, and goes once the connection is back`() {
        val room = Room().apply { online = false }
        chat.start(room)
        chat.send("hello", guest = "Alex")
        assertEquals(PartyChatStatus.Failed, chat.messages.value.single().status)
        room.online = true
        chat.refresh()
        assertEquals(PartyChatStatus.Sent, chat.messages.value.single().status)
        assertEquals("Alex" to "hello", PartyGuest.read(room.bodies.single()))
    }

    @Test fun `another party starts empty`() {
        chat.start(Room().apply { history += from(1, "hi") })
        chat.start(Room(partyId = "q"))
        assertEquals(emptyList<String>(), words())
        chat.start(Room(partyId = "q").apply { history += from(1, "new") })
        chat.stop()
        assertEquals(emptyList<String>(), words())
    }

    @Test fun `a guest has their name, and nobody becomes one by typing a colon`() {
        chat.start(Room())
        chat.send("wait what", guest = " Alex\n ")
        chat.receive(from(200, "note: bring snacks"))
        assertEquals(listOf("Alex", null), chat.messages.value.map { it.guest })
        assertEquals(listOf("wait what", "note: bring snacks"), words())
        assertNull(PartyGuest.cleanName(" \n "))
    }

    @Test fun `with No Spoilers a message waits for its moment, only while you are behind`() {
        chat.start(Room())
        listOf(from(1, "early", 10), from(2, "late", 90)).forEach(chat::receive)
        chat.send("mine")
        fun read(at: Long, media: String = "movie", behind: Boolean = true) = chat.messages.value.upTo(at, media, behind).map { it.body }
        assertEquals(listOf("early", "mine"), read(500))
        assertEquals(listOf("early", "late", "mine"), read(900))
        assertEquals(listOf("early", "late", "mine"), read(500, behind = false))
        assertEquals(listOf("early", "late", "mine"), read(0, media = "next episode"))
    }
}
