package com.nuvio.app.core.lights

import android.util.Log
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

private const val TAG = "NuvioLights"

/**
 * WiZ bulbs and lamps, over the home Wi-Fi with no account: each takes small JSON messages on UDP
 * port 38899 (the same ones the WiZ app sends on the local network).
 */
internal object WizLights {
    private const val PORT = 38899

    data class Found(val mac: String, val ip: String, val module: String?)

    /** Asks every WiZ light on the network to answer; takes about [waitMs]. */
    fun discover(waitMs: Long = 2_500L): List<Found> {
        val found = LinkedHashMap<String, Found>()
        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.soTimeout = 300
            val ask = """{"method":"getSystemConfig","params":{}}""".toByteArray()
            val until = System.currentTimeMillis() + waitMs
            var lastAsk = 0L
            val buffer = ByteArray(2048)
            while (System.currentTimeMillis() < until) {
                if (System.currentTimeMillis() - lastAsk > 700) {
                    lastAsk = System.currentTimeMillis()
                    for (target in broadcastAddresses()) {
                        runCatching { socket.send(DatagramPacket(ask, ask.size, target, PORT)) }
                    }
                }
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                val text = String(packet.data, 0, packet.length)
                val result = runCatching { JSONObject(text).optJSONObject("result") }.getOrNull() ?: continue
                val mac = result.optString("mac")
                val ip = packet.address.hostAddress
                if (mac.isBlank() || ip == null) continue
                found[mac] = Found(mac, ip, result.optString("moduleName").ifBlank { null })
            }
        }
        Log.i(TAG, "WiZ: found ${found.size}")
        return found.values.toList()
    }

    /** What the light is doing now (to put it back afterwards), or null. */
    fun state(ip: String): JSONObject? = runCatching {
        DatagramSocket().use { socket ->
            socket.soTimeout = 800
            val ask = """{"method":"getPilot","params":{}}""".toByteArray()
            socket.send(DatagramPacket(ask, ask.size, InetAddress.getByName(ip), PORT))
            val buffer = ByteArray(2048)
            val packet = DatagramPacket(buffer, buffer.size)
            socket.receive(packet)
            JSONObject(String(packet.data, 0, packet.length)).optJSONObject("result")
        }
    }.getOrNull()

    private val sender: DatagramSocket by lazy { DatagramSocket() }

    /** A colour at [level] (0–1). Fire and forget: the next frame follows soon anyway. */
    fun color(ip: String, r: Int, g: Int, b: Int, level: Float) {
        val dimming = (level * 100).toInt().coerceIn(10, 100)
        send(ip, """{"method":"setPilot","params":{"state":true,"r":$r,"g":$g,"b":$b,"dimming":$dimming}}""")
    }

    /** Warm white at [level] (0–1), for cinema dimming. */
    fun warm(ip: String, level: Float) {
        val dimming = (level * 100).toInt().coerceIn(10, 100)
        send(ip, """{"method":"setPilot","params":{"state":true,"temp":2400,"dimming":$dimming}}""")
    }

    fun power(ip: String, on: Boolean) = send(ip, """{"method":"setPilot","params":{"state":$on}}""")

    /** Puts back what [state] (from [state]) described. */
    fun restore(ip: String, state: JSONObject?) {
        if (state == null) return
        val params = JSONObject().put("state", state.optBoolean("state", true))
        for (key in listOf("sceneId", "temp", "r", "g", "b", "c", "w", "dimming", "speed")) {
            if (state.has(key)) params.put(key, state.get(key))
        }
        if (params.optInt("sceneId", 0) == 0) params.remove("sceneId")
        send(ip, JSONObject().put("method", "setPilot").put("params", params).toString())
    }

    private fun send(ip: String, json: String) {
        runCatching {
            val bytes = json.toByteArray()
            sender.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(ip), PORT))
        }.onFailure { Log.d(TAG, "WiZ send failed: ${it.javaClass.simpleName}") }
    }

    internal fun broadcastAddresses(): List<InetAddress> {
        val list = mutableListOf<InetAddress>()
        runCatching {
            java.net.NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses }
                .mapNotNull { it.broadcast }
                .forEach { list += it }
        }
        list += InetAddress.getByName("255.255.255.255")
        return list.distinct()
    }
}
