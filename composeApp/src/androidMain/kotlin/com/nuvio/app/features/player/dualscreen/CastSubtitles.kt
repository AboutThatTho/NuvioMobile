package com.nuvio.app.features.player.dualscreen

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Subtitles for the TV. The TV's player only shows subtitles it is handed as WebVTT files it may
 * fetch (with CORS allowed), and add-on subtitles are mostly SRT from hosts that don't allow it.
 * So the Thor serves them itself on the home Wi-Fi: it fetches each file once, turns it into
 * WebVTT (shifted by the chosen sync), and hands the TV a link to its own copy.
 */
internal object CastSubtitles {
    private const val TAG = "NuvioCastSubs"

    private class Entry(val url: String, val delayMs: Int)

    private val entries = ConcurrentHashMap<String, Entry>()
    private val cache = ConcurrentHashMap<String, ByteArray>()
    @Volatile private var server: ServerSocket? = null
    @Volatile var lastServed: String? = null
        private set
    @Volatile var lastError: String? = null
        private set
    private var prefs: SharedPreferences? = null

    data class Style(val scale: Float = 1.15f, val background: Boolean = false, val autoOnMute: Boolean = true)

    private val mutableStyle = MutableStateFlow(Style())
    val style: StateFlow<Style> = mutableStyle.asStateFlow()

    /** Sync for the TV's subtitles, in milliseconds (positive = later). */
    private val mutableDelay = MutableStateFlow(0)
    val delayMs: StateFlow<Int> = mutableDelay.asStateFlow()

    fun initialize(context: Context) {
        val p = context.getSharedPreferences("nuvio_cast_subtitles", Context.MODE_PRIVATE)
        prefs = p
        mutableStyle.value = Style(
            scale = p.getFloat("scale", 1.15f),
            background = p.getBoolean("background", false),
            autoOnMute = p.getBoolean("auto_on_mute", true),
        )
    }

    fun setStyle(style: Style) {
        mutableStyle.value = style
        prefs?.edit()?.putFloat("scale", style.scale)?.putBoolean("background", style.background)?.putBoolean("auto_on_mute", style.autoOnMute)?.apply()
    }

    fun setDelay(ms: Int) { mutableDelay.value = ms.coerceIn(-30_000, 30_000) }

    /** The look the TV draws subtitles with. */
    fun textTrackStyle(): org.json.JSONObject {
        val s = mutableStyle.value
        return org.json.JSONObject()
            .put("fontScale", s.scale.toDouble())
            .put("foregroundColor", "#FFFFFFFF")
            .put("backgroundColor", if (s.background) "#000000B3" else "#00000000")
            .put("edgeType", if (s.background) "NONE" else "OUTLINE")
            .put("edgeColor", "#000000FF")
            .put("fontFamily", "Sans-Serif")
            .put("fontGenericFamily", "SANS_SERIF")
    }

    /** A link on the Thor the TV can fetch [url]'s subtitles from, as WebVTT. Null when not on Wi-Fi. */
    fun publish(url: String): String? {
        val ip = lanAddress() ?: run { lastError = "The Thor has no Wi-Fi address"; return null }
        val port = ensureServer() ?: return null
        val delay = mutableDelay.value
        val token = hash("$url|$delay")
        entries[token] = Entry(url, delay)
        return "http://$ip:$port/s/$token.vtt"
    }

    fun describe(): String = buildString {
        append("Cast subtitles: ")
        append(server?.let { "serving on ${lanAddress() ?: "?"}:${it.localPort}" } ?: "not started")
        append(", ${entries.size} file(s)")
        lastServed?.let { append(", last sent to TV: $it") }
        lastError?.let { append(", last problem: $it") }
    }

    // ---------------------------------------------------------------- server

