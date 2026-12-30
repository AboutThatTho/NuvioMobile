package com.nuvio.tv.core.party

import com.nuvio.tv.core.tvlink.TvLinkServer
import fi.iki.elonen.NanoHTTPD
import java.net.InetAddress
import java.security.SecureRandom
import kotlinx.serialization.Serializable

/** What a guest's page shows. [name]: theirs, null until they gave one. */
@Serializable
internal data class PartyGuestPage(val title: String, val tv: String, val name: String? = null, val messages: List<PartyGuestLine> = emptyList(), val reactions: List<String> = PartyChat.REACTIONS)

@Serializable
internal data class PartyGuestLine(val key: String, val name: String, val words: String, val mine: Boolean, val failed: Boolean = false)

/** The people chatting from the web page of this TV, each known by the [id] their browser made up. Two of them never have the same name. */
internal class PartyGuests(private val nowMs: () -> Long = System::currentTimeMillis) {
    private class Guest(var name: String, var sent: ArrayDeque<Long> = ArrayDeque())
    private val guests = LinkedHashMap<String, Guest>()

    @Synchronized fun name(id: String): String? = guests[id]?.name

    /** The name they got: with a number after it when someone else has it. Null when there is nothing to call them by, or no room. */
    @Synchronized fun enter(id: String, wanted: String): String? {
        val name = PartyGuest.cleanName(wanted) ?: return null
        if (id.length !in 8..64 || (id !in guests && guests.size >= MOST)) return null
        val taken = guests.filterKeys { it != id }.values.map { it.name.lowercase() }
        val free = if (name.lowercase() !in taken) name else (2..MOST + 1).map { "${name.take(PartyGuest.NAME_LENGTH - 3)} $it" }.first { it.lowercase() !in taken }
        guests.getOrPut(id) { Guest(free) }.name = free
        return free
    }

    /** Whether they may send one more now: a few at once is fine, a flood isn't. */
    @Synchronized fun maySend(id: String): Boolean {
        val sent = guests[id]?.sent ?: return false
        val now = nowMs()
        while (sent.isNotEmpty() && now - sent.first() > 10_000L) sent.removeFirst()
        if (sent.size >= 10) return false
        sent.addLast(now)
        return true
    }

    private companion object { const val MOST = 12 }
}

/**
 * The web page a guest gets by scanning the TV during a watch party: the chat, without an app or an account. Only for
 * the home network, and only at the address in the code. [chat] is what may be read on this TV now.
 */
internal class PartyGuestServer(
    private val html: () -> String, private val title: () -> String, private val tv: String, private val chat: () -> List<PartyChatMessage>,
    private val say: (words: String, guest: String) -> Unit, private val react: (emoji: String, guest: String) -> Unit,
) : NanoHTTPD(0) {
    private val guests = PartyGuests()
    val path = "/chat/" + SecureRandom().let { random -> (1..10).map { LETTERS[random.nextInt(LETTERS.length)] }.joinToString("") } + "/"

    override fun serve(session: IHTTPSession): Response {
        val home = runCatching { TvLinkServer.isHome(InetAddress.getByName(session.remoteIpAddress)) }.getOrDefault(false)
        if (!home || !session.uri.startsWith(path)) return plain(Response.Status.NOT_FOUND)
        val id = session.headers["x-guest"].orEmpty()
        return when (session.uri.removePrefix(path)) {
            "" -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html()).apply {
                addHeader("Cache-Control", "no-store")
                addHeader("X-Content-Type-Options", "nosniff")
            }
            "state" -> state(id)
            "name" -> post(session) { if (guests.enter(id, it) == null) plain(Response.Status.BAD_REQUEST) else state(id) }
            "say" -> post(session) { words -> asGuest(id) { say(words, it) } }
            "react" -> post(session) { emoji -> asGuest(id) { react(emoji, it) } }
            else -> plain(Response.Status.NOT_FOUND)
        }
    }

    private fun asGuest(id: String, act: (String) -> Unit): Response {
        val name = guests.name(id) ?: return plain(Response.Status.FORBIDDEN)
        if (!guests.maySend(id)) return plain(Response.Status.TOO_MANY_REQUESTS)
        act(name)
        return state(id)
    }

    private fun state(id: String): Response {
        val name = guests.name(id)
        val lines = if (name == null) emptyList() else chat().takeLast(MOST).map {
            PartyGuestLine(it.key, it.guest ?: it.name, it.body, mine = it.mine && it.guest == name, failed = it.status == PartyChatStatus.Failed)
        }
        val page = PartyGuestPage(title(), tv, name, lines)
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", PartyApi.json.encodeToString(PartyGuestPage.serializer(), page)).apply { addHeader("Cache-Control", "no-store") }
    }

    private inline fun post(session: IHTTPSession, act: (String) -> Response): Response {
        val size = session.headers["content-length"]?.toIntOrNull() ?: 0
        if (session.method != Method.POST || size !in 1..MOST_BYTES) return plain(Response.Status.BAD_REQUEST)
        val bytes = ByteArray(size)
        var read = 0
        while (read < size) read += session.inputStream.read(bytes, read, size - read).also { if (it < 0) return plain(Response.Status.BAD_REQUEST) }
        return act(String(bytes, Charsets.UTF_8))
    }

    private fun plain(status: Response.Status) = newFixedLengthResponse(status, MIME_PLAINTEXT, "")

    private companion object {
        const val MOST = 50
        const val MOST_BYTES = 4_000
        const val LETTERS = "abcdefghjkmnpqrstuvwxyz23456789"
    }
}
