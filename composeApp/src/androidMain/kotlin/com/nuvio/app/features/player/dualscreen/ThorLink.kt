package com.nuvio.app.features.player.dualscreen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

/**
 * The Thor Link, Thor side: talks to Nuvio TV Thor on the Shield (or another Android TV) directly,
 * instead of through Chromecast. The TV plays in Nuvio's own player, so every source, subtitle and
 * audio track works, and it sends back what's on screen: status, a tiny picture about 12 times a
 * second (for Ambilight, the joystick rings and the room lights) and snapshots (for faces).
 *
 * One JSON object per line over a plain socket on the home Wi-Fi. Both sides say hello with their
 * protocol version and ignore what they don't understand, so one app updating first doesn't break the other.
 */
internal object ThorLink {
    const val PROTOCOL = com.nuvio.thorlink.LinkProtocol.VERSION
    const val SERVICE_TYPE = "_nuviothor._tcp"
    private const val TAG = "NuvioThorLink"

    data class Track(val index: Int, val name: String, val language: String?, val selected: Boolean)
    data class AddonSub(val id: String, val name: String, val language: String?, val addon: String?, val selected: Boolean)

    data class Status(
        val title: String = "",
        val contentName: String = "",
        val videoId: String = "",
        val season: Int = -1,
        val episode: Int = -1,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val playing: Boolean = false,
        val buffering: Boolean = false,
        val ended: Boolean = false,
        val live: Boolean = false,
        val speed: Float = 1f,
        val audio: List<Track> = emptyList(),
        val subs: List<Track> = emptyList(),
        val addonSubs: List<AddonSub> = emptyList(),
        val skipLabel: String? = null,
        val next: String? = null,
        /** Protocol 2: the TV's session for this video, and everything needed to carry on elsewhere. */
        val session: String? = null,
        val ticket: com.nuvio.thorlink.ResumeTicket? = null,
        /** The play request that started this session, if a Thor sent it. */
        val requestId: String? = null,
    )

    interface Listener {
        fun onLinkOpen(device: String, protocol: Int)
        fun onLinkStatus(status: Status)
        fun onLinkPosition(positionMs: Long, durationMs: Long, playing: Boolean)
        fun onLinkVolume(level: Float, muted: Boolean, fixed: Boolean)
        fun onLinkPlayerClosed()
        fun onLinkClosed(error: Throwable?)

        // Protocol 2.
        /** The TV wants someone to press Allow; it shows [code], and so should the Thor. */
        fun onPairWait(code: String) {}
        fun onPaired() {}
        fun onPairDenied() {}
        fun onPlaying(requestId: String?, session: String?, ticket: com.nuvio.thorlink.ResumeTicket?) {}
        fun onPlayFailed(requestId: String?, reason: String?) {}
        fun onPlayerClosed(session: String?) { onLinkPlayerClosed() }
        /** A command the TV didn't confirm in time (it may not have happened). */
        fun onCommandLate(name: String) {}
    }

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newCachedThreadPool()
    private val writer = Executors.newSingleThreadExecutor()
    @Volatile private var socket: Socket? = null
    @Volatile private var listener: Listener? = null
    @Volatile private var open = false
    @Volatile var tvProtocol = 0
        private set
    @Volatile var lastStatus: Status? = null
        private set
    private var mini: Bitmap? = null
    private var snapshotCallback: ((Bitmap?) -> Unit)? = null
    private var miniFramesSeen = 0L

    fun isOpen(): Boolean = open && socket != null

    /** The TV on the other end: its id (for its pairing token) and what it can do. */
    @Volatile var tvId: String? = null
        private set
    @Volatile var tvCaps: Set<String> = emptySet()
        private set
    @Volatile private var helloSent = false
    /** The TV let us in (protocol 2 TVs may first ask someone to press Allow). */
    @Volatile private var admitted = false
    @Volatile private var helloDevice = "TV"
    /** Numbers commands for the TV's session (protocol 2) and matches its confirmations. */
    private val tracker = com.nuvio.thorlink.CommandTracker()