    @Synchronized
    private fun ensureServer(): Int? {
        server?.takeIf { !it.isClosed }?.let { return it.localPort }
        return try {
            val socket = ServerSocket(0)
            server = socket
            Thread({
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    Thread({ handle(client) }, "NuvioCastSubsClient").apply { isDaemon = true }.start()
                }
            }, "NuvioCastSubs").apply { isDaemon = true }.start()
            Log.i(TAG, "Serving subtitles on port ${socket.localPort}")
            socket.localPort
        } catch (error: Throwable) {
            lastError = "Couldn't start: ${error.javaClass.simpleName}"
            null
        }
    }

    private fun handle(client: Socket) {
        client.use { socket ->
            socket.soTimeout = 15_000
            val input = BufferedInputStream(socket.getInputStream())
            val requestLine = readLine(input) ?: return
            while (true) {
                val header = readLine(input) ?: break
                if (header.isEmpty()) break
            }
            val parts = requestLine.split(' ')
            val method = parts.getOrNull(0).orEmpty()
            val path = parts.getOrNull(1).orEmpty().substringBefore('?')
            val out = socket.getOutputStream()
            val cors = "Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Methods: GET, OPTIONS\r\nAccess-Control-Allow-Headers: *\r\n"
            if (method == "OPTIONS") {
                out.write("HTTP/1.1 204 No Content\r\n${cors}Content-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                return
            }
            val token = path.removePrefix("/s/").removeSuffix(".vtt")
            val entry = entries[token]
            val body = entry?.let { e ->
                cache[token] ?: runCatching { toVtt(fetch(e.url), e.delayMs) }
                    .onFailure { lastError = "Couldn't fetch a subtitle: ${it.javaClass.simpleName}" }
                    .getOrNull()
                    ?.also { cache[token] = it }
            }
            if (body == null) {
                out.write("HTTP/1.1 404 Not Found\r\n${cors}Content-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                return
            }
            lastServed = runCatching { URL(entry.url).host }.getOrNull()
            out.write("HTTP/1.1 200 OK\r\n${cors}Content-Type: text/vtt; charset=utf-8\r\nContent-Length: ${body.size}\r\nCache-Control: max-age=3600\r\nConnection: close\r\n\r\n".toByteArray())
            if (method != "HEAD") out.write(body)
            out.flush()
        }
    }

    private fun readLine(input: InputStream): String? {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (bytes.size() == 0) null else bytes.toString("ISO-8859-1")
            if (b == '\n'.code) return bytes.toString("ISO-8859-1").trimEnd('\r')
            if (bytes.size() > 8192) return null
            bytes.write(b)
        }
    }

    // ---------------------------------------------------------------- files

    private fun fetch(url: String): String {
        var target = url
        repeat(5) {
            val connection = URL(target).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) NuvioThor")
            connection.setRequestProperty("Accept-Encoding", "gzip")
            val code = connection.responseCode
            if (code in 300..399) {
                target = URL(URL(target), connection.getHeaderField("Location") ?: error("redirect")).toString()
                connection.disconnect()
                return@repeat
            }
            if (code !in 200..299) error("HTTP $code")
            val raw = connection.inputStream.use { it.readBytes() }
            val bytes = if (raw.size > 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) GZIPInputStream(raw.inputStream()).use { it.readBytes() } else raw
            return decode(bytes)
        }
        error("too many redirects")
    }

    private fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return String(bytes, Charsets.UTF_16LE).removePrefix("﻿")
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return String(bytes, Charsets.UTF_16BE).removePrefix("﻿")
        val utf8 = String(bytes, Charsets.UTF_8)
        return if (utf8.contains('�')) String(bytes, Charset.forName("windows-1252")) else utf8.removePrefix("﻿")
    }

    private val timing = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})(.*)""")
    private val shortTiming = Regex("""(\d{2}):(\d{2})[.](\d{3})\s*-->\s*(\d{2}):(\d{2})[.](\d{3})(.*)""")

    /** SRT or WebVTT in, WebVTT out, shifted by [delayMs]. */
    internal fun toVtt(text: String, delayMs: Int): ByteArray {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = StringBuilder("WEBVTT\n\n")
        var skippingHeader = lines.firstOrNull()?.trim()?.startsWith("WEBVTT") == true
        for (line in lines) {
            if (skippingHeader) {
                if (line.isBlank()) skippingHeader = false
                continue
            }
            val full = timing.find(line)
            val short = if (full == null) shortTiming.find(line) else null
            when {
                full != null -> {
                    val g = full.groupValues
                    val start = ms(g[1], g[2], g[3], g[4]) + delayMs
                    val end = ms(g[5], g[6], g[7], g[8]) + delayMs
                    if (end <= 0) continue
                    out.append(stamp(start)).append(" --> ").append(stamp(end)).append(cueSettings(g[9])).append('\n')
                }
                short != null -> {
                    val g = short.groupValues
                    val start = ms("0", g[1], g[2], g[3]) + delayMs
                    val end = ms("0", g[4], g[5], g[6]) + delayMs
                    if (end <= 0) continue
                    out.append(stamp(start)).append(" --> ").append(stamp(end)).append(cueSettings(g[7])).append('\n')
                }
                else -> out.append(clean(line)).append('\n')
            }
        }
        return out.toString().toByteArray(Charsets.UTF_8)
    }

    private fun cueSettings(rest: String): String = if (rest.contains(':') && !rest.contains("-->")) " " + rest.trim() else ""

    /** SSA-style tags ({\an8}) and font tags the TV would print literally. */
    private fun clean(line: String): String = line.replace(Regex("""\{\\[^}]*\}"""), "").replace(Regex("""</?font[^>]*>""", RegexOption.IGNORE_CASE), "")

    private fun ms(h: String, m: String, s: String, frac: String): Long =
        h.toLong() * 3_600_000 + m.toLong() * 60_000 + s.toLong() * 1_000 + frac.padEnd(3, '0').take(3).toLong()

    private fun stamp(value: Long): String {
        val t = value.coerceAtLeast(0L)
        return "%02d:%02d:%02d.%03d".format(t / 3_600_000, (t / 60_000) % 60, (t / 1_000) % 60, t % 1_000)
    }

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    /** The Thor's address on the home network (Wi-Fi), not the VPN's. */
    fun lanAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual && !it.name.startsWith("tun") && !it.name.startsWith("ppp") }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else if (it.name.startsWith("eth")) 1 else 2 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()
}
