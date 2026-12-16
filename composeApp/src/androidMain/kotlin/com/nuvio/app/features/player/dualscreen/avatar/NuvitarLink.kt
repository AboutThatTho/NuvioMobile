package com.nuvio.app.features.player.dualscreen.avatar

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.nuvio.app.features.player.dualscreen.DualScreenBridge
import com.nuvio.app.features.player.dualscreen.ThorLink
import com.nuvio.app.features.thor.ThorStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Watching on the Thor earns Nuvitar XP: the Thor counts the minutes you watch on it (and what you finish), keeps
 * them until it can reach Nuvio TV Thor on the Wi-Fi, then hands them over and gets your Nuvitar, level and
 * unlocks back. A Nuvitar you changed on the Thor while the TV was away goes over the same way.
 */
object NuvitarLink {
    private const val TAG = "NuvitarLink"
    private const val SERVICE_TYPE = "_nuviothor._tcp."
    private const val KEY_MINUTES = "nuvitar_xp_minutes"
    private const val KEY_FINISHED = "nuvitar_xp_finished"
    private const val KEY_BODY = "nuvitar_pending_body"

    private var app: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var playingMs = 0L
    private var lastFinished: String? = null
    @Volatile private var syncing = false

    fun start(context: Context) {
        if (app != null) return
        app = context.applicationContext
        scope.launch {
            while (isActive) {
                delay(1_000)
                sample()
            }
        }
        scope.launch {
            delay(30_000)
            while (isActive) {
                syncNow()
                delay(10 * 60_000L)
            }
        }
    }

    private fun sample() {
        val s = DualScreenBridge.state.value ?: return
        // Playing on the TV through the link: the TV counts it.
        if (ThorLink.isOpen()) return
        if (s.isPlaying) {
            playingMs += 1_000
            if (playingMs >= 60_000) {
                playingMs -= 60_000
                ThorStore.put(KEY_MINUTES, ((ThorStore.get(KEY_MINUTES)?.toIntOrNull() ?: 0) + 1).toString())
            }
        }
        val key = s.videoId ?: s.metaId ?: return
        if (s.durationMs > 120_000 && s.positionMs >= s.durationMs * 0.9 && lastFinished != key) {
            lastFinished = key
            val list = runCatching { JSONArray(ThorStore.get(KEY_FINISHED) ?: "[]") }.getOrDefault(JSONArray())
            list.put(JSONObject().put("key", key).put("episode", s.kind != "movie").put("show", s.metaId ?: ""))
            ThorStore.put(KEY_FINISHED, list.toString())
        }
    }

    /** A Nuvitar saved here while the TV wasn't linked: send it on the next check-in. */
    fun savePending(body: JSONObject) {
        ThorStore.put(KEY_BODY, body.toString())
        main.postDelayed({ syncNow() }, 2_000)
    }

    @Suppress("DEPRECATION")
    fun syncNow() {
        val context = app ?: return
        if (syncing || ThorLink.isOpen()) return
        val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        syncing = true
        var found = false
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                if (found) return
                found = true
                runCatching {
                    manager.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) { found = false }
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            val host = resolved.host ?: return
                            io.execute { exchange(host, resolved.port) }
                        }
                    })
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { syncing = false }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        runCatching { manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { syncing = false; return }
        main.postDelayed({ runCatching { manager.stopServiceDiscovery(listener) }; if (!found) syncing = false }, 10_000)
    }

    private fun exchange(host: java.net.InetAddress, port: Int) {
        try {
            if (!(host.isSiteLocalAddress || host.isLinkLocalAddress)) return
            val minutes = ThorStore.get(KEY_MINUTES)?.toIntOrNull() ?: 0
            val finished = runCatching { JSONArray(ThorStore.get(KEY_FINISHED) ?: "[]") }.getOrDefault(JSONArray())
            val body = ThorStore.get(KEY_BODY)?.let { runCatching { JSONObject(it) }.getOrNull() }
            val batch = UUID.randomUUID().toString()
            val message = JSONObject().put("t", "nuvitarSync").put("batch", batch).put("minutes", minutes).put("finished", finished)
            body?.let { message.put("body", it) }
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 3_000)
                socket.soTimeout = 5_000
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                // Thor Link 2.0: a TV that knows this Thor lets it in quietly with its token (needed for a saved look).
                val tvHello = runCatching { JSONObject(reader.readLine() ?: "{}") }.getOrDefault(JSONObject())
                val token = tvHello.optString("id").ifBlank { null }?.let { com.nuvio.app.features.player.dualscreen.ThorLinkIdentity.token(it) }
                socket.getOutputStream().apply {
                    if (token != null) {
                        val hello = JSONObject().put("t", "hello").put("v", 2).put("quiet", true).put("name", "AYN Thor")
                            .put("id", com.nuvio.app.features.player.dualscreen.ThorLinkIdentity.deviceId()).put("token", token)
                        write((hello.toString() + "\n").toByteArray())
                    }
                    write((message.toString() + "\n").toByteArray())
                    flush()
                }
                var acked = false
                val deadline = System.currentTimeMillis() + 6_000
                while (System.currentTimeMillis() < deadline) {
                    val line = reader.readLine() ?: break
                    val m = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    when (m.optString("t")) {
                        "nuvitarSyncAck" -> if (m.optString("batch") == batch) {
                            acked = true
                            // An older TV always takes the look; a newer one says if it did (it needs to know this Thor).
                            val bodyTaken = m.optBoolean("bodyTaken", true)
                            main.post {
                                // Only what was sent comes off (more may have been watched meanwhile).
                                val now = ThorStore.get(KEY_MINUTES)?.toIntOrNull() ?: 0
                                ThorStore.put(KEY_MINUTES, (now - minutes).coerceAtLeast(0).toString())
                                val left = runCatching { JSONArray(ThorStore.get(KEY_FINISHED) ?: "[]") }.getOrDefault(JSONArray())
                                val rest = JSONArray()
                                for (i in finished.length() until left.length()) rest.put(left.get(i))
                                ThorStore.put(KEY_FINISHED, rest.toString())
                                if (bodyTaken && body != null && ThorStore.get(KEY_BODY) == body.toString()) ThorStore.put(KEY_BODY, "")
                            }
                        }
                        "me" -> {
                            main.post { ThorAvatar.onMe(m) }
                            if (acked) break
                        }
                    }
                }
                Log.i(TAG, if (acked) "Checked in with the TV ($minutes min)" else "TV didn't answer")
            }
        } catch (e: Throwable) {
            Log.d(TAG, "Couldn't reach the TV: ${e.message}")
        } finally {
            syncing = false
        }
    }
}
