package com.nuvio.tv.core.party

import android.util.Log
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/*
 * The chat of a watch party. It is Nuvio's own: messages go through its server, so people on Nuvio's phone app see them
 * too. How messages are kept and sent again is adapted from PartyChat.kt in NuvioMobile (github.com/NuvioMedia/NuvioMobile, GPL-3.0).
 */

enum class PartyChatStatus { Sent, Sending, Failed }

/** [key] stays the same once the server has numbered the message ([id]). [guest]: who wrote it, for someone chatting from the web page of [name]'s TV. [momentMs]: where the party was in the title [mediaKey] then; null for one from before this device joined. */
data class PartyChatMessage(
    val key: String,
    val id: Long?,
    val memberId: String,
    val name: String,
    val body: String,
    val sentAt: Long,
    val mine: Boolean,
    val guest: String? = null,
    val clientId: String? = null,
    val status: PartyChatStatus = PartyChatStatus.Sent,
    val momentMs: Long? = null,
    val mediaKey: String? = null,
)

/** An emoji to float up on the screen. */
/** [memberId]: who sent it (null for a guest chatting from a TV's web page, who has no seat of their own). */
data class PartyReaction(val emoji: String, val name: String, val memberId: String? = null)

/** What the chat needs from the party it is in. */
internal interface PartyChatRoom {
    val partyId: String
    /** Changes when this device had to join again. */
    val memberId: String
    val name: String
    suspend fun send(body: String, clientId: String): PartyChatSendResult
    suspend fun list(after: Long?): PartyChatHistory
    /** Where the party was in its title at [at], and the title's key. */
    fun momentAt(at: Long): Pair<Long, String>?
}

/** All of its work is done on [scope], which runs one thing at a time. */
class PartyChat internal constructor(private val scope: CoroutineScope, private val nowMs: () -> Long) {
    private val _messages = MutableStateFlow<List<PartyChatMessage>>(emptyList())
    val messages: StateFlow<List<PartyChatMessage>> = _messages.asStateFlow()

    private val _reactions = MutableSharedFlow<PartyReaction>(extraBufferCapacity = 32)
    val reactions: SharedFlow<PartyReaction> = _reactions.asSharedFlow()

    private val syncLock = Mutex()
    private var room: PartyChatRoom? = null
    private val ownIds = mutableSetOf<String>()
    private var loaded = false

    /** Sends [text] as this device's member, or as a [guest] of it. It shows at once, and says so when it didn't go through. */
    fun send(text: String, guest: String? = null) {
        val words = text.trim()
        if (words.isEmpty()) return
        scope.launch {
            val room = room ?: return@launch
            val key = buildString { repeat(CLIENT_ID_LENGTH) { append(CLIENT_ID_LETTERS[Random.nextInt(CLIENT_ID_LETTERS.length)]) } }
            val from = guest?.let(PartyGuest::cleanName)
            val body = (if (from == null) words else PartyGuest.write(from, words)).take(MAX_LENGTH)
            val message = PartyChatPayload(id = 0L, memberId = room.memberId, name = room.name, body = body, clientId = key, sentAt = nowMs(), mine = true)
                .toMessage(room, live = true).copy(key = key, id = null, status = PartyChatStatus.Sending)
            _messages.update { it + message }
            deliver(room, message, body)
        }
    }

    /** Sends a message that didn't go through again. */
    fun retry(key: String) {
        scope.launch {
            val room = room ?: return@launch
            _messages.value.firstOrNull { it.key == key && it.status == PartyChatStatus.Failed }?.let { again(room, it) }
        }
    }

    internal fun start(next: PartyChatRoom) {
        scope.launch {
            if (room?.partyId != next.partyId) reset()
            room = next
            ownIds += next.memberId
            sync()
        }
    }

    internal fun stop() { scope.launch { reset() } }

    /** After the connection was away: what was missed, and what didn't get out. */
    internal fun refresh() {
        scope.launch {
            sync()
            val room = room ?: return@launch
            _messages.value.filter { it.status == PartyChatStatus.Failed }.forEach { again(room, it) }
        }
    }

    internal fun receive(message: PartyChatPayload) {
        scope.launch { room?.let { apply(it, listOf(message), live = true) } }
    }

    internal fun react(reaction: PartyReaction) { _reactions.tryEmit(reaction) }

    private suspend fun again(room: PartyChatRoom, message: PartyChatMessage) {
        setStatus(message.key, PartyChatStatus.Sending)
        deliver(room, message, if (message.guest == null) message.body else PartyGuest.write(message.guest, message.body).take(MAX_LENGTH))
    }

