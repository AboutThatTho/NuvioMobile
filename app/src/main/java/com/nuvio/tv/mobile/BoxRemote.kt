package com.nuvio.tv.mobile

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/*
 * The remote built into Android TV and Google TV ("Android TV Remote Service", protocol version 2), the one Google's own
 * phone remote talks to. It presses buttons in every app. Fire TVs don't have it. How it speaks was learned from
 * github.com/tronikos/androidtvremote2 (Apache-2.0).
 */

/** This phone's key for TVs' own remotes. They want an RSA one, so it isn't the link's ([com.nuvio.tv.core.tvlink.TvLinkIdentity]). */
internal class BoxKey(val certificate: X509Certificate, val key: PrivateKey) {
    fun connect(address: InetSocketAddress): SSLSocket {
        val keys = object : X509ExtendedKeyManager() {
            override fun getPrivateKey(alias: String?) = key
            override fun getCertificateChain(alias: String?) = arrayOf(certificate)
            override fun getClientAliases(type: String?, issuers: Array<out Principal>?) = arrayOf(NAME).takeIf { type == "RSA" }
            override fun getServerAliases(type: String?, issuers: Array<out Principal>?): Array<String>? = null
            override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = NAME.takeIf { types?.contains("RSA") == true }
            override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
        }
        // The TV's certificate is its own: the code typed in pairing proves it, as it is made from both ends' keys ([BoxPairing.answer]).
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, type: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, type: String?) = Unit
        }
        val plain = Socket()
        try {
            plain.connect(address, CONNECT_MS)
            plain.soTimeout = ANSWER_MS
            plain.tcpNoDelay = true
            val ssl = SSLContext.getInstance("TLS").apply { init(arrayOf(keys), arrayOf(trust), null) }
            return (ssl.socketFactory.createSocket(plain, address.hostString, address.port, true) as SSLSocket).apply { startHandshake() }
        } catch (error: Exception) {
            runCatching { plain.close() }
            throw error
        }
    }

    companion object {
        private const val NAME = "nuvio"
        private const val CONNECT_MS = 4_000
        private const val ANSWER_MS = 10_000

        fun read(certificate: ByteArray, key: ByteArray) = BoxKey(
            CertificateFactory.getInstance("X.509").generateCertificate(certificate.inputStream()) as X509Certificate,
            KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(key))
        )

        /** A new key with a certificate it signed itself, for ten years. Android can only make those inside its key store, whose keys not every version can use for this. */
        fun make(now: Long = System.currentTimeMillis()): BoxKey {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val time = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            fun date(at: Long) = der(0x17, time.format(Date(at)).toByteArray())
            val sha256WithRsa = der(0x30, der(0x06, bytes(0x2A, 0x86, 0x48, 0x86, 0xF7, 0x0D, 0x01, 0x01, 0x0B)), der(0x05))
            val name = der(0x30, der(0x31, der(0x30, der(0x06, bytes(0x55, 0x04, 0x03)), der(0x0C, NAME.toByteArray()))))
            val signsItself = der(0x30, der(0x06, bytes(0x55, 0x1D, 0x13)), der(0x04, der(0x30, der(0x01, bytes(0xFF)), der(0x02, bytes(0)))))
            val called = der(0x30, der(0x06, bytes(0x55, 0x1D, 0x11)), der(0x04, der(0x30, der(0x82, NAME.toByteArray()))))
            val body = der(
                0x30, der(0xA0, der(0x02, bytes(2))), der(0x02, BigInteger.valueOf(now).toByteArray()), sha256WithRsa, name,
                der(0x30, date(now - DAY), date(now + 3_650 * DAY)), name, pair.public.encoded, der(0xA3, der(0x30, signsItself, called))
            )
            val signed = Signature.getInstance("SHA256withRSA").apply { initSign(pair.private); update(body) }.sign()
            return read(der(0x30, body, sha256WithRsa, der(0x03, bytes(0), signed)), pair.private.encoded)
        }

        private const val DAY = 86_400_000L
        private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

        private fun der(tag: Int, vararg parts: ByteArray): ByteArray {
            val size = parts.sumOf { it.size }
            val length = if (size < 0x80) bytes(size) else BigInteger.valueOf(size.toLong()).toByteArray().dropWhile { it == 0.toByte() }.toByteArray().let { bytes(0x80 or it.size) + it }
            return parts.fold(bytes(tag) + length) { all, part -> all + part }
        }
    }
}

/** Getting this phone let in ([pair]): the TV shows a code of six letters and digits, which is typed here. */
internal class BoxPairing(private val socket: SSLSocket, private val mine: PublicKey) : Closeable {
    private val input = BufferedInputStream(socket.inputStream)
    private val theirs = socket.session.peerCertificates.first().publicKey

    /** Has the TV show its code. */
    fun ask(name: String) {
        send(10, Proto.text(1, "atvremote") + Proto.text(2, name))
        hear(11)
        val sixHexDigits = Proto.number(1, 3) + Proto.number(2, 6)
        send(20, Proto.bytes(1, sixHexDigits) + Proto.number(3, 1))
        hear(20)
        send(30, Proto.bytes(1, sixHexDigits) + Proto.number(2, 1))
        hear(31)
        socket.soTimeout = TYPING_MS
    }

    /** Sends what was typed; false when that can't be the TV's code. Its first two digits check the rest. */
    fun answer(code: String): Boolean {
        val typed = runCatching { code.chunked(2).map { it.toInt(16).toByte() }.toByteArray() }.getOrNull()?.takeIf { code.length == 6 } ?: return false
        val secret = secret(mine, theirs, typed.drop(1).toByteArray())
        if (secret[0] != typed[0]) return false
        send(40, Proto.bytes(1, secret))
        return true
    }

