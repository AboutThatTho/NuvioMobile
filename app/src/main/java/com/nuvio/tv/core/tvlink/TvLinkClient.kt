package com.nuvio.tv.core.tvlink

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import javax.net.ssl.SSLSocket

/** How connecting to a TV ended. */
internal sealed interface TvLinkAnswer {
    class Connected(val link: TvLinkClient) : TvLinkAnswer
    class Refused(val why: Refusal) : TvLinkAnswer
    data object NoAnswer : TvLinkAnswer
}

/** The phone's side of the link, once a TV has let it in ([connect]). */
internal class TvLinkClient private constructor(
    private val socket: SSLSocket,
    private val input: DataInputStream,
    private val out: DataOutputStream,
    /** The TV's key: how it is known next time. */
    val tv: String,
    val tvName: String,
    /** This phone's own key. */
    val phone: String,
) : Closeable {
    private val sender = Executors.newSingleThreadExecutor()

    /** Sends in order, off the caller's thread. A TV that is gone shows in [listen]. */
    fun send(message: PhoneSays) {
        runCatching { sender.execute { runCatching { TvLinkWire.send(out, message) }.onFailure { runCatching { socket.close() } } } }
    }

    /** Hears the TV until it is gone. Blocks. */
    fun listen(onState: (TvState) -> Unit) {
        runCatching {
            socket.soTimeout = TvLinkServer.SILENCE_MS
            while (true) (TvLinkWire.fromTv(input, TvLinkWire.MAX_BYTES_KNOWN) as? TvSays.State)?.let { onState(it.state) }
        }
        close()
    }

    override fun close() {
        sender.shutdownNow()
        runCatching { socket.close() }
    }

    companion object {
        private const val CONNECT_MS = 4_000
        private const val ANSWER_MS = 8_000
        /** How long the person at the TV has, and a little more. */
        const val ASK_MS = 60_000L

        /**
         * Connects to the TV at [address] and waits to be let in. Blocks. [expected] tells whether the key the TV shows
         * belongs to the TV that was picked; [onAsk] gets the code to show while the TV asks.
         */
        fun connect(identity: TvLinkIdentity, address: InetSocketAddress, name: String, expected: (String) -> Boolean, onAsk: (String) -> Unit, onSocket: (Closeable) -> Unit = {}): TvLinkAnswer {
            val plain = Socket()
            onSocket(plain)
            var kept = false
            try {
                val socket = secure(plain, identity, address)
                val tv = TvLinkIdentity.peerOf(socket.session)
                if (!expected(tv)) return TvLinkAnswer.NoAnswer
                val input = DataInputStream(socket.inputStream.buffered())
                val out = DataOutputStream(socket.outputStream.buffered())
                val number = TvLinkCode.number()
                TvLinkWire.send(out, PhoneSays.Hello(name, TvLinkCode.commit(number)))
                while (true) when (val answer = TvLinkWire.fromTv(input)) {
                    is TvSays.Ask -> {
                        TvLinkWire.send(out, PhoneSays.Reveal(number))
                        onAsk(TvLinkCode.code(identity.fingerprint, tv, number, answer.number))
                        socket.soTimeout = (ASK_MS + ANSWER_MS).toInt()
                    }
                    is TvSays.Welcome -> { kept = true; return TvLinkAnswer.Connected(TvLinkClient(socket, input, out, tv, answer.name, identity.fingerprint)) }
                    is TvSays.Refused -> return TvLinkAnswer.Refused(answer.why)
                    else -> Unit
                }
            } catch (_: Exception) {
                return TvLinkAnswer.NoAnswer
            } finally {
                if (!kept) runCatching { plain.close() }
            }
        }

        /** Whether the TV at [address] is awake, or null when it isn't there. Asks nobody and connects to nothing. Blocks. */
        fun look(identity: TvLinkIdentity, address: InetSocketAddress, expected: (String) -> Boolean): Boolean? = Socket().use { plain ->
            runCatching {
                val socket = secure(plain, identity, address)
                if (!expected(TvLinkIdentity.peerOf(socket.session))) return null
                TvLinkWire.send(DataOutputStream(socket.outputStream.buffered()), PhoneSays.Look)
                // An older version hangs up on the question: it is there, and says nothing about standby.
                runCatching { TvLinkWire.fromTv(DataInputStream(socket.inputStream.buffered())) as? TvSays.Here }.getOrNull()?.awake ?: true
            }.getOrNull()
        }

        private fun secure(plain: Socket, identity: TvLinkIdentity, address: InetSocketAddress): SSLSocket {
            plain.connect(address, CONNECT_MS)
            return (identity.ssl().socketFactory.createSocket(plain, address.hostString, address.port, true) as SSLSocket).apply {
                enabledProtocols = supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
                soTimeout = ANSWER_MS
                tcpNoDelay = true
                startHandshake()
            }
        }
    }
}
