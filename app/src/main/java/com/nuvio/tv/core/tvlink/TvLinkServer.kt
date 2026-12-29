package com.nuvio.tv.core.tvlink

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

/** What the TV does for a phone, and which phones it lets in ([TvLinkHost]). */
internal interface TvLinkOwner {
    val name: String
    val state: StateFlow<TvState>
    /** False in standby. */
    val awake: Boolean
    fun knows(phone: String): Boolean
    /** Why nobody can be asked about this new phone now, or null. */
    suspend fun cannotAsk(phone: String): Refusal?
    /** Asks the person at the TV, and remembers a yes, which is null. */
    suspend fun ask(phone: String, name: String, code: String): Refusal?
    fun connected(phone: String)
    fun act(phone: String, message: PhoneSays)
    fun left(phone: String)
}

/** The TV's side of the link: phones on the same network connect here, and nothing they say is read before they are let in. */
internal class TvLinkServer(private val identity: TvLinkIdentity, private val owner: TvLinkOwner, wantedPort: Int) : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val phones: MutableSet<SSLSocket> = ConcurrentHashMap.newKeySet()
    private val listener: SSLServerSocket = (identity.ssl().serverSocketFactory.createServerSocket() as SSLServerSocket).apply {
        needClientAuth = true
        enabledProtocols = supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
        reuseAddress = true
        // The same port as last time, so a phone finds the TV again where it was.
        runCatching { bind(InetSocketAddress(wantedPort)) }.onFailure { bind(InetSocketAddress(0)) }
    }
    val port: Int get() = listener.localPort

    init {
        scope.launch {
            while (isActive) {
                val phone = runCatching { listener.accept() as SSLSocket }.getOrNull() ?: break
                if (phones.size >= MAX_PHONES || !isHome(phone.inetAddress)) { phone.close(); continue }
                phones += phone
                launch {
                    try { serve(phone) } catch (_: Exception) { /* The phone left. */ } finally {
                        phones -= phone
                        runCatching { phone.close() }
                    }
                }
            }
        }
    }

    private suspend fun serve(phone: SSLSocket) {
        phone.soTimeout = HANDSHAKE_MS
        phone.tcpNoDelay = true
        phone.startHandshake()
        val key = TvLinkIdentity.peerOf(phone.session)
        val input = DataInputStream(phone.inputStream.buffered())
        val out = DataOutputStream(phone.outputStream.buffered())
        val first = TvLinkWire.fromPhone(input)
        if (first == PhoneSays.Look) return TvLinkWire.send(out, TvSays.Here(owner.awake))
        val hello = first as? PhoneSays.Hello ?: return
        if (!owner.knows(key) && !letIn(key, hello, input, out)) return
        TvLinkWire.send(out, TvSays.Welcome(owner.name))
        owner.connected(key)
        val telling = scope.launch {
            try {
                while (isActive) {
                    val told = owner.state.value
                    TvLinkWire.send(out, TvSays.State(told))
                    withTimeoutOrNull(BEAT_MS) { owner.state.first { it != told } }
                }
            } catch (_: IOException) {
                // The phone left while it was being told something. Uncaught, that closed Nuvio in the middle of a film.
            } finally { runCatching { phone.close() } }
        }
        try {
            phone.soTimeout = SILENCE_MS
            while (true) TvLinkWire.fromPhone(input, TvLinkWire.MAX_BYTES_KNOWN)?.let { if (it != PhoneSays.Ping) owner.act(key, it) }
        } finally {
            telling.cancel()
            owner.left(key)
        }
    }

    private suspend fun letIn(key: String, hello: PhoneSays.Hello, input: DataInputStream, out: DataOutputStream): Boolean {
        owner.cannotAsk(key)?.let { TvLinkWire.send(out, TvSays.Refused(it)); return false }
        val number = TvLinkCode.number()
        TvLinkWire.send(out, TvSays.Ask(number))
        val theirs = (runInterruptible { TvLinkWire.fromPhone(input) } as? PhoneSays.Reveal)?.number ?: return false
        if (TvLinkCode.commit(theirs) != hello.commit) return false
        val name = hello.name.filterNot(Char::isISOControl).trim().take(60)
        val refusal = owner.ask(key, name, TvLinkCode.code(key, identity.fingerprint, theirs, number)) ?: return true
        TvLinkWire.send(out, TvSays.Refused(refusal))
        return false
    }

    override fun close() {
        scope.cancel()
        runCatching { listener.close() }
        phones.forEach { runCatching { it.close() } }
    }

    companion object {
        private const val MAX_PHONES = 6
        private const val HANDSHAKE_MS = 8_000
        /** The TV repeats itself this often when nothing changes, and lets a phone go after [SILENCE_MS] without a word. */
        const val BEAT_MS = 10_000L
        const val SILENCE_MS = 30_000

        /** An address of the home network itself, never one from the internet. */
        fun isHome(address: InetAddress): Boolean =
            address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress ||
                address.address.let { it.size == 16 && (it[0].toInt() and 0xFE) == 0xFC }
    }
}
