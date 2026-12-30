package com.nuvio.tv.core.party

import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyGuestServerTest {
    private val said = mutableListOf<Pair<String, String>>()
    private val reacted = mutableListOf<Pair<String, String>>()
    private var chat = listOf(PartyChatMessage("id:1", 1, "mia", "Mia", "hi", 1, mine = false))
    private val server = PartyGuestServer({ "<html>" }, { "The Lantern Keeper" }, "Living Room TV", { chat }, { words, who -> said += who to words }, { emoji, who -> reacted += who to emoji }).apply { start() }

    @After fun close() = server.stop()

    private fun ask(what: String, body: String? = null, guest: String = "guest-one", path: String = server.path): Pair<Int, String> {
        val link = URL("http://127.0.0.1:${server.listeningPort}$path$what").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        link.setRequestProperty("X-Guest", guest)
        if (body != null) { link.requestMethod = "POST"; link.doOutput = true; link.outputStream.use { it.write(body.toByteArray()) } }
        val code = link.responseCode
        return code to (if (code == 200) link.inputStream else link.errorStream)?.bufferedReader()?.readText().orEmpty()
    }
    private fun state(what: String = "state", body: String? = null, guest: String = "guest-one") = PartyApi.json.decodeFromString(PartyGuestPage.serializer(), ask(what, body, guest).second)

    @Test fun `a guest gives a name, reads and writes`() {
        assertEquals(200 to "<html>", ask(""))
        val before = state()
        assertNull(before.name)
        assertTrue(before.messages.isEmpty())
        assertEquals(403, ask("say", "hello").first)
        assertEquals("Zoë", state("name", " Zoë ").name)
        chat = chat + PartyChatMessage("k", null, "me", "Sam", "hello 😭", 2, mine = true, guest = "Zoë")
        assertEquals(listOf("Mia" to false, "Zoë" to true), state("say", "hello 😭").messages.map { it.name to it.mine })
        ask("react", "🔥")
        assertEquals(listOf("Zoë" to "hello 😭"), said)
        assertEquals(listOf("Zoë" to "🔥"), reacted)
    }

    @Test fun `only the address in the code works`() {
        assertEquals(404, ask("", path = "/chat/wrong/").first)
        assertEquals(404, ask("", path = "/").first)
        assertEquals(400, ask("name", "a".repeat(5_000)).first)
        assertEquals(400, ask("name", "  ").first)
    }

    @Test fun `two guests with one name are told apart, and a flood is stopped`() {
        var now = 0L
        val guests = PartyGuests { now }
        assertEquals("Alex", guests.enter("guest-one", "Alex"))
        assertEquals("alex 2", guests.enter("guest-two", "alex"))
        assertEquals("Alex", guests.enter("guest-one", "Alex"))
        repeat(10) { assertTrue(guests.maySend("guest-one")) }
        assertFalse(guests.maySend("guest-one"))
        assertTrue(guests.maySend("guest-two"))
        now = 11_000L
        assertTrue(guests.maySend("guest-one"))
        assertFalse(guests.maySend("a stranger"))
    }
}