    fun supports(cap: String): Boolean = isOpen() && cap in tvCaps

    fun connect(host: String, port: Int, callbacks: Listener, onFailed: (Throwable) -> Unit) {
        close(silent = true)
        listener = callbacks
        io.execute {
            try {
                val s = Socket()
                s.connect(InetSocketAddress(host, port), 6_000)
                s.tcpNoDelay = true
                s.keepAlive = true
                socket = s
                open = true
                tvId = null
                tvCaps = emptySet()
                helloSent = false
                admitted = false
                tracker.startSession(null)
                // The TV says hello first (with its id, so we can hand back its token); answer then.
                // An older TV that stays quiet still gets our hello after a moment.
                main.postDelayed({ if (socket === s && !helloSent) sendHello() }, 2_500L)
                read(s)
            } catch (error: Throwable) {
                Log.w(TAG, "Couldn't connect to $host:$port", error)
                open = false
                socket = null
                main.post { onFailed(error) }
            }
        }
    }

    private fun read(s: Socket) {
        var failure: Throwable? = null
        try {
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8), 64 * 1024)
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val message = runCatching { JSONObject(line) }.getOrNull() ?: continue
                handle(message)
            }
        } catch (error: Throwable) {
            failure = error
        }
        if (socket === s) {
            open = false
            socket = null
            val l = listener
            main.post { l?.onLinkClosed(failure) }
        }
    }

    /** Called on the reading thread. */
    private fun handle(message: JSONObject) {
        val type = message.optString("t")
        if (!admitted && (type == "me" || type == "status" || type == "closed" || type == "paired" || type == "chatState")) admit()
        when (type) {
            "hello" -> {
                tvProtocol = message.optInt("v", 1)
                tvId = message.optString("id").ifBlank { null }
                tvCaps = message.optJSONArray("caps")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }.orEmpty()
                if (!helloSent) sendHello()
                val device = message.optString("device").ifBlank { "TV" }
                helloDevice = device
                Log.i(TAG, "Linked to $device (${message.optString("app")} ${message.optString("version")}, protocol $tvProtocol)")
                // A TV that may ask for approval lets us in with its first news (or `paired`); others at once.
                if (com.nuvio.thorlink.LinkProtocol.CAP_PAIR !in tvCaps) admit()
            }
            "status" -> {
                val status = parseStatus(message)
                lastStatus = status
                main.post {
                    status.session?.let { tracker.startSession(it, System.currentTimeMillis()) }
                    listener?.onLinkStatus(status)
                }
            }
            "pos" -> {
                val pos = message.optLong("pos")
                val dur = message.optLong("dur")
                val playing = message.optBoolean("playing")
                main.post { listener?.onLinkPosition(pos, dur, playing) }
            }
            "volume" -> {
                val level = message.optDouble("level", -1.0).toFloat()
                val muted = message.optBoolean("muted")
                val fixed = message.optBoolean("fixed")
                main.post { listener?.onLinkVolume(level, muted, fixed) }
            }
            "closed" -> {
                lastStatus = null
                val session = message.optString("s").ifBlank { null }
                main.post { listener?.onPlayerClosed(session) }
            }
            "pairWait" -> {
                val code = message.optString("code")
                main.post { listener?.onPairWait(code) }
            }
            "paired" -> {
                val token = message.optString("token")
                tvId?.let { id -> if (token.isNotBlank()) ThorLinkIdentity.saveToken(id, token) }
                main.post { listener?.onPaired() }
            }
            "pairDenied" -> main.post { listener?.onPairDenied() }
            "ack" -> {
                val session = message.optString("s").ifBlank { null }
                val seq = message.optLong("q")
                val ok = message.optBoolean("ok", true)
                main.post { tracker.onAck(session, seq, ok) }
            }
            "playing" -> {
                val req = message.optString("req").ifBlank { null }
                val session = message.optString("s").ifBlank { null }
                val ticket = message.optJSONObject("ticket")?.let { ticketOf(it) }
                main.post {
                    session?.let { tracker.startSession(it, System.currentTimeMillis()) }
                    listener?.onPlaying(req, session, ticket)
                }
            }
            "playFailed" -> {
                val req = message.optString("req").ifBlank { null }
                val why = message.optString("why").ifBlank { null }
                main.post { listener?.onPlayFailed(req, why) }
            }
            "mini" -> onMini(message)
            "liveSetupRequest" -> main.post { sendLiveSetup() }
            "chat" -> main.post { ThorChat.onChat(message) }
            "chatState" -> main.post { ThorChat.onState(message) }
            "me" -> main.post { com.nuvio.app.features.player.dualscreen.avatar.ThorAvatar.onMe(message) }
            "unlock" -> main.post { com.nuvio.app.features.player.dualscreen.avatar.ThorAvatar.onUnlock(message) }
            "snapshot" -> {
                val bitmap = if (message.optBoolean("ok")) {
                    runCatching {
                        val bytes = Base64.decode(message.optString("jpg"), Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }.getOrNull()
                } else {
                    null
                }
                main.post {
                    val callback = snapshotCallback
                    snapshotCallback = null
                    callback?.invoke(bitmap)
                }
            }
        }
    }

    internal fun parseStatus(m: JSONObject): Status {
        fun tracks(name: String): List<Track> {
            val array = m.optJSONArray(name) ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val t = array.optJSONObject(i) ?: return@mapNotNull null
                Track(t.optInt("i"), t.optString("name").ifBlank { "Track ${t.optInt("i") + 1}" }, t.optString("lang").ifBlank { null }, t.optBoolean("sel"))
            }
        }
        val addon = m.optJSONArray("addonSubs")?.let { array ->
            (0 until array.length()).mapNotNull { i ->
                val t = array.optJSONObject(i) ?: return@mapNotNull null
                AddonSub(t.optString("id"), t.optString("name"), t.optString("lang").ifBlank { null }, t.optString("addon").ifBlank { null }, t.optBoolean("sel"))
            }
        }.orEmpty()
        return Status(
            title = m.optString("title"),
            contentName = m.optString("contentName"),
            videoId = m.optString("videoId"),
            season = m.optInt("season", -1),
            episode = m.optInt("episode", -1),
            positionMs = m.optLong("pos"),
            durationMs = m.optLong("dur"),
            playing = m.optBoolean("playing"),
            buffering = m.optBoolean("buffering"),
            ended = m.optBoolean("ended"),
            live = m.optBoolean("live"),
            speed = m.optDouble("speed", 1.0).toFloat(),
            audio = tracks("audio"),
            subs = tracks("subs"),
            addonSubs = addon,
            skipLabel = m.optString("skip").ifBlank { null },
            next = m.optString("next").ifBlank { null },
            session = m.optString("s").ifBlank { null },
            ticket = m.optJSONObject("ticket")?.let { ticketOf(it) },
            requestId = m.optString("req").ifBlank { null },
        )
    }

    /** Called on the reading thread: the TV accepted us, so the session can start. */
    private fun admit() {
        if (admitted) return
        admitted = true
        val device = helloDevice
        main.post { listener?.onLinkOpen(device, tvProtocol) }
    }

    private fun ticketOf(json: JSONObject): com.nuvio.thorlink.ResumeTicket? = runCatching {
        com.nuvio.thorlink.ResumeTicket.fromJson(kotlinx.serialization.json.Json.parseToJsonElement(json.toString()) as? kotlinx.serialization.json.JsonObject)
    }.getOrNull()

    private fun sendHello() {
        helloSent = true
        val hello = JSONObject()
            .put("t", "hello")
            .put("v", PROTOCOL)
            .put("name", "AYN Thor (" + (Build.MODEL ?: "Thor") + ")")
            .put("id", ThorLinkIdentity.deviceId())
            .put("caps", JSONArray(com.nuvio.thorlink.LinkProtocol.ALL_CAPS))
        tvId?.let { id -> ThorLinkIdentity.token(id)?.let { hello.put("token", it) } }
        send(hello)
        send(JSONObject().put("t", "frames").put("on", true))
    }

    /** The tiny picture: straight into Ambilight, as if the Thor were playing it. */
    private fun onMini(message: JSONObject) {
        val w = message.optInt("w")
        val h = message.optInt("h")
        val rgb = runCatching { Base64.decode(message.optString("rgb"), Base64.DEFAULT) }.getOrNull() ?: return
        if (w <= 0 || h <= 0 || rgb.size < w * h * 3) return
        val pixels = IntArray(w * h) { i ->
            (0xFF shl 24) or ((rgb[i * 3].toInt() and 0xFF) shl 16) or ((rgb[i * 3 + 1].toInt() and 0xFF) shl 8) or (rgb[i * 3 + 2].toInt() and 0xFF)
        }
        main.post {
            val bitmap = mini?.takeIf { it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { mini = it }
            bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
            miniFramesSeen++
            Ambilight.feedExternal(bitmap)
        }
    }

    fun framesReceived(): Long = miniFramesSeen

    /** Nuvio TV Thor asked for this Thor's Live TV setup: playlists, guides and favourite channels (by name). */
    private fun sendLiveSetup() {
        runCatching {
            val prefs = com.nuvio.app.features.livetv.data.LiveTvPreferences
            val playlists = JSONArray()
            prefs.currentPlaylists().filter { it.enabled && it.stalker == null }.forEach { p ->
                playlists.put(
                    JSONObject().put("id", "thor-" + p.id).put("name", p.name).put("url", p.url)
                        .put("server", p.xtreamServer).put("username", p.xtreamUsername).put("password", p.xtreamPassword)
                        .put("userAgent", p.userAgent.ifBlank { p.fallbackUserAgent }).put("streamFormat", p.streamFormat),
                )
            }
            val epg = JSONArray()
            prefs.currentEpgSources().filter { it.enabled }.forEach { epg.put(it.url) }
            val favoriteKeys = prefs.currentUserState().favorites.toSet()
            val favorites = JSONArray()
            com.nuvio.app.features.livetv.data.LiveTvRepository.channels.value
                .filter { c -> c.key in favoriteKeys || favoriteKeys.any { k -> k.startsWith(c.key) } }
                .map { it.name }.distinct().forEach { favorites.put(it) }
            send(JSONObject().put("t", "liveSetup").put("playlists", playlists).put("epg", epg).put("favorites", favorites))
            Log.i(TAG, "Sent the Live TV setup (${playlists.length()} playlists) to the TV")
        }.onFailure { Log.w(TAG, "Couldn't send the Live TV setup", it) }
    }

    /** A picture of what's on the TV, for recognising faces. */
    fun snapshot(width: Int, callback: (Bitmap?) -> Unit) {
        if (!isOpen()) return callback(null)
        snapshotCallback?.invoke(null)
        snapshotCallback = callback
        send(JSONObject().put("t", "snapshot").put("w", width))
        main.postDelayed({
            if (snapshotCallback === callback) {
                snapshotCallback = null
                callback(null)
            }
        }, 6_000L)
    }

    // ---------------------------------------------------------------- sending

    fun send(message: JSONObject) {
        val s = socket ?: return
        val bytes = (message.toString() + "\n").toByteArray(Charsets.UTF_8)
        writer.execute {
            runCatching {
                val out = s.getOutputStream()
                out.write(bytes)
                out.flush()
            }.onFailure { Log.w(TAG, "Send failed", it) }
        }
    }

    fun command(name: String, extra: JSONObject.() -> Unit = {}) {
        val message = JSONObject().put("t", "cmd").put("c", name).apply(extra)
        // Protocol 2: number it for the TV's session, so it's applied once and confirmed.
        if (name != "volume" && com.nuvio.thorlink.LinkProtocol.CAP_ACK in tvCaps) {
            val now = android.os.SystemClock.elapsedRealtime()
            tracker.stamp(name, now)?.let { seq -> message.put("s", tracker.session).put("q", seq) }
            main.removeCallbacks(lateCheck)
            main.postDelayed(lateCheck, 4_500L)
        }
        send(message)
    }

    /** Sends a command for an exact [session] (stopping a TV the Thor gave up on, or moving between TVs). */
    fun commandFor(session: String?, name: String) {
        if (session == null || com.nuvio.thorlink.LinkProtocol.CAP_ACK !in tvCaps) { command(name); return }
        send(JSONObject().put("t", "cmd").put("c", name).put("s", session).put("q", System.currentTimeMillis()))
    }

    private val lateCheck = Runnable {
        tracker.overdue(android.os.SystemClock.elapsedRealtime()).lastOrNull()?.let { late -> listener?.onCommandLate(late.name) }
    }

    /** Protocol 2: plays [ticket] on the TV; it answers `playing` or `playFailed` with [requestId]. */
    fun playTicket(ticket: com.nuvio.thorlink.ResumeTicket, requestId: String) {
        send(JSONObject().put("t", "play").put("req", requestId).put("ticket", JSONObject(ticket.toJson().toString())))
    }

    /**
     * A short second connection to another TV running Nuvio TV Thor: says hello with its token, sends
     * [messages], and closes. Used to pause or stop the TV a movie is leaving while the main link
     * talks to the one it's going to.
     */
    fun oneShot(host: String, port: Int, messages: List<JSONObject>) {
        io.execute {
            runCatching {
                Socket().use { s ->
                    s.connect(InetSocketAddress(host, port), 4_000)
                    s.soTimeout = 4_000
                    val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                    val first = runCatching { JSONObject(reader.readLine() ?: "{}") }.getOrDefault(JSONObject())
                    val id = first.optString("id").ifBlank { null }
                    val hello = JSONObject().put("t", "hello").put("v", PROTOCOL).put("name", "AYN Thor (" + (Build.MODEL ?: "Thor") + ")")
                        .put("id", ThorLinkIdentity.deviceId()).put("caps", JSONArray(com.nuvio.thorlink.LinkProtocol.ALL_CAPS))
                    id?.let { ThorLinkIdentity.token(it)?.let { t -> hello.put("token", t) } }
                    val out = s.getOutputStream()
                    (listOf(hello) + messages).forEach { out.write((it.toString() + "\n").toByteArray(Charsets.UTF_8)) }
                    out.flush()
                    Thread.sleep(600)
                }
            }.onFailure { Log.w(TAG, "Couldn't reach $host for a quick message", it) }
        }
    }

    /** Plays [state] on the TV from [startMs], with the exact source the Thor picked. */
    fun play(state: DualScreenPlayerState, url: String, startMs: Long) {
        val message = JSONObject()
            .put("t", "play")
            .put("url", url)
            .put("title", state.title)
            .put("positionMs", startMs)
            .put("headers", JSONObject(state.streamHeaders))
        state.metaId?.let { message.put("contentId", it) }
        state.metaType?.let { message.put("contentType", it) }
        state.videoId?.let { message.put("videoId", it) }
        state.seasonNumber?.let { message.put("season", it) }
        state.episodeNumber?.let { message.put("episode", it) }
        state.episodeLabel?.substringAfter("  ", "")?.takeIf { it.isNotBlank() }?.let { message.put("episodeTitle", it) }
        message.put("contentName", state.title)
        state.posterUrl?.let { message.put("poster", it) }
        state.backdropUrl?.let { message.put("backdrop", it) }
        state.logoUrl?.let { message.put("logo", it) }
        state.sourceName?.let { message.put("addonName", it); message.put("streamName", it) }
        send(message)
    }

    fun close(silent: Boolean = false) {
        val s = socket
        socket = null
        open = false
        lastStatus = null
        if (s != null) io.execute { runCatching { s.close() } }
        if (!silent) listener = null
    }

    @Suppress("unused")
    private fun JSONArray.isEmptyArray() = length() == 0
}
