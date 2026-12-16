package com.nuvio.app.features.player.dualscreen

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import com.nuvio.app.features.player.dualscreen.DualScreenSettings.Feature
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.Executors
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TAG = "NuvioThorCast"
private const val MEDIA_RECEIVER = "CC1AD845" // Google's Default Media Receiver
private const val NS_CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
private const val NS_HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
private const val NS_RECEIVER = "urn:x-cast:com.google.cast.receiver"
private const val NS_MEDIA = "urn:x-cast:com.google.cast.media"

/** A TV (or Chromecast) found on the Wi-Fi. */
internal data class CastTv(
    val id: String,
    val name: String,
    val model: String?,
    val host: String,
    val port: Int,
    /** "cast" for Chromecast / Google Cast TVs, "nuvio" for Nuvio TV Thor (the direct Thor Link). */
    val kind: String = "cast",
)

internal data class CastUi(
    val supported: Boolean = true,
    /** The TV list is open on the bottom screen. */
    val picking: Boolean = false,
    val devices: List<CastTv> = emptyList(),
    val pickIndex: Int = 0,
    val connecting: Boolean = false,
    /** Name of the TV, while connected. */
    val deviceName: String? = null,
    /** The video is on the TV. */
    val casting: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val message: String? = null,
    /** The TV's own volume (0–1) and mute, from its receiver. */
    val volume: Float = -1f,
    val muted: Boolean = false,
    val rate: Float = 1f,
    /** Audio and subtitle tracks the TV's player reports (HLS / DASH streams list them). */
    val tracks: List<CastTrack> = emptyList(),
    val activeTrackIds: List<Int> = emptyList(),
    /** The connection dropped (Thor asleep, Wi-Fi blip): rejoining the TV, which keeps playing. */
    val reconnecting: Boolean = false,
)

internal data class CastTrack(val id: Int, val type: String, val name: String, val language: String?)

/**
 * The Cast protocol (CASTV2), spoken directly: a TLS connection to the TV on port 8009 carrying
 * length-prefixed protobuf messages with JSON payloads. No Google Play services needed.
 */
private class CastChannel(
    private val host: String,
    private val port: Int,
    private val onMessage: (source: String, namespace: String, payload: JSONObject) -> Unit,
    private val onClosed: (Throwable?) -> Unit,
) {
    private var socket: SSLSocket? = null
    private var output: DataOutputStream? = null
    @Volatile private var closed = false

    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    fun open() {
        // Cast devices use self-signed certificates; the connection stays on your own network.
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val context = SSLContext.getInstance("TLS")
        context.init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        val s = context.socketFactory.createSocket() as SSLSocket
        s.connect(InetSocketAddress(host, port), 6_000)
        s.startHandshake()
        socket = s
        output = DataOutputStream(s.outputStream)
        val input = DataInputStream(s.inputStream)
        Thread({
            var error: Throwable? = null
            try {
                while (!closed) {
                    val length = input.readInt()
                    if (length <= 0 || length > 1_000_000) throw IllegalStateException("Bad message length $length")
                    val bytes = ByteArray(length)
                    input.readFully(bytes)
                    decode(bytes)?.let { (source, namespace, payload) ->
                        runCatching { onMessage(source, namespace, JSONObject(payload)) }
                    }
                }
            } catch (t: Throwable) {
                error = t
            }
            if (!closed) {
                closed = true
                runCatching { socket?.close() }
                onClosed(error)
            }
        }, "thor-cast-read").apply { isDaemon = true }.start()
    }

    @Synchronized
    fun send(source: String, destination: String, namespace: String, payload: JSONObject) {
        val out = output ?: return
        val bytes = encode(source, destination, namespace, payload.toString())
        out.writeInt(bytes.size)
        out.write(bytes)
        out.flush()
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { socket?.close() }
    }

    private fun encode(source: String, destination: String, namespace: String, payload: String): ByteArray {
        val b = ByteArrayOutputStream()
        fun varint(value: Int) {
            var v = value
            while (v and 0x7F.inv() != 0) {
                b.write((v and 0x7F) or 0x80)
                v = v ushr 7
            }
            b.write(v)
        }
        fun field(tag: Int, text: String) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            b.write(tag)
            varint(bytes.size)
            b.write(bytes)
        }
        b.write(0x08); varint(0)          // protocol_version = CASTV2_1_0
        field(0x12, source)               // source_id
        field(0x1A, destination)          // destination_id
        field(0x22, namespace)            // namespace
        b.write(0x28); varint(0)          // payload_type = STRING
        field(0x32, payload)              // payload_utf8
        return b.toByteArray()
    }

    private fun decode(bytes: ByteArray): Triple<String, String, String>? {
        var i = 0
        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (i < bytes.size) {
                val b = bytes[i++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
            return result
        }
        var source = ""
        var namespace = ""
        var payload: String? = null
        while (i < bytes.size) {
            val key = varint().toInt()
            val fieldNumber = key ushr 3
            when (key and 7) {
                0 -> varint()
                2 -> {
                    val length = varint().toInt()
                    if (length < 0 || i + length > bytes.size) return null
                    val text = String(bytes, i, length, Charsets.UTF_8)
                    i += length
                    when (fieldNumber) {
                        2 -> source = text
                        4 -> namespace = text
                        6 -> payload = text
                    }
                }
                5 -> i += 4
                1 -> i += 8
                else -> return null
            }
        }
        return payload?.let { Triple(source, namespace, it) }
    }
}

/**
 * Casting from the Thor to a Chromecast, Google TV or Android TV (Nvidia Shield, Sony) on the same
 * Wi-Fi. The TV plays the stream itself; the bottom screen (touch and the Thor's buttons) controls
 * it. Optionally the Thor keeps playing the same video silently, in sync with the TV, so Ambilight,
 * ring effects and 4D Rumble keep working ("Ambilight while casting").
 */
