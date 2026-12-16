package com.nuvio.app.core.lights

import android.util.Log
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val TAG = "NuvioLights"

/**
 * Smart Life (Tuya) lights over the home Wi-Fi: finds them by the announcements they broadcast,
 * then talks to each on TCP port 6668 with its local key, in protocol 3.3, 3.4 or 3.5 (the
 * framing and session-key exchange follow the open-source tinytuya / tuyapi implementations).
 */
internal object TuyaLocal {
    data class Seen(val id: String, val ip: String, val version: String)

    private val udpKey: ByteArray = MessageDigest.getInstance("MD5").digest("yGAdlopoPVldABfn".toByteArray())

    /** Listens for the lights' own announcements (each sends one every few seconds). */
    fun discover(waitMs: Long = 7_000L): Map<String, Seen> {
        val seen = LinkedHashMap<String, Seen>()
        val sockets = listOf(6666, 6667).mapNotNull { port ->
            runCatching {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 250
                    bind(InetSocketAddress(port))
                }
            }.onFailure { Log.i(TAG, "Tuya: can't listen on $port (${it.javaClass.simpleName})") }.getOrNull()
        }
        try {
            val until = System.currentTimeMillis() + waitMs
            val buffer = ByteArray(4096)
            while (System.currentTimeMillis() < until && sockets.isNotEmpty()) {
                for (socket in sockets) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val json = announcement(buffer.copyOf(packet.length)) ?: continue
                    val id = json.optString("gwId").ifBlank { json.optString("devId") }
                    val ip = json.optString("ip").ifBlank { packet.address.hostAddress.orEmpty() }
                    if (id.isNotBlank() && ip.isNotBlank()) seen[id] = Seen(id, ip, json.optString("version", "3.3"))
                }
            }
        } finally {
            sockets.forEach { runCatching { it.close() } }
        }
        Log.i(TAG, "Tuya: ${seen.size} lights announced themselves")
        return seen
    }

    private fun announcement(bytes: ByteArray): JSONObject? = runCatching {
        val prefix = ByteBuffer.wrap(bytes, 0, 4).int
        val plain: ByteArray = when (prefix) {
            0x000055AA -> {
                val length = ByteBuffer.wrap(bytes, 12, 4).int
                var payload = bytes.copyOfRange(16, (16 + length - 8).coerceAtMost(bytes.size))
                if (payload.size >= 4 && payload[0] == 0.toByte() && payload[1] == 0.toByte() && payload.size % 16 == 4) payload = payload.copyOfRange(4, payload.size)
                if (payload.firstOrNull() == '{'.code.toByte()) payload else ecbDecrypt(udpKey, payload)
            }
            0x00006699 -> gcmOpen(udpKey, bytes)
            else -> return null
        }
        val text = String(plain, Charsets.UTF_8)
        JSONObject(text.substring(text.indexOf('{')))
    }.getOrNull()

    // ------------------------------------------------------------------ one light

    /** A live connection to one light. Not thread-safe: the lights engine uses it from one thread. */
    class Link(
        private val id: String,
        private val ip: String,
        private val localKey: ByteArray,
        val version: String,
    ) {
        private var socket: Socket? = null
        private var out: OutputStream? = null
        private var sessionKey: ByteArray = localKey
        private var seq = 1
        @Volatile var lastDps: JSONObject? = null
            private set
        @Volatile var broken = false
            private set
        private val v34 = version == "3.4"
        private val v35 = version.startsWith("3.5")

        fun open() {
            val s = Socket()
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(ip, 6668), 3_000)
            s.soTimeout = 5_000
            socket = s
            out = s.getOutputStream()
            val input = DataInputStream(s.getInputStream())
            if (v34 || v35) negotiate(input)
            s.soTimeout = 0
            Thread({ readLoop(input) }, "NuvioTuyaRead").apply { isDaemon = true }.start()
            Log.i(TAG, "Tuya: connected to $ip (v$version)")
        }

        fun close() {
            runCatching { socket?.close() }
            socket = null
        }

        /** Sets data points, e.g. {"20": true, "24": "00f003e803e8"}. */
        fun set(dps: Map<String, Any>) {
            val payload = JSONObject(dps)
            val t = System.currentTimeMillis() / 1000
            if (v34 || v35) {
                val json = JSONObject().put("protocol", 5).put("t", t).put("data", JSONObject().put("dps", payload)).toString()
                send(CONTROL_NEW, versionHeader() + json.toByteArray())
            } else {
                val json = JSONObject().put("devId", id).put("uid", id).put("t", t.toString()).put("dps", payload).toString()
                send(CONTROL, versionHeader() + ecbEncrypt(localKey, json.toByteArray()), encrypted = true)
            }
        }

        /** Asks for the current state (it arrives in [lastDps]). */
        fun query() {
            if (v34 || v35) {
                send(DP_QUERY_NEW, "{}".toByteArray())
            } else {
                val t = (System.currentTimeMillis() / 1000).toString()
                val json = JSONObject().put("gwId", id).put("devId", id).put("uid", id).put("t", t).toString()
                send(DP_QUERY, ecbEncrypt(localKey, json.toByteArray()), encrypted = true)
            }
        }

        fun heartbeat() {
            if (v34 || v35) send(HEART_BEAT, "{}".toByteArray()) else send(HEART_BEAT, ecbEncrypt(localKey, "{}".toByteArray()), encrypted = true)
        }

        private fun versionHeader(): ByteArray = version.take(3).toByteArray() + ByteArray(12)

        private fun negotiate(input: DataInputStream) {
            val localNonce = ByteArray(16).also { random.nextBytes(it) }.map { HEX[(it.toInt() and 0x0F)] }.map { it.code.toByte() }.toByteArray()
            sessionKey = localKey
            send(SESS_KEY_NEG_START, localNonce)
            val reply = readFrame(input) ?: throw IOException("No session reply")
            var body = reply.second
            if (body.size > 48 && body.size % 16 != 0 && v34) body = body.copyOfRange(body.size - 48, body.size)
            if (body.size == 52) body = body.copyOfRange(4, 52)
            if (body.size < 48) throw IOException("Bad session reply (${body.size})")
            val remoteNonce = body.copyOfRange(0, 16)
            val check = hmac(localKey, localNonce)
            if (!check.contentEquals(body.copyOfRange(16, 48))) throw IOException("Wrong local key")
            send(SESS_KEY_NEG_FINISH, hmac(localKey, remoteNonce))
            val mixed = ByteArray(16) { (localNonce[it].toInt() xor remoteNonce[it].toInt()).toByte() }
            sessionKey = if (v35) {
                gcmSeal(localKey, localNonce.copyOfRange(0, 12), mixed, null).copyOfRange(0, 16)
            } else {
                ecbEncrypt(localKey, mixed, pad = false)
            }
        }

        private fun send(command: Int, plain: ByteArray, encrypted: Boolean = false) {
            val stream = out ?: throw IOException("Not connected")
            val frame = when {
                v35 -> frame6699(command, plain)
                v34 -> frame55aaHmac(command, ecbEncrypt(sessionKey, plain))
                else -> frame55aaCrc(command, plain) // 3.3: [plain] is already encrypted by the caller
            }
            try {
                stream.write(frame)
                stream.flush()
            } catch (error: IOException) {
                broken = true
                throw error
            }
        }

        private fun frame55aaCrc(command: Int, payload: ByteArray): ByteArray {
            val header = ByteBuffer.allocate(16).putInt(0x000055AA).putInt(seq++).putInt(command).putInt(payload.size + 8).array()
            val crc = CRC32().apply { update(header); update(payload) }.value.toInt()
            return header + payload + ByteBuffer.allocate(8).putInt(crc).putInt(0x0000AA55).array()
        }

        private fun frame55aaHmac(command: Int, payload: ByteArray): ByteArray {
            val header = ByteBuffer.allocate(16).putInt(0x000055AA).putInt(seq++).putInt(command).putInt(payload.size + 36).array()
            val mac = hmac(sessionKey, header + payload)
            return header + payload + mac + ByteBuffer.allocate(4).putInt(0x0000AA55).array()
        }

        private fun frame6699(command: Int, plain: ByteArray): ByteArray {
            val iv = ByteArray(12).also { random.nextBytes(it) }
            val header = ByteBuffer.allocate(18).putInt(0x00006699).putShort(0).putInt(seq++).putInt(command).putInt(12 + plain.size + 16).array()
            val sealed = gcmSeal(sessionKey, iv, plain, header.copyOfRange(4, 18))
            return header + iv + sealed + ByteBuffer.allocate(4).putInt(0x00009966).array()
        }

        /** One frame: (command, decrypted payload without return code), or null at the end. */
        private fun readFrame(input: DataInputStream): Pair<Int, ByteArray>? {
            val prefix = input.readInt()
            return when (prefix) {
                0x000055AA -> {
                    input.readInt() // seq
                    val command = input.readInt()
                    val length = input.readInt()
                    val rest = ByteArray(length).also { input.readFully(it) }
                    val tail = if (v34) 36 else 8
                    var payload = rest.copyOfRange(0, (length - tail).coerceAtLeast(0))
                    // A 4-byte return code (0, or a small error number) may lead the payload.
                    if (payload.size >= 4 && payload[0] == 0.toByte() && payload[1] == 0.toByte() && payload[2] == 0.toByte()) payload = payload.copyOfRange(4, payload.size)
                    val key = sessionKey
                    val plain = when {
                        payload.isEmpty() -> payload
                        payload.first() == '{'.code.toByte() -> payload
                        v34 -> runCatching { ecbDecrypt(key, payload) }.getOrElse { payload }
                        else -> {
                            val body = if (payload.size > 15 && String(payload, 0, 3) == version.take(3)) payload.copyOfRange(15, payload.size) else payload
                            runCatching { ecbDecrypt(localKey, body) }.getOrElse { body }
                        }
                    }
                    command to plain
                }
                0x00006699 -> {
                    val headerRest = ByteArray(14).also { input.readFully(it) }
                    val command = ByteBuffer.wrap(headerRest, 6, 4).int
                    val length = ByteBuffer.wrap(headerRest, 10, 4).int
                    val body = ByteArray(length + 4).also { input.readFully(it) }
                    val whole = ByteBuffer.allocate(4).putInt(prefix).array() + headerRest + body
                    var plain = gcmOpen(sessionKey, whole)
                    if (plain.size >= 4 && plain[0] == 0.toByte() && plain[1] == 0.toByte() && plain.size != 48) plain = plain.copyOfRange(4, plain.size)
                    command to plain
                }
                else -> throw IOException("Unexpected data from the light")
            }
        }

        private fun readLoop(input: DataInputStream) {
            try {
                while (socket != null) {
                    val (_, plain) = readFrame(input) ?: break
                    val text = String(plain, Charsets.UTF_8)
                    val start = text.indexOf('{')
                    if (start < 0) continue
                    val json = runCatching { JSONObject(text.substring(start)) }.getOrNull() ?: continue
                    val dps = json.optJSONObject("dps") ?: json.optJSONObject("data")?.optJSONObject("dps")
                    if (dps != null) {
                        val merged = lastDps ?: JSONObject()
                        dps.keys().forEach { merged.put(it, dps.get(it)) }
                        lastDps = merged
                    }
                }
            } catch (_: Throwable) {
                // closed
            } finally {
                broken = true
            }
        }
    }

    // ------------------------------------------------------------------ crypto

    private const val CONTROL = 7
    private const val HEART_BEAT = 9
    private const val DP_QUERY = 10
    private const val CONTROL_NEW = 13
    private const val DP_QUERY_NEW = 16
    private const val SESS_KEY_NEG_START = 3
    private const val SESS_KEY_NEG_FINISH = 5
    private const val HEX = "0123456789abcdef"
    private val random = SecureRandom()

    fun ecbEncrypt(key: ByteArray, data: ByteArray, pad: Boolean = true): ByteArray {
        val cipher = Cipher.getInstance(if (pad) "AES/ECB/PKCS5Padding" else "AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(data)
    }

    fun ecbDecrypt(key: ByteArray, data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(data)
    }

    /** AES-GCM: ciphertext followed by the 16-byte tag. */
    fun gcmSeal(key: ByteArray, iv: ByteArray, plain: ByteArray, aad: ByteArray?): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(plain)
    }

    /** Opens a whole 6699 frame (header, IV, ciphertext + tag, suffix). */
    fun gcmOpen(key: ByteArray, frame: ByteArray): ByteArray {
        val length = ByteBuffer.wrap(frame, 14, 4).int
        val iv = frame.copyOfRange(18, 30)
        val sealed = frame.copyOfRange(30, 18 + length)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(frame.copyOfRange(4, 18))
        return cipher.doFinal(sealed)
    }

    fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    @Suppress("unused")
    private fun concat(vararg parts: ByteArray): ByteArray = ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()
}