    /** Waits until the TV has let the phone in. It hangs up when its code is put away. Blocks. */
    fun waitForYes() = hear(41)

    private fun send(field: Int, message: ByteArray) =
        Proto.write(socket.outputStream, Proto.number(1, 2) + Proto.number(2, OK) + Proto.bytes(field, message))

    private fun hear(field: Int) {
        val said = Proto.read(input)
        if (said.number(2) != OK || said.message(field) == null) throw IOException("Pairing refused")
    }

    override fun close() { runCatching { socket.close() } }

    companion object {
        const val PORT = 6467
        private const val OK = 200
        private const val TYPING_MS = 5 * 60_000

        fun secret(phone: PublicKey, tv: PublicKey, code: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").apply {
            listOf(phone, tv).forEach { key ->
                key as RSAPublicKey
                update(plain(key.modulus))
                update(plain(key.publicExponent))
            }
            update(code)
        }.digest()

        private fun plain(number: BigInteger) = number.toByteArray().let { if (it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
    }
}

/** Pressing a TV's buttons, once it has let this phone in ([BoxPairing]). */
internal class BoxRemote(private val socket: SSLSocket) : Closeable {
    enum class Press(val code: Int) { SHORT(3), HOLD(1), LET_GO(2) }

    /** Hears the TV until it is gone. [onReady]: buttons can be pressed. Blocks. */
    fun listen(onReady: () -> Unit) {
        val input = BufferedInputStream(socket.inputStream)
        socket.soTimeout = SILENCE_MS
        var features = FEATURES
        while (true) {
            val said = Proto.read(input)
            said.message(1)?.let {
                features = features and (it.number(1) ?: 0)
                send(1, Proto.number(1, features) + Proto.bytes(2, Proto.number(3, 1) + Proto.text(4, "1") + Proto.text(5, "atvremote") + Proto.text(6, "1.0.0")))
            }
            said.message(2)?.let {
                send(2, Proto.number(1, features))
                onReady()
            }
            said.message(8)?.let { send(9, Proto.number(1, it.number(1) ?: 0)) }
        }
    }

    /** Presses the button [key], one of Android's key codes. */
    fun press(key: Int, how: Press) = send(10, Proto.number(1, key) + Proto.number(2, how.code))

    private fun send(field: Int, message: ByteArray) = synchronized(this) { Proto.write(socket.outputStream, Proto.bytes(field, message)) }

    override fun close() { runCatching { socket.close() } }

    companion object {
        const val PORT = 6466
        /** Pings, keys, power, volume and links. Without typing: asking for it makes some TVs hide their own keyboard. */
        private const val FEATURES = 1 or 2 or 32 or 64 or 512
        /** The TV says something every five seconds. */
        private const val SILENCE_MS = 20_000
    }
}

/** The little of Google's protobuf that the TV's remote speaks: numbers and pieces of bytes, each with its field. */
internal object Proto {
    private const val MAX_BYTES = 1 shl 20

    class Message(private val numbers: Map<Int, Int>, private val pieces: Map<Int, ByteArray>) {
        fun number(field: Int): Int? = numbers[field]
        fun message(field: Int): Message? = pieces[field]?.let(::parse)
    }

    fun number(field: Int, value: Int) = varint(field shl 3) + varint(value)
    fun bytes(field: Int, value: ByteArray) = varint((field shl 3) or 2) + varint(value.size) + value
    fun text(field: Int, value: String) = bytes(field, value.toByteArray())

    fun write(out: java.io.OutputStream, message: ByteArray) {
        out.write(varint(message.size) + message)
        out.flush()
    }

    fun read(input: InputStream): Message {
        val size = varint(input).toInt()
        if (size !in 0..MAX_BYTES) throw IOException("Bad message length")
        return parse(take(input, size))
    }

    fun parse(message: ByteArray): Message {
        val numbers = mutableMapOf<Int, Int>()
        val pieces = mutableMapOf<Int, ByteArray>()
        val input = message.inputStream()
        while (input.available() > 0) {
            val tag = varint(input).toInt()
            val field = tag ushr 3
            when (tag and 7) {
                0 -> numbers[field] = varint(input).toInt()
                1 -> take(input, 8)
                2 -> pieces[field] = varint(input).let { if (it !in 0..input.available().toLong()) throw IOException("Bad piece") else take(input, it.toInt()) }
                5 -> take(input, 4)
                else -> throw IOException("Bad message")
            }
        }
        return Message(numbers, pieces)
    }

    private fun take(input: InputStream, size: Int): ByteArray {
        val bytes = ByteArray(size)
        var at = 0
        while (at < size) at += input.read(bytes, at, size - at).also { if (it < 0) throw EOFException() }
        return bytes
    }

    private fun varint(input: InputStream): Long {
        var value = 0L
        for (shift in 0 until 64 step 7) {
            val byte = input.read()
            if (byte < 0) throw EOFException()
            value = value or ((byte and 0x7F).toLong() shl shift)
            if (byte < 0x80) return value
        }
        throw IOException("Bad number")
    }

    private fun varint(value: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var left = value
        while (left and 0x7F.inv() != 0) {
            out.write((left and 0x7F) or 0x80)
            left = left ushr 7
        }
        out.write(left)
        return out.toByteArray()
    }
}