internal object ThorCast {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "thor-cast").apply { isDaemon = true } }
    private val senderId = "sender-thor-" + (1000..9999).random()
    private var appContext: Context? = null

    private val mutableUi = MutableStateFlow(CastUi())
    val ui: StateFlow<CastUi> = mutableUi.asStateFlow()

    // Connection
    @Volatile private var channel: CastChannel? = null
    private var device: CastTv? = null
    private var transportId: String? = null
    private var sessionId: String? = null
    private var mediaSessionId: Int? = null
    private var requestId = 1
    private var loadedUrl: String? = null
    private var loadAfterConnect = false

    // Where the TV is: its last reported position, extrapolated while playing.
    private var tvPositionMs = 0L
    private var tvPositionWallMs = 0L
    private var tvPlaying = false

    fun casting(): Boolean = mutableUi.value.casting && (channel != null || rejoinTv != null || linkTv != null)

    // Rejoining after a dropped connection: the TV keeps playing; the Thor reconnects to it.
    private var rejoinTv: CastTv? = null
    private var rejoinUntil = 0L
    private var rejoinUrl: String? = null
    private var rejoining = false
    /** Stop was chosen on the Thor: carry on playing on the Thor afterwards, or stay paused. */
    private var continueOnThorAfterStop = false
    private var finishedUrl: String? = null

    /** What's on the TV, also after the player on the Thor was closed (to browse while it plays). */
    @Volatile var snapshot: DualScreenPlayerState? = null
        private set

    fun remember(state: DualScreenPlayerState) {
        if (mutableUi.value.casting) snapshot = state
    }

    fun nowPlaying(): DualScreenPlayerState? = DualScreenBridge.state.value ?: snapshot.takeIf { mutableUi.value.casting }

    fun attach(host: AppCompatActivity) {
        appContext = host.applicationContext
        main.removeCallbacks(autoJoin)
        main.postDelayed(autoJoin, 2_500L)
    }

    /**
     * Thor Link 2.0: when the app opens, quietly link to the TV used last. If it's playing, the Thor
     * follows it (remote and stage) without starting anything here; if it's idle, it's one tap to send.
     */
    private var autoJoinTv: CastTv? = null
    private val autoJoin = Runnable {
        if (!DualScreenSettings.isOn(Feature.OnePlayer) || linkTv != null || channel != null) return@Runnable
        val tv = ThorLinkIdentity.lastTv() ?: return@Runnable
        autoJoinTv = tv
        connectLink(tv, quiet = true)
    }

    /** The TV the link is connected to (protocol 2 needs to know which one has the movie). */
    fun linkedTv(): CastTv? = linkTv

    /** A one-line note on the remote and stage. */
    fun note(text: String) = mutableUi.update { it.copy(message = text) }

    private var afterLinkOpen: (() -> Unit)? = null

    /** Moves the link to another Nuvio TV Thor and runs [then] once it's open (moving a movie between TVs). */
    fun switchLinkTo(tv: CastTv, then: () -> Unit) {
        main.removeCallbacks(linkRejoinAttempt)
        main.removeCallbacks(linkRejoinAttemptAgain)
        ThorLink.close(silent = true)
        linkTv = tv
        device = tv
        loadAfterConnect = false
        afterLinkOpen = then
        mutableUi.update { it.copy(deviceName = tv.name, message = "Moving to ${tv.name}…") }
        ThorLink.connect(tv.host, tv.port, linkListener) { error ->
            if (linkTv?.id != tv.id) return@connect
            afterLinkOpen = null
            ThorHandoff.onPlayFailed(tv, null, "couldn't reach it (${error.javaClass.simpleName})")
        }
    }

    fun detach(host: AppCompatActivity) = Unit

    // ---------------------------------------------------------------- finding TVs

    private var nsd: NsdManager? = null
    private var discovering = false
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    private val linkDiscoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) = Unit
        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        override fun onServiceFound(info: NsdServiceInfo) {
            main.post {
                resolveQueue.addLast(info)
                resolveNext()
            }
        }
        override fun onServiceLost(info: NsdServiceInfo) {
            main.post {
                mutableUi.update { ui -> ui.copy(devices = ui.devices.filterNot { it.id == info.serviceName }) }
            }
        }
    }

    private val discoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {
            Log.i(TAG, "Searching the Wi-Fi for TVs")
        }
        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            main.post {
                discovering = false
                mutableUi.update { it.copy(message = "Couldn't search the Wi-Fi for TVs (error $errorCode)") }
            }
        }
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        override fun onServiceFound(info: NsdServiceInfo) {
            main.post {
                resolveQueue.addLast(info)
                resolveNext()
            }
        }
        override fun onServiceLost(info: NsdServiceInfo) {
            main.post {
                mutableUi.update { ui -> ui.copy(devices = ui.devices.filterNot { it.id == info.serviceName }) }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        val manager = nsd ?: return
        if (resolving) return
        val next = resolveQueue.removeFirstOrNull() ?: return
        resolving = true
        manager.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "Couldn't resolve ${info.serviceName} (error $errorCode)")
                main.post {
                    resolving = false
                    resolveNext()
                }
            }

            override fun onServiceResolved(info: NsdServiceInfo) {
                val address = info.host?.hostAddress
                val attributes = info.attributes
                fun text(key: String) = attributes[key]?.let { String(it, Charsets.UTF_8) }?.takeIf { it.isNotBlank() }
                main.post {
                    resolving = false
                    if (address != null) {
                        val nuvio = info.serviceType.contains("nuviothor")
                        val tv = if (nuvio) {
                            CastTv(
                                id = info.serviceName,
                                name = text("fn") ?: info.serviceName.substringAfter("· ", info.serviceName),
                                model = "Nuvio TV Thor · direct link",
                                host = address,
                                port = info.port,
                                kind = "nuvio",
                            )
                        } else {
                            CastTv(
                                id = info.serviceName,
                                name = text("fn") ?: info.serviceName.substringBeforeLast('-'),
                                model = text("md"),
                                host = address,
                                port = info.port.takeIf { it > 0 } ?: 8009,
                            )
                        }
                        Log.i(TAG, "Found ${tv.name} (${tv.model}) at ${tv.host}:${tv.port}")
                        if (autoJoinTv?.id == tv.id && linkTv == null && channel == null) {
                            autoJoinTv = null
                            connectLink(tv, quiet = true)
                        }
                        mutableUi.update { ui ->
                            // Nuvio TV Thor first: it can do everything Chromecast can't.
                            ui.copy(devices = (ui.devices.filterNot { it.id == tv.id } + tv).sortedWith(compareBy({ it.kind != "nuvio" }, { it.name.lowercase() })))
                        }
                    }
                    resolveNext()
                }
            }
        })
    }

    private fun startDiscovery() {
        val context = appContext ?: return
        if (discovering) return
        val manager = nsd ?: (context.getSystemService(Context.NSD_SERVICE) as? NsdManager)?.also { nsd = it } ?: return
        discovering = true
        runCatching { manager.discoverServices("_googlecast._tcp", NsdManager.PROTOCOL_DNS_SD, discoveryListener) }
            .onFailure {
                discovering = false
                mutableUi.update { ui -> ui.copy(message = "Couldn't search the Wi-Fi for TVs") }
            }
        runCatching { manager.discoverServices(ThorLink.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, linkDiscoveryListener) }
    }

    private fun stopDiscovery() {
        if (!discovering) return
        discovering = false
        runCatching { nsd?.stopServiceDiscovery(discoveryListener) }
        runCatching { nsd?.stopServiceDiscovery(linkDiscoveryListener) }
        resolveQueue.clear()
        resolving = false
    }

    // ---------------------------------------------------------------- picker

    /** Opens the TV list on the bottom screen and searches the Wi-Fi. */
    fun showPicker() {
        mutableUi.update { it.copy(picking = true, pickIndex = 0, message = null) }
        startDiscovery()
    }

    fun closePicker() {
        mutableUi.update { it.copy(picking = false) }
        stopDiscovery()
    }

    fun movePick(delta: Int) = mutableUi.update { ui ->
        if (ui.devices.isEmpty()) ui else ui.copy(pickIndex = (ui.pickIndex + delta).coerceIn(0, ui.devices.lastIndex))
    }

    fun choosePick() {
        val ui = mutableUi.value
        ui.devices.getOrNull(ui.pickIndex)?.let { connect(it) }
    }

    /** The cast button: open the TV list, or send this video if a TV is already connected. */
    fun castOrPick() {
        if ((channel != null || isLink()) && !casting()) loadCurrent() else showPicker()
    }

    // ---------------------------------------------------------------- connection

    fun connect(tv: CastTv) {
        if (tv.kind == "nuvio") {
            if (ThorHandoff.machine.state is com.nuvio.thorlink.HandoffState.OnTv && linkTv != null && linkTv?.id != tv.id) {
                closePicker()
                ThorHandoff.moveTo(tv)
                return
            }
            connectLink(tv)
            return
        }
        closePicker()
        disconnect(silent = true)
        device = tv
        loadAfterConnect = DualScreenBridge.state.value != null
        mutableUi.update { it.copy(connecting = true, deviceName = tv.name, message = null) }
        io.execute {
            try {
                val newChannel = CastChannel(tv.host, tv.port, ::onMessage) { error -> main.post { onClosed(error) } }
                newChannel.open()
                channel = newChannel
                Log.i(TAG, "Connected to ${tv.name} (${tv.host}:${tv.port}), launching the media receiver")
                send("receiver-0", NS_CONNECTION, connectMessage())
                send("receiver-0", NS_RECEIVER, request("LAUNCH").put("appId", MEDIA_RECEIVER))
                main.post {
                    main.removeCallbacks(heartbeat)
                    main.postDelayed(heartbeat, 5_000)
                    // The TV should answer within seconds; if it never does, say so instead of spinning.
                    main.removeCallbacks(connectWatchdog)
                    main.postDelayed(connectWatchdog, 15_000)
                }
            } catch (error: Throwable) {
                Log.w(TAG, "Connect failed", error)
                main.post {
                    channel = null
                    mutableUi.update {
                        it.copy(connecting = false, deviceName = null, message = "Couldn't connect to ${tv.name} (${error.javaClass.simpleName})")
                    }
                }
            }
        }
    }

    private fun request(type: String): JSONObject = JSONObject().put("type", type).put("requestId", requestId++)

    private fun connectMessage(): JSONObject = JSONObject()
        .put("type", "CONNECT")
        .put("origin", JSONObject())
        .put("userAgent", "NuvioThor")
        .put("senderInfo", JSONObject().put("sdkType", 2).put("version", "15.605.1.3").put("platform", 4).put("connectionType", 1))

    private val connectWatchdog = Runnable {
        if (mutableUi.value.connecting && linkTv != null) {
            val name = linkTv?.name ?: "The TV"
            endLink(null, quiet = true)
            mutableUi.update { it.copy(connecting = false, deviceName = null, message = "$name didn't answer. Open Nuvio TV Thor on it once, check it's on the same Wi-Fi, then try again.") }
        } else if (mutableUi.value.connecting) {
            Log.w(TAG, "No answer from ${device?.name} after LAUNCH")
            val name = device?.name ?: "The TV"
            disconnect(silent = true)
            mutableUi.update { it.copy(connecting = false, deviceName = null, message = "$name didn't answer. Check it's on and on the same Wi-Fi, then try again.") }
        }
    }

    private fun send(destination: String, namespace: String, payload: JSONObject) {
        val c = channel ?: return
        io.execute {
            runCatching { c.send(senderId, destination, namespace, payload) }
                .onFailure { Log.w(TAG, "Send failed", it) }
        }
    }

    private val heartbeat = object : Runnable {
        override fun run() {
            if (channel == null) return
            send("receiver-0", NS_HEARTBEAT, JSONObject().put("type", "PING"))
            transportId?.let { send(it, NS_MEDIA, request("GET_STATUS")) }
            main.postDelayed(this, 5_000)
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!casting()) return
            mutableUi.update { it.copy(positionMs = currentTvPositionMs()) }
            main.postDelayed(this, 500)
        }
    }

    /** Messages arrive on the reading thread. */
    private fun onMessage(source: String, namespace: String, payload: JSONObject) {
        val type = payload.optString("type")
        if (namespace == NS_HEARTBEAT && type == "PING") {
            send(source, NS_HEARTBEAT, JSONObject().put("type", "PONG"))
            return
        }
        main.post {
            when {
                namespace == NS_RECEIVER && type == "RECEIVER_STATUS" -> onReceiverStatus(payload)
                namespace == NS_RECEIVER && type == "LAUNCH_ERROR" -> {
                    Log.w(TAG, "Launch refused: $payload")
                    val name = mutableUi.value.deviceName ?: "The TV"
                    main.removeCallbacks(connectWatchdog)
                    disconnect(silent = true)
                    mutableUi.update { it.copy(connecting = false, message = "$name refused to open its cast player (${payload.optString("reason", "unknown reason")}).") }
                }
                namespace == NS_CONNECTION && type == "CLOSE" -> onClosed(null)
                namespace == NS_MEDIA && type == "MEDIA_STATUS" -> onMediaStatus(payload)
                namespace == NS_MEDIA && (type == "LOAD_FAILED" || type == "LOAD_CANCELLED" || type == "INVALID_REQUEST" || type == "ERROR") -> {
                    Log.w(TAG, "TV refused the video: $payload")
                    loadedUrl = null
                    val wasCasting = mutableUi.value.casting
                    mutableUi.update {
                        it.copy(casting = false, buffering = false, message = "${it.deviceName ?: "The TV"} couldn't play this source. Try another source (MP4 / H.264 works best).")
                    }
                    if (wasCasting) CastMirror.onCastEnded(tvPositionMs, true)
                }
            }
        }
    }

    private fun onReceiverStatus(payload: JSONObject) {
        payload.optJSONObject("status")?.optJSONObject("volume")?.let { volume ->
            mutableUi.update {
                it.copy(
                    volume = volume.optDouble("level", it.volume.toDouble()).toFloat(),
                    muted = volume.optBoolean("muted", it.muted),
                )
            }
        }
        val apps = payload.optJSONObject("status")?.optJSONArray("applications") ?: JSONArray()
        var app: JSONObject? = null
        for (i in 0 until apps.length()) {
            val candidate = apps.optJSONObject(i) ?: continue
            if (candidate.optString("appId") == MEDIA_RECEIVER) app = candidate
        }
        if (app == null) {
            if (rejoining) {
                endRejoin("The TV's player was closed while the Thor was away")
                return
            }
            // Our player closed on the TV (or someone else started casting).
            if (transportId != null) onClosed(null)
            return
        }
        val transport = app.optString("transportId")
        sessionId = app.optString("sessionId")
        if (transport.isNotEmpty() && transport != transportId) {
            transportId = transport
            Log.i(TAG, "Media receiver running (transport $transport)")
            send(transport, NS_CONNECTION, connectMessage())
            main.removeCallbacks(connectWatchdog)
            mutableUi.update { it.copy(connecting = false) }
            if (rejoining) {
                rejoined()
                return
            }
            if (loadAfterConnect) {
                loadAfterConnect = false
                loadCurrent()
            }
        }
    }

    private fun onMediaStatus(payload: JSONObject) {
        val status = payload.optJSONArray("status")?.optJSONObject(0) ?: return
        mediaSessionId = status.optInt("mediaSessionId").takeIf { it > 0 } ?: mediaSessionId
        val state = status.optString("playerState")
        val idleReason = status.optString("idleReason")
        if (status.has("currentTime")) {
            tvPositionMs = (status.optDouble("currentTime", 0.0) * 1000).toLong()
            tvPositionWallMs = SystemClock.elapsedRealtime()
        }
        tvPlaying = state == "PLAYING"
        if (state == "IDLE" && idleReason == "FINISHED" && loadedUrl != null && finishedUrl != loadedUrl) {
            finishedUrl = loadedUrl
            Log.i(TAG, "The TV finished the video")
            CastMirror.onTvFinished()
        }
        val duration = status.optJSONObject("media")?.optDouble("duration", 0.0)?.let { (it * 1000).toLong() } ?: 0L
        if (state == "IDLE" && idleReason == "ERROR") {
            Log.w(TAG, "TV stopped with an error: $status")
            loadedUrl = null
            mutableUi.update {
                it.copy(casting = false, buffering = false, message = "${it.deviceName ?: "The TV"} couldn't play this source. Try another source (MP4 / H.264 works best).")
            }
            CastMirror.onCastEnded(tvPositionMs, false)
            return
        }
        val trackList = status.optJSONObject("media")?.optJSONArray("tracks")?.let { array ->
            (0 until array.length()).mapNotNull { i ->
                val track = array.optJSONObject(i) ?: return@mapNotNull null
                val type = track.optString("type")
                if (type != "AUDIO" && type != "TEXT") return@mapNotNull null
                val language = track.optString("language").takeIf { it.isNotBlank() }
                CastTrack(
                    id = track.optInt("trackId"),
                    type = type,
                    name = track.optString("name").ifBlank { language?.uppercase() ?: "Track ${track.optInt("trackId")}" },
                    language = language,
                )
            }
        }
        val active = status.optJSONArray("activeTrackIds")?.let { array -> (0 until array.length()).map { array.optInt(it) } }
        val rate = status.optDouble("playbackRate", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
        status.optJSONObject("volume")?.let { volume ->
            mutableUi.update { it.copy(volume = volume.optDouble("level", it.volume.toDouble()).toFloat(), muted = volume.optBoolean("muted", it.muted)) }
        }
        mutableUi.update {
            it.copy(
                positionMs = currentTvPositionMs(),
                durationMs = duration.takeIf { d -> d > 0 } ?: it.durationMs,
                playing = tvPlaying,
                buffering = state == "BUFFERING" || state == "LOADING",
                tracks = trackList ?: it.tracks,
                activeTrackIds = active ?: it.activeTrackIds,
                rate = rate ?: it.rate,
            )
        }
    }

    private fun onClosed(error: Throwable?) {
        if (channel == null && device == null) return
        if (error != null) Log.w(TAG, "Connection closed", error) else Log.i(TAG, "Connection closed")
        main.removeCallbacks(connectWatchdog)
        val ui = mutableUi.value
        val wasCasting = ui.casting
        val lastPosition = currentTvPositionMs()
        // A dropped connection while casting: the TV is most likely still playing. Rejoin it.
        val tv = device ?: rejoinTv
        if (error != null && wasCasting && tv != null) {
            val closingChannel = channel
            io.execute { closingChannel?.close() }
            channel = null
            transportId = null
            mediaSessionId = null
            main.removeCallbacks(heartbeat)
            if (rejoinTv == null) {
                rejoinTv = tv
                rejoinUntil = SystemClock.elapsedRealtime() + 90_000L
                rejoinUrl = loadedUrl
                Log.i(TAG, "Rejoining ${tv.name}")
            }
            rejoining = false
            mutableUi.update { it.copy(reconnecting = true, message = "Reconnecting to ${tv.name}…") }
            main.removeCallbacks(rejoinAttempt)
            main.postDelayed(rejoinAttempt, 2_000L)
            return
        }
        // Closed after anything already queued (like the STOP below) has gone out.
        val closing = channel
        io.execute { closing?.close() }
        channel = null
        device = null
        transportId = null
        sessionId = null
        mediaSessionId = null
        loadedUrl = null
        main.removeCallbacks(heartbeat)
        main.removeCallbacks(ticker)
        mutableUi.value = CastUi(
            devices = ui.devices,
            message = if (error != null && wasCasting) "Lost the connection to ${ui.deviceName ?: "the TV"}. Your place is saved at ${formatPosition(lastPosition)}." else null,
        )
        rejoinTv = null
        // Only carry on on the Thor when that was chosen; otherwise stay paused at the TV's place.
        if (wasCasting) CastMirror.onCastEnded(lastPosition, continueOnThorAfterStop && tvPlaying)
        continueOnThorAfterStop = false
        snapshot = null
    }

    private fun formatPosition(ms: Long): String {
        val total = ms / 1000
        return if (total >= 3600) "%d:%02d:%02d".format(total / 3600, total % 3600 / 60, total % 60) else "%d:%02d".format(total / 60, total % 60)
    }

    private val rejoinAttempt = Runnable { attemptRejoin() }

    private fun attemptRejoin() {
        val tv = rejoinTv ?: return
        if (SystemClock.elapsedRealtime() > rejoinUntil) {
            endRejoin("Couldn't reach ${tv.name} again")
            return
        }
        io.execute {
            try {
                val newChannel = CastChannel(tv.host, tv.port, ::onMessage) { error -> main.post { onClosed(error) } }
                newChannel.open()
                main.post {
                    if (rejoinTv == null) {
                        io.execute { newChannel.close() }
                        return@post
                    }
                    channel = newChannel
                    device = tv
                    rejoining = true
                    send("receiver-0", NS_CONNECTION, connectMessage())
                    send("receiver-0", NS_RECEIVER, request("GET_STATUS"))
                    main.removeCallbacks(heartbeat)
                    main.postDelayed(heartbeat, 5_000)
                }
            } catch (error: Throwable) {
                Log.i(TAG, "Rejoin attempt failed (${error.javaClass.simpleName})")
                main.post { main.postDelayed(rejoinAttempt, 3_000L) }
            }
        }
    }

    /** Rejoined: the TV's player is still there, so control picks up where it is. */
    private fun rejoined() {
        val tv = rejoinTv ?: return
        Log.i(TAG, "Rejoined ${tv.name}")
        rejoining = false
        rejoinTv = null
        loadedUrl = rejoinUrl
        mutableUi.update { it.copy(reconnecting = false, connecting = false, deviceName = tv.name, message = null) }
        transportId?.let { send(it, NS_MEDIA, request("GET_STATUS")) }
        main.removeCallbacks(ticker)
        main.post(ticker)
    }

    /** Gave up rejoining (or the TV's player was closed meanwhile): end, keeping the place. */
    private fun endRejoin(reason: String) {
        val tv = rejoinTv
        main.removeCallbacks(rejoinAttempt)
        val position = currentTvPositionMs()
        val closingChannel = channel
        io.execute { closingChannel?.close() }
        channel = null
        device = null
        transportId = null
        sessionId = null
        mediaSessionId = null
        loadedUrl = null
        rejoinTv = null
        rejoining = false
        main.removeCallbacks(heartbeat)
        main.removeCallbacks(ticker)
        Log.i(TAG, "Rejoin ended: $reason")
        mutableUi.value = CastUi(
            devices = mutableUi.value.devices,
            message = "$reason. Your place is saved at ${formatPosition(position)}." + if (tv != null) "" else "",
        )
        CastMirror.onCastEnded(position, continueOnThorAfterStop)
        continueOnThorAfterStop = false
        snapshot = null
    }

    private fun disconnect(silent: Boolean) {
        if (linkTv != null) {
            endLink(null, quiet = silent)
            return
        }
        if (channel == null) return
        sessionId?.let { send("receiver-0", NS_RECEIVER, request("STOP").put("sessionId", it)) }
        if (silent) {
            val closing = channel
            io.execute { closing?.close() }
            channel = null
            device = null
            transportId = null
        }
        onClosed(null)
    }

    fun stopCasting(continueOnThor: Boolean = false) {
        if (linkTv != null && ThorHandoff.machine.state !is com.nuvio.thorlink.HandoffState.Local) {
            val detached = ThorHandoff.machine.state is com.nuvio.thorlink.HandoffState.Detached
            if (continueOnThor) ThorHandoff.takeBack(currentTvPositionMs(), tvPlaying) else ThorHandoff.stop()
            // Out of touch with the TV: nothing will come back from it, so tidy up now.
            if (detached) endLink(null, quiet = true)
            return
        }
        if (linkTv != null) {
            // The TV closes its player; the link stays up so the next cast is instant.
            val position = currentTvPositionMs()
            val wasPlaying = tvPlaying
            ThorLink.command("stop")
            linkSessionEnded(position, continueOnThor && wasPlaying)
            return
        }
        continueOnThorAfterStop = continueOnThor
        if (rejoinTv != null && channel == null) {
            endRejoin("Stopped")
            return
        }
        disconnect(silent = false)
    }

    // ---------------------------------------------------------------- loading

    /** Subtitle tracks handed to the TV with the video: the TV's track id → the subtitle's key on the Thor. */
    @Volatile var castSubtitleKeys: Map<Int, String> = emptyMap()
        private set

    fun loadCurrent(stateOverride: DualScreenPlayerState? = null, startOverrideMs: Long? = null) {
        if (linkTv != null) {
            if (ThorLink.isOpen()) linkLoad(stateOverride, startOverrideMs) else showPicker()
            return
        }
        val transport = transportId
        if (channel == null || transport == null) {
            showPicker()
            return
        }
        val state = stateOverride ?: DualScreenBridge.state.value ?: return
        val url = state.castUrl
        if (url.isNullOrBlank()) {
            mutableUi.update { it.copy(message = "This video can't be cast") }
            return
        }
        val host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
        if (host == "localhost" || host.startsWith("127.") || host == "::1" || url.startsWith("file:") || url.startsWith("content:")) {
            mutableUi.update {
                it.copy(message = "This source streams from the Thor itself (torrent or download), so the TV can't reach it. Pick a direct / debrid source to cast.")
            }
            return
        }
        val live = state.liveChannelKey != null
        val metadata = JSONObject()
            .put("metadataType", if (state.episodeLabel != null) 2 else 1)
            .put("title", state.title)
        state.episodeLabel?.let { metadata.put("subtitle", it) }
        state.artworkUrl?.let { metadata.put("images", JSONArray().put(JSONObject().put("url", it))) }
        val media = JSONObject()
            .put("contentId", url)
            .put("contentUrl", url)
            .put("streamType", if (live) "LIVE" else "BUFFERED")
            .put("contentType", contentTypeFor(url))
            .put("metadata", metadata)
        if (!live && state.durationMs > 0) media.put("duration", state.durationMs / 1000.0)
        val startAt = if (live) 0L else (startOverrideMs ?: state.positionMs).coerceAtLeast(0L)
        // Add-on subtitles go along as WebVTT the Thor serves on the Wi-Fi, so the TV can show them.
        val subtitleTracks = JSONArray()
        val keys = LinkedHashMap<Int, String>()
        var active: Int? = null
        state.subtitleTracks.filter { it.url != null }.take(20).forEachIndexed { index, track ->
            val link = CastSubtitles.publish(track.url!!) ?: return@forEachIndexed
            val id = 100 + index
            keys[id] = track.key
            if (track.selected) active = id
            subtitleTracks.put(
                JSONObject()
                    .put("trackId", id)
                    .put("type", "TEXT")
                    .put("subtype", "SUBTITLES")
                    .put("trackContentId", link)
                    .put("trackContentType", "text/vtt")
                    .put("name", listOfNotNull(track.label, track.detail?.substringBefore(" · ")?.takeIf { it != track.label }).joinToString(" · "))
                    .apply { track.language?.let { put("language", it) } },
            )
        }
        castSubtitleKeys = keys
        if (subtitleTracks.length() > 0) {
            media.put("tracks", subtitleTracks)
            media.put("textTrackStyle", CastSubtitles.textTrackStyle())
        }
        val load = request("LOAD")
            .put("sessionId", sessionId)
            .put("media", media)
            .put("autoplay", true)
            .put("currentTime", startAt / 1000.0)
        active?.let { load.put("activeTrackIds", JSONArray().put(it)) }
        val warning = when {
            state.castSeparateAudio -> "This source has separate audio, so the TV may play it silent."
            state.castNeedsHeaders -> "This source needs extra sign-in details the TV can't send; if it doesn't start, try another source."
            else -> null
        }
        Log.i(TAG, "LOAD ${contentTypeFor(url)} at ${startAt}ms on ${device?.name}: ${url.take(80)}")
        loadedUrl = url
        tvPositionMs = startAt
        tvPositionWallMs = SystemClock.elapsedRealtime()
        tvPlaying = false
        mutableUi.update { it.copy(casting = true, positionMs = startAt, durationMs = state.durationMs, buffering = true, playing = false, message = warning) }
        send(transport, NS_MEDIA, load)
        CastMirror.onCastStarted(state)
        main.removeCallbacks(ticker)
        main.post(ticker)
    }

    private fun contentTypeFor(url: String): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".m3u8") || path.contains("/hls") -> "application/x-mpegURL"
            path.endsWith(".mpd") -> "application/dash+xml"
            path.endsWith(".mkv") -> "video/x-matroska"
            path.endsWith(".webm") -> "video/webm"
            path.endsWith(".ts") -> "video/mp2t"
            else -> "video/mp4"
        }
    }

    /** The video on the Thor changed (next episode, other source) while casting: follow on the TV. */
    fun currentUrlChanged(url: String?) {
        if (casting() && url != null && url != loadedUrl) loadCurrent()
    }

    // ---------------------------------------------------------------- control

    private fun mediaCommand(type: String, extra: JSONObject.() -> Unit = {}) {
        if (linkTv != null) {
            val args = JSONObject().apply(extra)
            when (type) {
                "PAUSE" -> ThorLink.command("pause")
                "PLAY" -> ThorLink.command("play")
                "SEEK" -> ThorLink.command("seekTo") { put("ms", (args.optDouble("currentTime") * 1000).toLong()) }
                "SET_PLAYBACK_RATE" -> ThorLink.command("speed") { put("rate", args.optDouble("playbackRate", 1.0)) }
                "EDIT_TRACKS_INFO" -> args.optJSONObject("textTrackStyle")?.let { style ->
                    ThorLink.command("subtitleSize") { put("size", (style.optDouble("fontScale", 1.2) * 100).roundToInt()) }
                }
            }
            return
        }
        val transport = transportId ?: return
        val session = mediaSessionId ?: return
        send(transport, NS_MEDIA, request(type).put("mediaSessionId", session).apply(extra))
    }

    fun togglePlayback() {
        if (tvPlaying) {
            tvPositionMs = currentTvPositionMs()
            tvPositionWallMs = SystemClock.elapsedRealtime()
            tvPlaying = false
            mediaCommand("PAUSE")
        } else {
            tvPositionWallMs = SystemClock.elapsedRealtime()
            tvPlaying = true
            mediaCommand("PLAY")
        }
        mutableUi.update { it.copy(playing = tvPlaying) }
    }

    fun seekTo(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        mediaCommand("SEEK") { put("currentTime", target / 1000.0) }
        tvPositionMs = target
        tvPositionWallMs = SystemClock.elapsedRealtime()
        mutableUi.update { it.copy(positionMs = target) }
        CastMirror.onTvSeek(target)
    }

    fun seekBy(offsetMs: Long) = seekTo(currentTvPositionMs() + offsetMs)

    /** The TV's own volume, 0–1. */
    fun setVolume(level: Float) {
        val target = level.coerceIn(0f, 1f)
        if (linkTv != null) {
            if (!linkVolumeFixed) {
                ThorLink.command("volume") { put("level", target.toDouble()) }
            } else {
                // The Shield passes volume to the TV in steps (HDMI-CEC): send the difference.
                val steps = ((target - linkVolumeSent) * 20).roundToInt()
                if (steps != 0) {
                    linkVolumeSent += steps / 20f
                    ThorLink.command("volume") { put("steps", steps) }
                }
            }
            mutableUi.update { it.copy(volume = target, muted = false) }
            return
        }
        mutableUi.update { it.copy(volume = target, muted = false) }
        send("receiver-0", NS_RECEIVER, request("SET_VOLUME").put("volume", JSONObject().put("level", target.toDouble())))
    }

    fun nudgeVolume(delta: Float) {
        val current = mutableUi.value.volume.takeIf { it >= 0f } ?: 0.5f
        setVolume(current + delta)
    }

    fun toggleMute() {
        val muted = !mutableUi.value.muted
        mutableUi.update { it.copy(muted = muted) }
        if (linkTv != null) ThorLink.command("volume") { put("mute", muted) }
        else send("receiver-0", NS_RECEIVER, request("SET_VOLUME").put("volume", JSONObject().put("muted", muted)))
        // Muted: show subtitles so nothing is missed (and take them away again on unmute).
        if (CastSubtitles.style.value.autoOnMute) {
            if (muted && activeSubtitleId() == null) {
                preferredSubtitleId()?.let { selectTrack("TEXT", it); subtitlesForMute = true }
            } else if (!muted && subtitlesForMute) {
                selectTrack("TEXT", null)
                subtitlesForMute = false
            }
        }
    }

    private var subtitlesForMute = false
    private var replayToken = 0

    fun activeSubtitleId(): Int? {
        val ui = mutableUi.value
        return ui.activeTrackIds.firstOrNull { id -> ui.tracks.firstOrNull { it.id == id }?.type == "TEXT" }
    }

    /** The subtitle to turn on by itself: the one picked on the Thor, else English, else the first. */
    fun preferredSubtitleId(): Int? {
        val text = mutableUi.value.tracks.filter { it.type == "TEXT" }
        if (text.isEmpty()) return null
        val picked = nowPlaying()?.subtitleTracks?.firstOrNull { it.selected }?.key
        castSubtitleKeys.entries.firstOrNull { it.value == picked }?.key?.let { id -> if (text.any { it.id == id }) return id }
        return (text.firstOrNull { it.language?.startsWith("en", true) == true || it.name.contains("English", true) } ?: text.first()).id
    }

    /** "What did they say?": back 10 seconds with subtitles on, then off again if they were off. */
    fun replayWithSubtitles() {
        seekBy(-10_000L)
        if (activeSubtitleId() != null) return
        val id = preferredSubtitleId() ?: run {
            mutableUi.update { it.copy(message = "Went back 10 s. No subtitles on the TV for this source yet: open Subtitles to add them.") }
            return
        }
        selectTrack("TEXT", id)
        val token = ++replayToken
        main.postDelayed({ if (token == replayToken && activeSubtitleId() == id) selectTrack("TEXT", null) }, 16_000L)
    }

    /** New subtitle look on the TV. */
    fun applySubtitleStyle() {
        mediaCommand("EDIT_TRACKS_INFO") {
            put("activeTrackIds", JSONArray(mutableUi.value.activeTrackIds))
            put("textTrackStyle", CastSubtitles.textTrackStyle())
        }
    }

    /** Loads the video again where the TV is, so new subtitles or a new subtitle sync reach it. */
    fun reloadOnTv() {
        if (linkTv != null) return // Nuvio TV Thor already has every subtitle and syncs live
        val state = nowPlaying() ?: return
        loadCurrent(state, currentTvPositionMs())
    }

    /** Playback speed on the TV (the Thor's muted copy follows by itself). */
    fun setRate(rate: Float) {
        mutableUi.update { it.copy(rate = rate) }
        mediaCommand("SET_PLAYBACK_RATE") { put("playbackRate", rate.toDouble()) }
    }

    /** Turns on one audio or subtitle track the TV reported (null subtitle = subtitles off). */
    fun selectTrack(type: String, id: Int?) {
        val ui = mutableUi.value
        val keep = ui.activeTrackIds.filter { active -> ui.tracks.firstOrNull { it.id == active }?.type != type }
        val ids = if (id == null) keep else keep + id
        mutableUi.update { it.copy(activeTrackIds = ids) }
        if (linkTv != null) {
            when {
                type == "AUDIO" && id != null -> ThorLink.command("audio") { put("index", id - LINK_AUDIO) }
                type == "TEXT" && id == null -> ThorLink.command("subtitleOff")
                type == "TEXT" && id != null && id >= LINK_ADDON_SUB -> linkAddonSubIds.getOrNull(id - LINK_ADDON_SUB)?.let { subId ->
                    ThorLink.command("addonSubtitle") { put("id", subId) }
                }
                type == "TEXT" && id != null -> ThorLink.command("subtitle") { put("index", id - LINK_SUB) }
            }
            return
        }
        mediaCommand("EDIT_TRACKS_INFO") { put("activeTrackIds", JSONArray(ids)) }
    }

    fun currentTvPositionMs(): Long =
        if (tvPlaying) tvPositionMs + (SystemClock.elapsedRealtime() - tvPositionWallMs) else tvPositionMs

    fun tvPlaying(): Boolean = tvPlaying

    /** The remote's actions while casting: playback goes to the TV, the rest stays on the Thor. */
    fun actionsFor(local: DualScreenPlayerActions?): DualScreenPlayerActions? {
        if (linkTv != null && casting()) return linkActions(local)
        if (local == null || !casting()) return local
        return object : DualScreenPlayerActions by local {
            override fun togglePlayback() = ThorCast.togglePlayback()
            override fun seekBy(offsetMs: Long) = ThorCast.seekBy(offsetMs)
            override fun seekTo(positionMs: Long) = ThorCast.seekTo(positionMs)
            override fun exitPlayer() {
                stopCasting()
                local.exitPlayer()
            }
        }
    }

    /** The player state as the remote should show it: the TV's position and play state. */
    fun overlay(state: DualScreenPlayerState): DualScreenPlayerState {
        val ui = mutableUi.value
        if (!ui.casting) return state
        return state.copy(
            positionMs = ui.positionMs,
            durationMs = ui.durationMs.takeIf { it > 0 } ?: state.durationMs,
            isPlaying = ui.playing,
            isLoading = ui.buffering,
        )
    }

    fun clearMessage() = mutableUi.update { it.copy(message = null) }

    // ---------------------------------------------------------------- the Thor Link (Nuvio TV Thor)

    private const val LINK_AUDIO = 1000
    private const val LINK_SUB = 2000
    private const val LINK_ADDON_SUB = 3000

    private var linkTv: CastTv? = null
    private var linkVolumeFixed = true
    private var linkVolumeSent = 0.5f
    private var linkAddonSubIds: List<String> = emptyList()
    private var linkRejoinUntil = 0L
    private var linkVideoId: String? = null

    /** Connected to Nuvio TV Thor (the direct link), not a Chromecast. */
    fun isLink(): Boolean = linkTv != null && ThorLink.isOpen()

    /** The TV shows the same episode as [state] (so the Thor's paused copy may follow it). */
    fun linkShows(state: DualScreenPlayerState): Boolean {
        val tvVideo = linkVideoId ?: return true
        return state.videoId == null || state.videoId == tvVideo
    }

    private fun connectLink(tv: CastTv, quiet: Boolean = false) {
        if (!quiet) closePicker()
        if (channel != null) disconnect(silent = true)
        if (linkTv != null && linkTv?.id != tv.id) endLink(null, quiet = true)
        linkTv = tv
        device = tv
        ThorHandoff.know(tv)
        loadAfterConnect = !quiet && nowPlaying() != null
        if (!quiet) mutableUi.update { it.copy(connecting = true, deviceName = tv.name, message = null) }
        ThorLink.connect(tv.host, tv.port, linkListener) { error ->
            if (linkTv?.id != tv.id) return@connect
            if (mutableUi.value.reconnecting) return@connect // keep trying (rejoin)
            linkTv = null
            device = null
            if (quiet) {
                // The TV may have a new address: look for it on the Wi-Fi for a little while.
                if (autoJoinTv?.id == tv.id) {
                    startDiscovery()
                    main.postDelayed({ if (autoJoinTv?.id == tv.id) { autoJoinTv = null; if (!mutableUi.value.picking) stopDiscovery() } }, 15_000L)
                }
                return@connect
            }
            mutableUi.update {
                it.copy(connecting = false, deviceName = null, message = "Couldn't reach ${tv.name} (${error.javaClass.simpleName}). Open Nuvio TV Thor on it once and check it's on the same Wi-Fi.")
            }
        }
        main.removeCallbacks(connectWatchdog)
        if (!quiet) main.postDelayed(connectWatchdog, 15_000)
    }

    private val linkListener = object : ThorLink.Listener {
        override fun onLinkOpen(device: String, protocol: Int) {
            main.removeCallbacks(connectWatchdog)
            main.removeCallbacks(linkRejoinAttempt)
            main.removeCallbacks(pairTimeout)
            linkTv?.let { ThorLinkIdentity.rememberTv(it) }
            autoJoinTv = null
            val wasRejoining = mutableUi.value.reconnecting
            mutableUi.update { it.copy(connecting = false, reconnecting = false, deviceName = linkTv?.name ?: device, message = null) }
            afterLinkOpen?.let { then ->
                afterLinkOpen = null
                then()
                return
            }
            if (!wasRejoining && loadAfterConnect) {
                loadAfterConnect = false
                loadCurrent()
            }
        }

        override fun onPairWait(code: String) {
            main.removeCallbacks(connectWatchdog)
            main.removeCallbacks(pairTimeout)
            main.postDelayed(pairTimeout, 95_000L)
            val name = linkTv?.name ?: "the TV"
            mutableUi.update { it.copy(connecting = true, deviceName = linkTv?.name, message = "Press Allow on $name. It shows the code $code.") }
        }

        override fun onPaired() {
            main.removeCallbacks(pairTimeout)
            note("${linkTv?.name ?: "The TV"} will let this Thor in from now on")
        }

        override fun onPairDenied() {
            main.removeCallbacks(pairTimeout)
            val name = linkTv?.name ?: "The TV"
            endLink(null, quiet = true)
            mutableUi.update { it.copy(connecting = false, deviceName = null, message = "$name said no. You can allow this Thor under Thor Link on the TV.") }
        }

        override fun onPlaying(requestId: String?, session: String?, ticket: com.nuvio.thorlink.ResumeTicket?) {
            val tv = linkTv ?: return
            ThorHandoff.onPlaying(tv, requestId, session, ticket)
        }

        override fun onPlayFailed(requestId: String?, reason: String?) {
            val tv = linkTv ?: return
            ThorHandoff.onPlayFailed(tv, requestId, reason)
            if (ThorHandoff.machine.state == com.nuvio.thorlink.HandoffState.Local && mutableUi.value.casting) {
                linkSessionEnded(currentTvPositionMs(), false)
            }
        }

        override fun onPlayerClosed(session: String?) {
            linkTv?.let { ThorHandoff.onTvClosed(it) }
            onLinkPlayerClosed()
        }

        override fun onCommandLate(name: String) {
            if (name == "play" || name == "pause" || name == "stop") note("${linkTv?.name ?: "The TV"} didn't confirm that. Check it's on.")
        }

        override fun onLinkStatus(status: ThorLink.Status) {
            if (status.title.isBlank() && status.durationMs <= 0) return
            linkTv?.let { ThorHandoff.onStatus(it, status) }
            // A TV followed after the Thor reopened, or one still playing a send we gave up on (now stopped).
            if (ThorHandoff.machine.state == com.nuvio.thorlink.HandoffState.Local && status.session != null &&
                ThorLink.supports(com.nuvio.thorlink.LinkProtocol.CAP_HANDOFF) && DualScreenBridge.state.value != null &&
                DualScreenSettings.isOn(Feature.OnePlayer)
            ) return
            linkVideoId = status.videoId.ifBlank { null }
            tvPositionMs = status.positionMs
            tvPositionWallMs = SystemClock.elapsedRealtime()
            tvPlaying = status.playing
            linkAddonSubIds = status.addonSubs.map { it.id }
            val tracks = status.audio.map { CastTrack(LINK_AUDIO + it.index, "AUDIO", it.name, it.language) } +
                status.subs.map { CastTrack(LINK_SUB + it.index, "TEXT", it.name, it.language) } +
                status.addonSubs.mapIndexed { i, sub ->
                    CastTrack(LINK_ADDON_SUB + i, "TEXT", listOfNotNull(sub.name, sub.addon).joinToString(" · "), sub.language)
                }
            val active = status.audio.filter { it.selected }.map { LINK_AUDIO + it.index } +
                status.subs.filter { it.selected }.map { LINK_SUB + it.index } +
                status.addonSubs.mapIndexedNotNull { i, sub -> if (sub.selected) LINK_ADDON_SUB + i else null }
            followTvTitle(status)
            val wasCasting = mutableUi.value.casting
            mutableUi.update {
                it.copy(
                    casting = true,
                    positionMs = status.positionMs,
                    durationMs = status.durationMs.takeIf { d -> d > 0 } ?: it.durationMs,
                    playing = status.playing,
                    buffering = status.buffering,
                    tracks = tracks,
                    activeTrackIds = active,
                    rate = status.speed,
                    message = null,
                )
            }
            if (!wasCasting) {
                main.removeCallbacks(ticker)
                main.post(ticker)
            }
        }

        override fun onLinkPosition(positionMs: Long, durationMs: Long, playing: Boolean) {
            tvPositionMs = positionMs
            tvPositionWallMs = SystemClock.elapsedRealtime()
            tvPlaying = playing
            mutableUi.update { it.copy(positionMs = positionMs, durationMs = durationMs.takeIf { d -> d > 0 } ?: it.durationMs, playing = playing) }
        }

        override fun onLinkVolume(level: Float, muted: Boolean, fixed: Boolean) {
            linkVolumeFixed = fixed
            if (!fixed && level >= 0f) linkVolumeSent = level
            mutableUi.update { it.copy(volume = if (fixed) it.volume.takeIf { v -> v >= 0f } ?: linkVolumeSent else level, muted = muted) }
        }

        override fun onLinkPlayerClosed() {
            if (mutableUi.value.casting) linkSessionEnded(currentTvPositionMs(), false)
        }

        override fun onLinkClosed(error: Throwable?) {
            val tv = linkTv ?: return
            main.removeCallbacks(pairTimeout)
            ThorHandoff.onLinkLost(tv)
            if (ThorHandoff.machine.state == com.nuvio.thorlink.HandoffState.Local && mutableUi.value.casting && DualScreenBridge.state.value != null) {
                // A send that lost the link midway: the Thor carries on, and keeps trying to reach the TV in case it started.
                linkSessionEnded(currentTvPositionMs(), false)
                mutableUi.update { it.copy(reconnecting = true) }
                linkRejoinUntil = SystemClock.elapsedRealtime() + 60_000L
                main.postDelayed(linkRejoinAttempt, 2_000L)
                return
            }
            val wasCasting = mutableUi.value.casting
            if ((error != null || ThorHandoff.heldByTv()) && wasCasting) {
                // Wi-Fi blip or the Thor slept: the TV keeps playing. Rejoin it for a minute.
                linkRejoinUntil = SystemClock.elapsedRealtime() + 60_000L
                mutableUi.update { it.copy(reconnecting = true) }
                main.postDelayed(linkRejoinAttempt, 2_000L)
                return
            }
            Log.i(TAG, "Link to ${tv.name} closed")
            endLink(error, quiet = error == null)
        }
    }

    private val pairTimeout = Runnable {
        val name = linkTv?.name ?: "The TV"
        endLink(null, quiet = true)
        mutableUi.update { it.copy(connecting = false, deviceName = null, message = "No one pressed Allow on $name. Try again when you're near it.") }
    }

    private val linkRejoinAttempt: Runnable = Runnable {
        val tv = linkTv ?: return@Runnable
        if (SystemClock.elapsedRealtime() > linkRejoinUntil) {
            val state = ThorHandoff.machine.state
            if (state is com.nuvio.thorlink.HandoffState.OnTv || state is com.nuvio.thorlink.HandoffState.Detached) {
                // Thor Link 2.0: the TV is probably still playing. Don't claim the movie; keep looking for the TV.
                if (state is com.nuvio.thorlink.HandoffState.OnTv) ThorHandoff.onRejoinExpired(tv)
                if (!ThorLink.isOpen()) ThorLink.connect(tv.host, tv.port, linkListener) { main.postDelayed(linkRejoinAttemptAgain, 10_000L) }
                return@Runnable
            }
            if (state == com.nuvio.thorlink.HandoffState.Local && DualScreenBridge.state.value != null && !mutableUi.value.casting) {
                // Gave up on a TV that never confirmed: the Thor is playing, nothing to say.
                endLink(null, quiet = true)
                return@Runnable
            }
            endLink(null, quiet = false, reason = "Couldn't reach ${tv.name} again")
            return@Runnable
        }
        if (ThorLink.isOpen()) return@Runnable
        ThorLink.connect(tv.host, tv.port, linkListener) { main.postDelayed(linkRejoinAttemptAgain, 3_000L) }
    }
    private val linkRejoinAttemptAgain: Runnable = Runnable { linkRejoinAttempt.run() }

    /** The TV's player shows another title than the Thor's (it moved on to the next episode): show what the TV shows. */
    private fun followTvTitle(status: ThorLink.Status) {
        val current = snapshot ?: nowPlaying()
        val episodeLabel = if (status.season >= 0 && status.episode >= 0) {
            "S${status.season} · E${status.episode}" + status.title.takeIf { it.isNotBlank() && it != status.contentName }?.let { "  $it" }.orEmpty()
        } else {
            null
        }
        val sameTitle = current != null && (current.videoId == null || current.videoId == status.videoId || status.videoId.isBlank())
        if (sameTitle) return
        val base = current ?: DualScreenPlayerState(title = status.contentName.ifBlank { status.title }, isLoading = false)
        snapshot = base.copy(
            title = status.contentName.ifBlank { base.title },
            episodeLabel = episodeLabel ?: base.episodeLabel,
            seasonNumber = status.season.takeIf { it >= 0 },
            episodeNumber = status.episode.takeIf { it >= 0 },
            videoId = status.videoId.ifBlank { null },
            durationMs = status.durationMs,
            positionMs = status.positionMs,
            kind = if (status.live) "live" else if (status.season >= 0) base.kind.takeIf { it == "anime" } ?: "series" else base.kind,
            stillUrl = null,
            skipLabel = status.skipLabel,
            nextEpisodeLabel = status.next,
            markers = emptyList(),
        )
    }

    private fun linkLoad(stateOverride: DualScreenPlayerState?, startOverrideMs: Long?) {
        val state = stateOverride ?: DualScreenBridge.state.value ?: snapshot ?: return
        val url = state.castUrl
        if (url.isNullOrBlank()) {
            mutableUi.update { it.copy(message = "This video can't be sent to the TV") }
            return
        }
        val host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
        if (host == "localhost" || host.startsWith("127.") || host == "::1" || url.startsWith("file:") || url.startsWith("content:")) {
            mutableUi.update {
                it.copy(message = "This source streams from the Thor itself (torrent or download), so the TV can't reach it. Pick a direct / debrid source.")
            }
            return
        }
        val live = state.liveChannelKey != null
        val startAt = if (live) 0L else (startOverrideMs ?: state.positionMs).coerceAtLeast(0L)
        Log.i(TAG, "Thor Link: play at ${startAt}ms on ${linkTv?.name}: ${url.take(80)}")
        val tv = linkTv
        if (tv != null && ThorHandoff.send(tv, state, url, startAt)) {
            // Thor Link 2.0: the Thor pauses now and lets go of its player once the TV confirms.
            loadedUrl = url
            linkVideoId = state.videoId
            tvPositionMs = startAt
            tvPositionWallMs = SystemClock.elapsedRealtime()
            tvPlaying = false
            snapshot = state
            mutableUi.update { it.copy(casting = true, positionMs = startAt, durationMs = state.durationMs, buffering = true, playing = false, message = null) }
            main.removeCallbacks(ticker)
            main.post(ticker)
            return
        }
        ThorLink.play(state, url, startAt)
        loadedUrl = url
        linkVideoId = state.videoId
        tvPositionMs = startAt
        tvPositionWallMs = SystemClock.elapsedRealtime()
        tvPlaying = false
        mutableUi.update { it.copy(casting = true, positionMs = startAt, durationMs = state.durationMs, buffering = true, playing = false, message = null) }
        CastMirror.onCastStarted(state)
        main.removeCallbacks(ticker)
        main.post(ticker)
    }

    /** The TV's player closed (or we stopped it): back to the Thor, link still up. */
    private fun linkSessionEnded(position: Long, continueOnThor: Boolean) {
        loadedUrl = null
        linkVideoId = null
        main.removeCallbacks(ticker)
        mutableUi.update { it.copy(casting = false, playing = false, buffering = false, tracks = emptyList(), activeTrackIds = emptyList()) }
        Ambilight.clearExternal()
        CastMirror.onCastEnded(position, continueOnThor)
        snapshot = null
    }

    private fun endLink(error: Throwable?, quiet: Boolean, reason: String? = null) {
        val tv = linkTv
        val ui = mutableUi.value
        val position = currentTvPositionMs()
        main.removeCallbacks(linkRejoinAttempt)
        main.removeCallbacks(linkRejoinAttemptAgain)
        main.removeCallbacks(ticker)
        main.removeCallbacks(connectWatchdog)
        linkTv = null
        device = null
        loadedUrl = null
        linkVideoId = null
        ThorLink.close()
        Ambilight.clearExternal()
        mutableUi.value = CastUi(
            devices = ui.devices,
            message = when {
                reason != null -> "$reason. Your place is saved at ${formatPosition(position)}."
                !quiet && error != null && ui.casting -> "Lost the connection to ${tv?.name ?: "the TV"}. Your place is saved at ${formatPosition(position)}."
                else -> null
            },
        )
        if (ui.casting) CastMirror.onCastEnded(position, false)
        snapshot = null
    }

    /** The remote's actions with Nuvio TV Thor: the TV does it all itself (next episode, skip, sources). */
    private fun linkActions(local: DualScreenPlayerActions?): DualScreenPlayerActions = object : DualScreenPlayerActions {
        override fun togglePlayback() = ThorCast.togglePlayback()
        override fun seekBy(offsetMs: Long) = ThorCast.seekBy(offsetMs)
        override fun seekTo(positionMs: Long) = ThorCast.seekTo(positionMs)
        override fun selectAudio(key: String) = Unit
        override fun selectSubtitle(key: String?) = Unit
        override fun skip() = ThorLink.command("skip")
        override fun playNextEpisode() = ThorLink.command("next")
        override fun playEpisode(videoId: String) = ThorLink.command("episode") { put("videoId", videoId) }
        override fun cycleSpeed() {
            val rates = listOf(0.75f, 1f, 1.25f, 1.5f)
            setRate(rates[(rates.indexOf(mutableUi.value.rate).coerceAtLeast(0) + 1) % rates.size])
        }
        override fun cycleResizeMode() = Unit
        override fun openEpisodes() = ThorLink.command("episodes")
        override fun openSources() = ThorLink.command("sources")
        override fun openChapters() = Unit
        override fun exitPlayer() {
            stopCasting()
            local?.exitPlayer()
        }
        override fun nudgeSubtitleDelay(deltaMs: Int) = ThorLink.command("subtitleDelay") { put("deltaMs", deltaMs) }
        override fun switchLiveChannel(key: String) {
            local?.switchLiveChannel(key)
        }
    }

    fun describeLink(): String = buildString {
        append("Thor Link: ")
        val tv = linkTv
        if (tv == null) append("not connected") else {
            append(if (ThorLink.isOpen()) "connected to ${tv.name} (${tv.host}:${tv.port})" else "reconnecting to ${tv.name}")
            append(", TV protocol ${ThorLink.tvProtocol}, pictures received ${ThorLink.framesReceived()}")
        }
    }
}

