package com.nuvio.tv.thor.avatar

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Keeps your Nuvitar, level, badges and Cred Store items the same on every Nuvio TV Thor at home (say the Shield and
 * the Sony): each TV finds the others on the Wi-Fi (the Thor Link's own advertisement) and they swap profiles, keeping
 * the higher numbers and everything either one earned or bought. Runs when the app starts, after changes, and every
 * 15 minutes.
 */
object NuvitarSync {
    private const val TAG = "NuvitarSync"
    private const val SERVICE_TYPE = "_nuviothor._tcp."
    private const val EVERY_MS = 15 * 60_000L

    private var app: Context? = null
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var lastSynced: String? = null
    private var discovering = false
    private val resolving = ArrayDeque<NsdServiceInfo>()
    private var busyResolving = false

    /** This install's id (so a TV doesn't sync with itself). */
    lateinit var selfId: String
        private set

    fun start(context: Context) {
        if (app != null) return
        app = context.applicationContext
        val prefs = context.getSharedPreferences("thor_nuvitar", Context.MODE_PRIVATE)
        selfId = prefs.getString("selfId", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("selfId", it).apply() }
        main.postDelayed(tick, 20_000)
    }

    private val tick = object : Runnable {
        override fun run() {
            syncNow()
            main.postDelayed(this, EVERY_MS)
        }
    }

    private val soon = Runnable { syncNow() }

    /** The profile changed here: tell the other TVs in a little while (unless it's what we just agreed on). */
    fun changed() {
        if (app == null) return
        if (signature() == lastSynced) return
        main.removeCallbacks(soon)
        main.postDelayed(soon, 30_000)
    }

    fun signature(): String = runCatching {
        val j = AvatarStore.fullJson()
        j.remove("face")
        j.put("shows", org.json.JSONArray(AvatarStore.profile.value.shows.sorted().takeLast(500)))
        j.put("partyMates", org.json.JSONArray(AvatarStore.profile.value.partyMates.sorted()))
        j.put("owned", org.json.JSONArray(AvatarStore.profile.value.owned.sorted()))
        j.toString().hashCode().toString()
    }.getOrDefault("")

    /** What we send and answer with: this profile, labelled with the Nuvio profile it belongs to. */
    fun peerMessage(): JSONObject = JSONObject()
        .put("t", "nuvitarPeer")
        .put("from", selfId)
        .put("profile", runCatching { com.nuvio.tv.core.profile.ActiveProfile.id }.getOrDefault(1))
        .put("data", AvatarStore.fullJson())

    /** From another TV (the Thor Link server hands it here); returns our reply. */
    fun onPeer(message: JSONObject): JSONObject? {
        if (message.optString("from") == selfId) return null
        val profile = runCatching { com.nuvio.tv.core.profile.ActiveProfile.id }.getOrDefault(1)
        if (message.optInt("profile", 1) != profile) return null
        message.optJSONObject("data")?.let { AvatarStore.mergeRemote(it) }
        lastSynced = signature()
        return peerMessage()
    }

    @Suppress("DEPRECATION")
    fun syncNow() {
        val context = app ?: return
        if (discovering) return
        val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        discovering = true
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post { resolving.addLast(info); resolveNext(manager) }
            }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) { discovering = false }
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { discovering = false }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) { discovering = false }
        }
        runCatching { manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { discovering = false; return }
        // Look for 12 seconds, then stop.
        main.postDelayed({ runCatching { manager.stopServiceDiscovery(listener) }; discovering = false }, 12_000)
    }

    @Suppress("DEPRECATION")
    private fun resolveNext(manager: NsdManager) {
        if (busyResolving) return
        val info = resolving.removeFirstOrNull() ?: return
        busyResolving = true
        runCatching {
            manager.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    main.post { busyResolving = false; resolveNext(manager) }
                }
                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val sid = resolved.attributes["sid"]?.let { String(it) }
                    val isTv = resolved.attributes["app"]?.let { String(it) } == "nuvio-tv-thor"
                    if (isTv && sid != null && sid != selfId) {
                        val host = resolved.host
                        val port = resolved.port
                        io.execute { exchange(host, port) }
                    }
                    main.post { busyResolving = false; resolveNext(manager) }
                }
            })
        }.onFailure { busyResolving = false }
    }

    private fun exchange(host: java.net.InetAddress, port: Int) {
        if (!(host.isSiteLocalAddress || host.isLinkLocalAddress)) return
        val out = runCatching { java.util.concurrent.FutureTask { peerMessage() }.also { main.post(it) }.get() }.getOrNull() ?: return
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 3_000)
                socket.soTimeout = 5_000
                socket.getOutputStream().apply { write((out.toString() + "\n").toByteArray()); flush() }
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                val deadline = System.currentTimeMillis() + 5_000
                while (System.currentTimeMillis() < deadline) {
                    val line = reader.readLine() ?: break
                    val message = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    if (message.optString("t") == "nuvitarPeer") {
                        main.post {
                            val profile = runCatching { com.nuvio.tv.core.profile.ActiveProfile.id }.getOrDefault(1)
                            if (message.optInt("profile", 1) == profile) message.optJSONObject("data")?.let { AvatarStore.mergeRemote(it) }
                            lastSynced = signature()
                            Log.i(TAG, "In step with another TV")
                        }
                        break
                    }
                }
            }
        }.onFailure { Log.d(TAG, "Couldn't reach another TV: ${it.message}") }
    }
}