    private suspend fun sync() = syncLock.withLock {
        val room = room ?: return@withLock
        val after = if (loaded) _messages.value.mapNotNull { it.id }.maxOrNull() else null
        val history = asked("Chat history failed") { room.list(after) }?.takeIf { it.error == null } ?: return@withLock
        if (this.room?.partyId != room.partyId) return@withLock
        val live = loaded
        loaded = true
        // A full page may have a gap before it, so what is older goes.
        val oldest = history.messages.minOfOrNull { it.id }
        if (after != null && oldest != null && history.messages.size >= HISTORY_PAGE) _messages.update { all -> all.filter { it.id == null || it.id >= oldest } }
        apply(room, history.messages, live)
    }

    private suspend fun deliver(room: PartyChatRoom, message: PartyChatMessage, body: String) {
        val sent = asked("Chat message failed") { room.send(body, message.key) }?.message
        if (this.room?.partyId != room.partyId) return
        if (sent == null) setStatus(message.key, PartyChatStatus.Failed) else apply(room, listOf(sent.copy(clientId = sent.clientId ?: message.key, mine = true)), live = true)
    }

    private fun apply(room: PartyChatRoom, payloads: List<PartyChatPayload>, live: Boolean) {
        val incoming = payloads.map { it.toMessage(room, live) }
        _messages.update { mergePartyChat(it, incoming).takeLast(KEPT) }
    }

    private fun setStatus(key: String, status: PartyChatStatus) =
        _messages.update { all -> all.map { if (it.key == key && it.id == null) it.copy(status = status) else it } }

    private fun reset() {
        room = null
        ownIds.clear()
        loaded = false
        _messages.value = emptyList()
    }

    private fun PartyChatPayload.toMessage(room: PartyChatRoom, live: Boolean): PartyChatMessage {
        val (guest, words) = PartyGuest.read(body)
        val moment = if (live) room.momentAt(sentAt) else null
        return PartyChatMessage(
            key = "id:$id", id = id, memberId = memberId, name = name, body = words, sentAt = sentAt, mine = mine || memberId in ownIds,
            guest = guest, clientId = clientId, momentMs = moment?.first, mediaKey = moment?.second,
        )
    }

    private suspend fun <T> asked(failed: String, block: suspend () -> T): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Log.w("PartyChat", failed, error)
        null
    }

    companion object {
        /** The longest message the server takes. */
        const val MAX_LENGTH = 500
        /** The reactions there are. Anything else that arrives as one is passed over. */
        val REACTIONS = listOf("😂", "😮", "😍", "😭", "👏", "🔥")
        private const val HISTORY_PAGE = 100
        private const val KEPT = 200
        private const val CLIENT_ID_LENGTH = 20
        private const val CLIENT_ID_LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    }
}

/** [incoming] put in with what is there: each once, in the server's order, with those still on their way last. */
internal fun mergePartyChat(current: List<PartyChatMessage>, incoming: List<PartyChatMessage>): List<PartyChatMessage> {
    val numbered = current.filter { it.id != null }.associateByTo(mutableMapOf()) { it.id }
    val waiting = current.filter { it.id == null }.toMutableList()
    incoming.forEach { message ->
        if (message.id == null || message.id in numbered) return@forEach
        val own = waiting.firstOrNull { message.mine && it.key == message.clientId }
        if (own != null) waiting -= own
        numbered[message.id] = if (own == null) message else message.copy(key = own.key, momentMs = own.momentMs, mediaKey = own.mediaKey)
    }
    return numbered.values.sortedBy { it.id } + waiting
}

/** No Spoilers: what may be read at [positionMs] of the title [mediaKey]. Your own messages always, and all of them unless you are [behind] the party. */
internal fun List<PartyChatMessage>.upTo(positionMs: Long, mediaKey: String?, behind: Boolean): List<PartyChatMessage> =
    if (!behind) this else filter { it.mine || it.momentMs == null || it.mediaKey != mediaKey || it.momentMs <= positionMs }

/**
 * A guest has no seat of their own in the party, so their messages go out as the TV's, with their name in front:
 * "Alex: hello" to any app. The mark after the colon, which nobody sees or types, tells it from someone writing that.
 */
internal object PartyGuest {
    private const val MARK = ":\u2063 "
    const val NAME_LENGTH = 24

    fun cleanName(name: String): String? = name.filterNot { it.isISOControl() || it == MARK[1] }.trim().take(NAME_LENGTH).trim().ifEmpty { null }
    fun write(name: String, words: String) = name + MARK + words
    fun read(body: String): Pair<String?, String> {
        val at = body.indexOf(MARK)
        return if (at !in 1..NAME_LENGTH) null to body else body.take(at) to body.drop(at + MARK.length)
    }
}