/**
 * Keeps the Thor's own playback in step with the TV while casting. With "Ambilight while casting"
 * on, the Thor plays the same video muted and locked to the TV's position, so Ambilight, the ring
 * effects and 4D Rumble follow what's on the TV. Off, the Thor pauses and only keeps its position
 * (and so your watch progress) up to date.
 */
internal object CastMirror {
    private const val TICK_MS = 250L
    private val main = Handler(Looper.getMainLooper())
    private var active = false
    private var speedBefore = 1f
    private var appliedSpeed = 1f
    private var lastLocalMs = -1L
    private var lastOurSeekWallMs = 0L
    private var lastProgressSyncWallMs = 0L
    private var playerGoneSinceMs = 0L

    fun onCastStarted(state: DualScreenPlayerState) {
        if (!active) speedBefore = state.playbackSpeed
        active = true
        ThorCast.remember(state)
        appliedSpeed = speedBefore
        lastLocalMs = -1L
        val local = DualScreenBridge.actions ?: return
        local.setLocalMuted(true)
        if (!mirrorOn()) local.setLocalPlaying(false)
        main.removeCallbacks(tick)
        main.postDelayed(tick, TICK_MS)
    }

    fun onCastEnded(tvPositionMs: Long, tvWasPlaying: Boolean) {
        if (!active) return
        active = false
        main.removeCallbacks(tick)
        val local = DualScreenBridge.actions ?: return
        // Carry on on the Thor from where the TV was.
        if (tvPositionMs > 0) local.seekLocal(tvPositionMs)
        if (appliedSpeed != speedBefore) local.setLocalSpeed(speedBefore)
        local.setLocalMuted(false)
        local.setLocalPlaying(tvWasPlaying)
    }

    private var finishingUntil = 0L

    /** The TV reached the end: let the Thor's (paused) player reach its end too, so whatever comes next — next episode, channel or queue — starts and goes to the TV. */
    fun onTvFinished() {
        if (!active) return
        val state = DualScreenBridge.state.value ?: return
        val local = DualScreenBridge.actions ?: return
        if (mirrorOn()) return // the Thor's copy ends by itself
        finishingUntil = SystemClock.elapsedRealtime() + 8_000L
        if (state.durationMs > 1_000) local.seekLocal(state.durationMs - 400)
        local.setLocalPlaying(true)
    }

    fun onTvSeek(targetMs: Long) {
        if (!active) return
        DualScreenBridge.actions?.seekLocal(targetMs)
        lastOurSeekWallMs = SystemClock.elapsedRealtime()
        lastLocalMs = targetMs
    }

    /** The "Ambilight while casting" switch changed. */
    fun onSettingChanged() {
        if (!active) return
        val local = DualScreenBridge.actions ?: return
        if (mirrorOn()) {
            local.seekLocal(ThorCast.currentTvPositionMs())
            lastOurSeekWallMs = SystemClock.elapsedRealtime()
            local.setLocalPlaying(ThorCast.tvPlaying())
        } else {
            local.setLocalPlaying(false)
            if (appliedSpeed != speedBefore) {
                local.setLocalSpeed(speedBefore)
                appliedSpeed = speedBefore
            }
        }
    }

    private fun mirrorOn() = DualScreenSettings.isOn(Feature.CastMirror) && !ThorCast.isLink()

    private val tick = object : Runnable {
        override fun run() {
            if (!active) return
            try {
                step()
            } catch (_: Throwable) {
            }
            main.postDelayed(this, TICK_MS)
        }
    }

    private fun step() {
        val state = DualScreenBridge.state.value
        val local = DualScreenBridge.actions
        if (state == null || local == null) {
            // The player on the Thor closed (browsing while the TV plays): the TV carries on.
            return
        }
        playerGoneSinceMs = 0L
        if (ThorCast.isLink()) {
            // Nuvio TV Thor plays on by itself (next episodes, sources): keep the Thor's copy paused.
            if (state.isPlaying && SystemClock.elapsedRealtime() > finishingUntil) local.setLocalPlaying(false)
            if (ThorCast.linkShows(state)) ThorCast.remember(state)
            return
        }
        ThorCast.remember(state)
        ThorCast.currentUrlChanged(state.castUrl)
        val now = SystemClock.elapsedRealtime()
        val tvMs = ThorCast.currentTvPositionMs()
        val tvPlaying = ThorCast.tvPlaying()
        // The precise position of what the Thor is playing (ExoPlayer's audio clock), else the player's.
        val localMs = FourDClock.nowUs()?.let { it / 1_000 } ?: state.positionMs
        val sinceOurSeek = now - lastOurSeekWallMs

        // Someone moved the Thor's own playback (top-screen controls, Skip intro): the TV follows.
        if (lastLocalMs >= 0 && sinceOurSeek > 4_000 && abs(localMs - lastLocalMs) > 5_000 && abs(localMs - tvMs) > 5_000) {
            ThorCast.seekTo(localMs)
            lastLocalMs = localMs
            return
        }
        lastLocalMs = localMs

        if (!mirrorOn()) {
            if (state.isPlaying && now > finishingUntil) local.setLocalPlaying(false)
            // Keep the Thor's position (and watch progress) near the TV's.
            if (now - lastProgressSyncWallMs > 10_000 && abs(localMs - tvMs) > 5_000) {
                lastProgressSyncWallMs = now
                lastOurSeekWallMs = now
                local.seekLocal(tvMs)
                lastLocalMs = tvMs
            }
            return
        }

        if (state.isPlaying != tvPlaying && !state.isLoading) local.setLocalPlaying(tvPlaying)
        if (!tvPlaying || state.isLoading || sinceOurSeek < 1_500) return
        val drift = localMs - tvMs
        when {
            abs(drift) > 2_500 -> {
                // Far apart: jump, a little ahead to cover the time the seek takes.
                local.seekLocal(tvMs + 350)
                lastOurSeekWallMs = now
                lastLocalMs = tvMs + 350
            }
            abs(drift) > 80 -> {
                // Close: catch up smoothly by playing a touch faster or slower.
                val target = speedBefore * if (drift > 0) 0.95f else 1.05f
                if (target != appliedSpeed) {
                    local.setLocalSpeed(target)
                    appliedSpeed = target
                }
            }
            appliedSpeed != speedBefore -> {
                local.setLocalSpeed(speedBefore)
                appliedSpeed = speedBefore
            }
        }
    }
}
