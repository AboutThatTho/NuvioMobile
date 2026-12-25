package com.nuvio.tv.thor

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavHostController
import com.nuvio.tv.thor.link.toKotlinx
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.PlayerUiState
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.lang.ref.WeakReference
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * The Thor Link, TV side: lets the AYN Thor's Nuvio Thor app play things here and act as the remote,
 * and sends back what's on screen (status, a tiny picture for the lights, a snapshot for faces).
 *
 * Found on the Wi-Fi as `_nuviothor._tcp`. One JSON object per line over a plain socket, home
 * network only. Every message carries a type `t`; both sides say hello with their protocol version `v`
 * and ignore what they don't understand, so the two apps keep working when one updates first.
 *
 * Nuvio TV files only call in here: [start] (NuvioApplication), [NavHook] (the nav host),
 * [attachPlayer] / [detachPlayer] (PlayerViewModel).
 */
object ThorLinkTv {
    const val PROTOCOL = com.nuvio.thorlink.LinkProtocol.VERSION
    private const val TAG = "ThorLinkTv"
    private const val SERVICE_TYPE = "_nuviothor._tcp."
    private const val MINI_W = 48
    private const val MINI_H = 27

    private var app: Application? = null
    private var server: ServerSocket? = null
    private val clients = CopyOnWriteArrayList<Client>()
    private val main = Handler(Looper.getMainLooper())
    private val frames: Handler by lazy { Handler(HandlerThread("thor-link-frames").apply { start() }.looper) }
    private val io = Executors.newCachedThreadPool()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var resumed: WeakReference<Activity>? = null
    private var anyActivity: WeakReference<Activity>? = null
    private val routes = Channel<String>(Channel.CONFLATED)
    private val closePlayer = Channel<Unit>(Channel.CONFLATED)

    private var player: PlayerViewModel? = null
    private var playerJob: Job? = null
    private var lastStatusAt = 0L
    private var lastStatusKey = ""

    /** One session per video: commands for an earlier one are refused (protocol 2). */
    private val sessions = com.nuvio.thorlink.SessionGuard()
    private var sessionKey: String? = null
    private val sessionSalt: String by lazy {
        runCatching { com.nuvio.tv.thor.avatar.NuvitarSync.selfId.take(6) }.getOrDefault("tv") + (System.currentTimeMillis() % 1_000_000L).toString(36)
    }

    /** A play the Thor asked for, waiting to answer `playing` or `playFailed`, and the tracks to apply. */
    private class Handoff(val clientKey: Int, val req: String, val ticket: com.nuvio.thorlink.ResumeTicket?, val sinceMs: Long) {
        var answered = false
        var applied = false
        /** A player opened after this request (the one it asked for, not whatever played before). */
        var playerSeen = false
    }
    private var handoff: Handoff? = null
    /** The Thor request that started the current session (in status, so a Thor that lost the answer can stop it). */
    private var sessionReq: String? = null
    private var sessionReqFresh = false

    /** Where to start once the next video plays (the Thor's position), and for which title. */
    private var pendingStartMs: Long? = null
    private var pendingTitle: String? = null
    private var pendingSince = 0L

    // ---------------------------------------------------------------- start

    fun start(application: Application) {
        if (app != null) return
        app = application
        com.nuvio.tv.thor.link.LinkPairing.init(application)
        com.nuvio.tv.thor.avatar.NuvitarSync.start(application)
        com.nuvio.tv.thor.media.RadioTv.init(application)
        com.nuvio.tv.thor.media.AnimeData.init(application)
        com.nuvio.tv.thor.dose.DoseData.init(application)
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { anyActivity = WeakReference(activity) }
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) {
                resumed = WeakReference(activity)
                anyActivity = WeakReference(activity)
            }
            override fun onActivityPaused(activity: Activity) {
                if (resumed?.get() === activity) resumed = null
            }
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                if (anyActivity?.get() === activity) anyActivity = null
            }
        })
        io.execute { runServer() }
        com.nuvio.tv.thor.avatar.AvatarStore.init(application)
        com.nuvio.tv.thor.chat.PartyChat.init(application)
        com.nuvio.tv.thor.live.LiveRepository.init(application)
    }

    private fun runServer() {
        try {
            val socket = ServerSocket(0)
            server = socket
            Log.i(TAG, "Listening on ${socket.localPort}")
            main.post { advertise(socket.localPort) }
            while (!socket.isClosed) {
                val connection = runCatching { socket.accept() }.getOrNull() ?: break
                val remote = connection.inetAddress
                if (!isHomeNetwork(remote)) {
                    Log.w(TAG, "Refused a connection from outside the home network")
                    runCatching { connection.close() }
                    continue
                }
                val client = Client(connection)
                clients += client
                io.execute { client.run() }
            }
        } catch (error: Throwable) {
            Log.w(TAG, "Link server stopped", error)
        }
    }

    private fun isHomeNetwork(address: InetAddress): Boolean =
        address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress

    @Suppress("DEPRECATION")
    private fun advertise(port: Int) {
        val context = app ?: return
        val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val info = NsdServiceInfo().apply {
            serviceName = "Nuvio TV Thor · " + deviceName()
            serviceType = SERVICE_TYPE
            setPort(port)
            setAttribute("v", PROTOCOL.toString())
            setAttribute("fn", deviceName())
            setAttribute("app", "nuvio-tv-thor")
            setAttribute("sid", com.nuvio.tv.thor.avatar.NuvitarSync.selfId)
        }
        runCatching {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) { Log.i(TAG, "Advertised as ${info.serviceName}") }
                override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) { Log.w(TAG, "Advertising failed ($errorCode)") }
                override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            })
        }.onFailure { Log.w(TAG, "Couldn't advertise", it) }
    }

    private fun deviceName(): String {
        val context = app
        val named = context?.let { runCatching { android.provider.Settings.Global.getString(it.contentResolver, "device_name") }.getOrNull() }
        return named?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "TV"
    }

    // ---------------------------------------------------------------- hooks

    /** Called once from the nav host: plays what the Thor sends, and closes the player when asked. */
    @Composable
    fun NavHook(navController: NavHostController) {
        LaunchedEffect(navController) {
            launch {
                routes.receiveAsFlow().collect { route ->
                    runCatching {
                        if (navController.currentDestination?.route == Screen.Player.route) navController.popBackStack()
                        navController.navigate(route)
                    }.onFailure { Log.w(TAG, "Couldn't open the player", it) }
                }
            }
            launch {
                closePlayer.receiveAsFlow().collect {
                    if (navController.currentDestination?.route == Screen.Player.route) navController.popBackStack()
                }
            }
        }
    }

    /** The player opened: follow it and accept the Thor's commands for it. */
    fun attachPlayer(viewModel: PlayerViewModel) {
        if (player !== viewModel) handoff?.playerSeen = true
        player = viewModel
        com.nuvio.tv.thor.live.LiveZap.attached()
        com.nuvio.tv.thor.media.RadioTv.onVideoStarted()
        playerJob?.cancel()
        playerJob = scope.launch {
            viewModel.controller.uiState.collect { state -> onPlayerState(state) }
        }
        startFrames()
    }

    fun detachPlayer(viewModel: PlayerViewModel) {
        if (player !== viewModel) return
        player = null
        com.nuvio.tv.thor.live.LiveZap.detached()
        playerJob?.cancel()
        playerJob = null
        val ended = sessions.session
        sessions.end()
        sessionKey = null
        sessionReq = null
        handoff?.let { h -> if (!h.answered && h.playerSeen) clients.firstOrNull { it.key == h.clientKey }?.send(JSONObject().put("t", "playFailed").put("req", h.req).put("why", "the player closed")) }
        if (handoff?.playerSeen == true) handoff = null
        broadcast(JSONObject().put("t", "closed").apply { ended?.let { put("s", it) } })
    }

    /** The player that's open now, if any. */
    internal val openPlayer: PlayerViewModel? get() = player

    /** Closes the player (Live TV's sleep timer). */
    fun stopPlayback() { closePlayer.trySend(Unit) }

    /** Swaps the open player for [route] (or opens it). */
    fun replacePlayer(route: String) {
        routes.trySend(route)
    }

    // ---------------------------------------------------------------- clients

    private val clientKeys = java.util.concurrent.atomic.AtomicInteger(0)

    private class Client(val socket: Socket) {
        private val out: OutputStream = socket.getOutputStream()
        val key = clientKeys.incrementAndGet()
        @Volatile var miniFrames = false
        @Volatile var name = "Thor"
        /** Allowed to control the TV (approved before, approved now, or approval is switched off). */
        @Volatile var trusted = false
        @Volatile var deviceId: String = "ip:" + (socket.inetAddress?.hostAddress ?: "?")
        @Volatile var legacy = true
        @Volatile var v2 = false
        private val writer = Executors.newSingleThreadExecutor()

        fun send(message: JSONObject) {
            val bytes = (message.toString() + "\n").toByteArray(Charsets.UTF_8)
            writer.execute {
                runCatching { out.write(bytes); out.flush() }.onFailure { close() }
            }
        }

        fun run() {
            try {
                socket.tcpNoDelay = true
                socket.keepAlive = true
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                send(hello())
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val message = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    main.post { handle(this, message) }
                }
            } catch (_: Throwable) {
            } finally {
                close()
            }
        }

        fun close() {
            if (clients.remove(this)) Log.i(TAG, "$name disconnected")
            com.nuvio.tv.thor.link.LinkPairing.clearRequest(key)
            refreshConnected()
            runCatching { socket.close() }
            writer.shutdown()
        }
    }

    private fun hello(): JSONObject = JSONObject()
        .put("t", "hello")
        .put("v", PROTOCOL)
        .put("caps", JSONArray(com.nuvio.thorlink.LinkProtocol.ALL_CAPS))
        .put("id", runCatching { com.nuvio.tv.thor.avatar.NuvitarSync.selfId }.getOrDefault(""))
        .put("pair", com.nuvio.tv.thor.link.LinkPairing.requireApproval.value)
        .put("app", "Nuvio TV Thor")
        .put("device", deviceName())
        .put("version", runCatching { app?.packageManager?.getPackageInfo(app!!.packageName, 0)?.versionName }.getOrNull() ?: "")

    /** A Thor is linked right now (for "Copy setup from my Thor"). */
    val thorConnected = kotlinx.coroutines.flow.MutableStateFlow(false)

    fun requestLiveSetup() {
        broadcast(JSONObject().put("t", "liveSetupRequest"))
        toast("Asked your Thor for its Live TV setup…")
    }

    private fun broadcast(message: JSONObject) {
        clients.forEach { if (it.trusted) it.send(message) }
    }

    /** Names of the devices connected and allowed right now (the Thor Link page). */
    val connectedNames = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())

    private fun refreshConnected() {
        val names = clients.filter { it.trusted }.map { it.name }
        connectedNames.value = names
        thorConnected.value = names.isNotEmpty()
    }

    // ---------------------------------------------------------------- pairing

    /** A device said hello: let it in if it's allowed, else ask on the TV (the device shows the same code). */
    private fun greet(client: Client, message: JSONObject) {
        client.name = message.optString("name", "Thor").take(60)
        client.v2 = message.optInt("v") >= 2
        val id = message.optString("id").takeIf { it.isNotBlank() && it.length <= 80 }
        client.legacy = id == null
        if (id != null) client.deviceId = id
        val token = message.optString("token").takeIf { it.isNotBlank() }
        if (com.nuvio.tv.thor.link.LinkPairing.isTrusted(client.deviceId, token, client.legacy)) {
            welcome(client, quiet = message.optBoolean("quiet"))
            return
        }
        // A background check-in from a Thor this TV doesn't know yet: never pop up the Allow prompt for it.
        if (message.optBoolean("quiet")) return
        val code = com.nuvio.thorlink.PairingBook.matchCode(client.deviceId, com.nuvio.tv.thor.link.LinkPairing.newNonce())
        Log.i(TAG, "${client.name} is asking to connect")
        client.send(JSONObject().put("t", "pairWait").put("code", code))
        com.nuvio.tv.thor.link.LinkPairing.ask(
            com.nuvio.tv.thor.link.LinkPairing.Request(client.key, client.name, code, client.deviceId, SystemClock.elapsedRealtime()),
        )
        bringToFront()
        val key = client.key
        main.postDelayed({
            if (com.nuvio.tv.thor.link.LinkPairing.request.value?.clientKey == key) answerPairing(key, allow = false)
        }, 90_000L)
    }

    /** Allow or Not now, pressed on the TV. */
    fun answerPairing(clientKey: Int, allow: Boolean) {
        main.post {
            com.nuvio.tv.thor.link.LinkPairing.clearRequest(clientKey)
            val client = clients.firstOrNull { it.key == clientKey } ?: return@post
            if (allow) {
                val token = com.nuvio.tv.thor.link.LinkPairing.approve(client.deviceId, client.name, client.legacy)
                if (!client.legacy) client.send(JSONObject().put("t", "paired").put("token", token))
                welcome(client)
            } else {
                client.send(JSONObject().put("t", "pairDenied"))
                main.postDelayed({ client.close() }, 300L)
            }
        }
    }

    /** A device was removed on the Thor Link page: drop its connection too. */
    fun disconnectDevice(deviceId: String) {
        main.post { clients.filter { it.deviceId == deviceId }.forEach { it.close() } }
    }

    private fun welcome(client: Client, quiet: Boolean = false) {
        client.trusted = true
        Log.i(TAG, "${client.name} connected (protocol ${if (client.v2) 2 else 1}${if (quiet) ", quietly" else ""})")
        if (quiet) {
            // A Thor checking in from the background: let it in without a toast or a place in the list.
            client.send(me())
            return
        }
        refreshConnected()
        toast("${client.name} connected")
        com.nuvio.tv.thor.avatar.AvatarStore.grantBadge("thor")
        client.send(me())
        client.send(com.nuvio.tv.thor.chat.PartyChat.stateJson(0L).put("t", "chatState"))
        player?.controller?.uiState?.value?.let { sendStatus(it, force = true) } ?: client.send(JSONObject().put("t", "closed"))
        sendVolume()
    }

    private fun handle(client: Client, message: JSONObject) {
        val type = message.optString("t")
        // Before it's allowed in, a device may only say hello. Other Nuvio TVs keeping Nuvitars in step,
        // and a Thor's watch-time check-in (without a saved look), don't control anything and stay open.
        if (!client.trusted && type != "hello" && type != "ping" && type != "nuvitarPeer" && type != "nuvitarSync") return
        if (!client.trusted && type == "nuvitarSync") message.remove("body")
        when (type) {
            "hello" -> if (!client.trusted) greet(client, message)
            "frames" -> { client.miniFrames = message.optBoolean("on", true); startFrames() }
            // Another Nuvio TV Thor at home keeping your Nuvitar in step.
            "nuvitarPeer" -> com.nuvio.tv.thor.avatar.NuvitarSync.onPeer(message)?.let { client.send(it) }
            // The Thor checking in: what you watched on it, then your Nuvitar back.
            "nuvitarSync" -> {
                val finished = message.optJSONArray("finished")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { f ->
                        Triple(f.optString("key"), f.optBoolean("episode"), f.optString("show").ifBlank { null })
                    }.filter { it.first.isNotBlank() }
                }.orEmpty()
                com.nuvio.tv.thor.avatar.AvatarStore.creditRemote(message.optInt("minutes"), finished)
                message.optJSONObject("body")?.let { handle(client, JSONObject().put("t", "nuvitarSave").put("body", it)) }
                client.send(JSONObject().put("t", "nuvitarSyncAck").put("batch", message.optString("batch")).put("bodyTaken", message.has("body")))
                client.send(me())
            }
            "snapshot" -> snapshot(client, message.optInt("w", 640))
            "play" -> play(client, message)
            "cmd" -> command(client, message)
            "ping" -> client.send(JSONObject().put("t", "pong"))
            "chatSend" -> com.nuvio.tv.thor.chat.PartyChat.post(message.optString("text"), via = "thor")
            "liveSetup" -> {
                com.nuvio.tv.thor.live.LiveRepository.importSetup(message)
                toast("Live TV setup copied from your Thor. Loading channels…")
            }
            "chatSettings" -> message.optJSONObject("settings")?.let { com.nuvio.tv.thor.chat.PartyChat.applyJson(it) }
            "nuvitarSave" -> com.nuvio.tv.thor.avatar.Avatar3DLook.fromJson(message.optJSONObject("body"))
                ?.takeIf { com.nuvio.tv.thor.avatar.NuvitarRewards.lookAllowed(it, com.nuvio.tv.thor.avatar.AvatarStore.profile.value) }
                ?.let { look ->
                val context = app ?: return@let
                scope.launch {
                    val face = runCatching { com.nuvio.tv.thor.avatar.AvatarPortraits.get(context, look, com.nuvio.tv.thor.avatar.Framing.Head, 192) }.getOrNull()
                    com.nuvio.tv.thor.avatar.AvatarStore.saveBody(look, face?.let { com.nuvio.tv.thor.avatar.faceOf(it) })
                    toast("Nuvitar updated from your Thor")
                }
            }
        }
    }

    // ---------------------------------------------------------------- playing

    private fun play(client: Client, message: JSONObject) {
        val ticket = message.optJSONObject("ticket")?.toKotlinx()?.let { com.nuvio.thorlink.ResumeTicket.fromJson(it) }
        if (ticket != null) {
            // Protocol 2: everything comes in the ticket; flatten it to the protocol 1 fields below.
            message.put("url", ticket.url).put("title", ticket.title).put("positionMs", ticket.positionAfter(0L))
            message.put("headers", JSONObject(ticket.headers as Map<*, *>))
            ticket.contentId?.let { message.put("contentId", it) }
            ticket.contentType?.let { message.put("contentType", it) }
            ticket.contentName?.let { message.put("contentName", it) }
            ticket.videoId?.let { message.put("videoId", it) }
            ticket.season?.let { message.put("season", it) }
            ticket.episode?.let { message.put("episode", it) }
            ticket.episodeTitle?.let { message.put("episodeTitle", it) }
            ticket.poster?.let { message.put("poster", it) }
            ticket.backdrop?.let { message.put("backdrop", it) }
            ticket.logo?.let { message.put("logo", it) }
            ticket.sourceName?.let { message.put("addonName", it); message.put("streamName", it) }
        }
        val req = message.optString("req").takeIf { it.isNotBlank() }
        handoff = if (req != null) Handoff(client.key, req, ticket, SystemClock.elapsedRealtime()) else null
        sessionReqFresh = req != null
        val url = message.optString("url").takeIf { it.isNotBlank() } ?: return
        val headers = message.optJSONObject("headers")?.let { h -> h.keys().asSequence().associateWith { h.optString(it) } }?.takeIf { it.isNotEmpty() }
        val season = message.optInt("season", -1).takeIf { it >= 0 }
        val episode = message.optInt("episode", -1).takeIf { it >= 0 }
        val title = message.optString("title").ifBlank { "Video" }
        val route = Screen.Player.createRoute(
            streamUrl = url,
            title = title,
            streamName = message.optString("streamName").ifBlank { null },
            headers = headers,
            contentId = message.optString("contentId").ifBlank { null },
            contentType = message.optString("contentType").ifBlank { null },
            contentName = message.optString("contentName").ifBlank { null },
            poster = message.optString("poster").ifBlank { null },
            backdrop = message.optString("backdrop").ifBlank { null },
            logo = message.optString("logo").ifBlank { null },
            videoId = message.optString("videoId").ifBlank { null },
            season = season,
            episode = episode,
            episodeTitle = message.optString("episodeTitle").ifBlank { null },
            returnToHomeOnBack = false,
            addonName = message.optString("addonName").ifBlank { null },
            contentLanguage = message.optString("contentLanguage").ifBlank { null },
        )
        pendingStartMs = message.optLong("positionMs", 0L).takeIf { it > 5_000L }
        pendingTitle = title
        pendingSince = SystemClock.elapsedRealtime()
        Log.i(TAG, "Playing from the Thor: $title (${url.substringBefore('?').takeLast(40)})")
        bringToFront()
        routes.trySend(route)
    }

    /** Opens the app if it isn't on screen (it is when it's the TV's home screen). */
    private fun bringToFront() {
        val context = app ?: return
        if (resumed?.get() != null) return
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: context.packageManager.getLeanbackLaunchIntentForPackage(context.packageName)
            ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { context.startActivity(launch) }.onFailure { Log.w(TAG, "Couldn't bring the app forward", it) }
    }

    private fun command(client: Client, message: JSONObject) {
        val vm = player
        val c = message.optString("c")
        if (c == "volume") { volume(message); return }
        // Protocol 2: each command names the session it's for and is numbered; apply it once, confirm it.
        val session = message.optString("s").takeIf { it.isNotBlank() }
        val seq = if (message.has("q")) message.optLong("q") else null
        val verdict = sessions.check(client.deviceId, session, seq)
        fun ack(ok: Boolean, why: String? = null) {
            if (seq != null) client.send(JSONObject().put("t", "ack").put("s", session).put("q", seq).put("ok", ok).apply { why?.let { put("why", it) } })
        }
        when (verdict) {
            com.nuvio.thorlink.SessionGuard.Verdict.Stale -> { ack(false, "stale"); return }
            com.nuvio.thorlink.SessionGuard.Verdict.Repeat -> { ack(true); return }
            else -> Unit
        }
        if (c == "stop") { closePlayer.trySend(Unit); ack(true); return }
        if (vm == null) { ack(false, "closed"); return }
        val state = vm.controller.uiState.value
        val event: PlayerEvent? = when (c) {
            "toggle" -> PlayerEvent.OnPlayPause
            "play" -> PlayerEvent.OnPlayPause.takeIf { !state.isPlaying }
            "pause" -> PlayerEvent.OnPlayPause.takeIf { state.isPlaying }
            "seekTo" -> PlayerEvent.OnSeekTo(message.optLong("ms").coerceAtLeast(0L))
            "seekBy" -> PlayerEvent.OnSeekBy(message.optLong("ms"))
            "audio" -> PlayerEvent.OnSelectAudioTrack(message.optInt("index"))
            "subtitle" -> PlayerEvent.OnSelectSubtitleTrack(message.optInt("index"))
            "subtitleOff" -> PlayerEvent.OnDisableSubtitles
            "addonSubtitle" -> state.addonSubtitles.firstOrNull { it.id == message.optString("id") }?.let { PlayerEvent.OnSelectAddonSubtitle(it) }
            "subtitleDelay" -> PlayerEvent.OnAdjustSubtitleDelay(message.optInt("deltaMs"), showOverlay = true)
            "subtitleSize" -> PlayerEvent.OnSetSubtitleSize(message.optInt("size"))
            "speed" -> PlayerEvent.OnSetPlaybackSpeed(message.optDouble("rate", 1.0).toFloat())
            "skip" -> PlayerEvent.OnSkipIntro
            "next" -> PlayerEvent.OnPlayNextEpisode
            "sources" -> PlayerEvent.OnShowSourcesPanel
            "episodes" -> PlayerEvent.OnShowEpisodesPanel
            "episode" -> {
                val id = message.optString("videoId")
                val video = state.episodesAll.firstOrNull { it.id == id } ?: state.episodes.firstOrNull { it.id == id }
                if (video != null) PlayerEvent.OnEpisodeSelected(video, manualSelection = false) else PlayerEvent.OnShowEpisodesPanel
            }
            else -> null
        }
        val ok = event?.let { runCatching { vm.onEvent(it) }.onFailure { e -> Log.w(TAG, "Command $c failed", e) }.isSuccess } ?: (c == "play" || c == "pause")
        ack(ok)
    }

    // ---------------------------------------------------------------- volume (the Shield's, which HDMI-CEC passes to the TV)

    private fun audio(): AudioManager? = app?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private fun volume(message: JSONObject) {
        val manager = audio() ?: return
        val stream = AudioManager.STREAM_MUSIC
        when {
            message.has("steps") -> {
                val steps = message.optInt("steps")
                val direction = if (steps > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                repeat(kotlin.math.abs(steps).coerceAtMost(15)) { manager.adjustStreamVolume(stream, direction, AudioManager.FLAG_SHOW_UI) }
            }
            message.has("mute") -> manager.adjustStreamVolume(
                stream,
                if (message.optBoolean("mute")) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
                AudioManager.FLAG_SHOW_UI,
            )
            message.has("level") && !manager.isVolumeFixed -> {
                val max = manager.getStreamMaxVolume(stream)
                manager.setStreamVolume(stream, (message.optDouble("level") * max).toInt().coerceIn(0, max), AudioManager.FLAG_SHOW_UI)
            }
        }
        main.postDelayed({ sendVolume() }, 300)
    }

    private fun sendVolume() {
        val manager = audio() ?: return
        val stream = AudioManager.STREAM_MUSIC
        val fixed = manager.isVolumeFixed
        val max = manager.getStreamMaxVolume(stream).coerceAtLeast(1)
        broadcast(
            JSONObject()
                .put("t", "volume")
                .put("fixed", fixed)
                .put("level", if (fixed) -1.0 else manager.getStreamVolume(stream).toDouble() / max)
                .put("muted", runCatching { manager.isStreamMute(stream) }.getOrDefault(false)),
        )
    }

    // ---------------------------------------------------------------- status

    private fun timeline() = player?.controller?.playbackTimeline?.value

    private fun onPlayerState(state: PlayerUiState) {
        val vm = player
        val key = "${System.identityHashCode(vm)}|${state.currentVideoId ?: state.title}"
        if (vm != null && key != sessionKey && (state.currentVideoId != null || state.title.isNotBlank())) {
            sessionKey = key
            sessions.begin(sessionSalt)
            // The first video of a Thor's play belongs to that request; later episodes don't.
            sessionReq = handoff?.req?.takeIf { sessionReqFresh }
            sessionReqFresh = false
        }
        answerHandoff(state)
        // Start where the Thor was, once the video is ready.
        val start = pendingStartMs
        val time = timeline()
        if (start != null && time != null && time.duration > 0 && !state.isBuffering) {
            pendingStartMs = null
            if (kotlin.math.abs(time.currentPosition - start) > 4_000L && start < time.duration - 5_000L) {
                player?.onEvent(PlayerEvent.OnSeekTo(start))
            }
        }
        if (start != null && SystemClock.elapsedRealtime() - pendingSince > 120_000L) pendingStartMs = null
        sendStatus(state, force = false)
    }

    /** Tells the Thor its play worked (or didn't), then brings audio, captions and speed in line with its ticket. */
    private fun answerHandoff(state: PlayerUiState) {
        val h = handoff ?: return
        if (!h.playerSeen) return
        val vm = player ?: return
        val now = SystemClock.elapsedRealtime()
        val client = clients.firstOrNull { it.key == h.clientKey }
        val time = timeline()
        if (!h.answered) {
            val ready = time != null && time.duration > 0 && !state.isBuffering && pendingStartMs == null
            when {
                state.error != null -> {
                    h.answered = true
                    client?.send(JSONObject().put("t", "playFailed").put("req", h.req).put("why", state.error))
                }
                ready && (state.isPlaying || h.ticket?.playing == false) -> {
                    h.answered = true
                    if (h.ticket?.playing == false && state.isPlaying) runCatching { vm.onEvent(PlayerEvent.OnPlayPause) }
                    val reply = JSONObject().put("t", "playing").put("req", h.req).put("s", sessions.session)
                    com.nuvio.tv.thor.link.TvTickets.from(vm)?.let { reply.put("ticket", JSONObject(it.toJson().toString())) }
                    client?.send(reply)
                }
                now - h.sinceMs > 45_000L -> {
                    h.answered = true
                    client?.send(JSONObject().put("t", "playFailed").put("req", h.req).put("why", "it took too long to start"))
                }
            }
        }
        val ticket = h.ticket
        if (!h.applied && ticket != null && time != null && time.duration > 0) {
            if (com.nuvio.tv.thor.link.TvTickets.apply(vm, ticket, now - h.sinceMs)) h.applied = true
        }
        if (h.answered && (h.applied || ticket == null)) handoff = null
    }

    private fun sendStatus(state: PlayerUiState, force: Boolean) {
        if (clients.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        val key = listOf(
            state.title, state.currentVideoId, state.isPlaying, state.isBuffering, state.playbackEnded, (timeline()?.duration ?: 0L) / 1000,
            state.selectedAudioTrackIndex, state.selectedSubtitleTrackIndex, state.selectedAddonSubtitle?.id,
            state.audioTracks.size, state.subtitleTracks.size, state.addonSubtitles.size, state.activeSkipInterval?.type,
            state.skipIntervalDismissed, state.nextEpisode?.videoId, state.playbackSpeed,
        ).joinToString("|")
        if (!force && key == lastStatusKey && now - lastStatusAt < 1_000L) return
        lastStatusKey = key
        lastStatusAt = now
        val skip = state.activeSkipInterval?.takeIf { !state.skipIntervalDismissed }
        val message = JSONObject()
            .put("t", "status")
            .put("title", state.title)
            .put("contentName", state.contentName ?: "")
            .put("videoId", state.currentVideoId ?: "")
            .put("season", state.currentSeason ?: -1)
            .put("episode", state.currentEpisode ?: -1)
            .put("pos", timeline()?.currentPosition ?: 0L)
            .put("dur", timeline()?.duration ?: 0L)
            .put("playing", state.isPlaying)
            .put("buffering", state.isBuffering)
            .put("ended", state.playbackEnded)
            .put("live", state.isLive || timeline()?.isLive == true)
            .put("speed", state.playbackSpeed.toDouble())
            .put("stream", state.currentStreamName ?: "")
            .apply {
                sessions.session?.let { put("s", it) }
                sessionReq?.let { put("req", it) }
                player?.let { vm -> com.nuvio.tv.thor.link.TvTickets.from(vm)?.let { put("ticket", JSONObject(it.toJson().toString())) } }
            }
            .put("audio", JSONArray().apply {
                state.audioTracks.forEach { track ->
                    put(JSONObject().put("i", track.index).put("name", track.name).put("lang", track.language ?: "")
                        .put("sel", track.index == state.selectedAudioTrackIndex || track.isSelected))
                }
            })
            .put("subs", JSONArray().apply {
                state.subtitleTracks.forEach { track ->
                    put(JSONObject().put("i", track.index).put("name", track.name).put("lang", track.language ?: "")
                        .put("sel", state.selectedAddonSubtitle == null && track.index == state.selectedSubtitleTrackIndex))
                }
            })
            .put("addonSubs", JSONArray().apply {
                state.addonSubtitles.take(40).forEach { sub ->
                    put(JSONObject().put("id", sub.id).put("name", sub.label ?: sub.getDisplayLanguage()).put("lang", sub.lang)
                        .put("addon", sub.addonName).put("sel", state.selectedAddonSubtitle?.id == sub.id))
                }
            })
        skip?.let { message.put("skip", skipLabel(it.type)).put("skipStart", (it.startTime * 1000).toLong()).put("skipEnd", (it.endTime * 1000).toLong()) }
        state.nextEpisode?.let { next -> message.put("next", "S${next.season} · E${next.episode}  ${next.title}".trim()) }
        broadcast(message)
    }

    /** Position updates between status changes (cheap: every half second while someone listens). */
    private val positionTick = object : Runnable {
        override fun run() {
            val state = player?.controller?.uiState?.value
            val time = timeline()
            if (state != null && time != null) {
                runCatching {
                    com.nuvio.tv.thor.avatar.AvatarStore.onPlayback(
                        playing = state.isPlaying && !state.isBuffering,
                        key = state.currentVideoId ?: state.title.takeIf { it.isNotBlank() },
                        positionMs = time.currentPosition,
                        durationMs = time.duration,
                        ended = state.playbackEnded,
                        isEpisode = state.currentSeason != null && state.currentEpisode != null,
                        showKey = if (state.currentSeason != null) (state.contentName ?: state.title) else null,
                    )
                }
            }
            if (state != null && time != null && clients.isNotEmpty()) {
                broadcast(JSONObject().put("t", "pos").put("pos", time.currentPosition).put("dur", time.duration).put("playing", state.isPlaying))
            }
            main.postDelayed(this, 500L)
        }
    }

    init {
        main.postDelayed(positionTick, 1_000L)
    }

    /** The avatar and progress, for the Thor (shown on its screens). */
    private fun me(): JSONObject = com.nuvio.tv.thor.avatar.AvatarStore.publicJson().put("t", "me")

    /** The party chat, for the Thor: every message, and the party and settings when they change. */
    fun onChatMessage(message: com.nuvio.tv.thor.chat.PartyChat.Message) {
        if (clients.isEmpty()) return
        val json = com.nuvio.tv.thor.chat.PartyChat.messageJson(message).put("t", "chat")
        main.post { broadcast(json) }
    }

    fun onChatChanged() {
        if (clients.isEmpty()) return
        val json = com.nuvio.tv.thor.chat.PartyChat.stateJson(Long.MAX_VALUE).put("t", "chatState")
        main.post { broadcast(json) }
    }

    fun onUnlock(title: String, subtitle: String, cred: Int, level: Int?) {
        if (clients.isEmpty()) return
        val message = JSONObject().put("t", "unlock").put("title", title).put("subtitle", subtitle).put("cred", cred).put("level", level ?: -1)
        main.post { broadcast(message) }
    }

    fun onAvatarChanged() {
        if (clients.isEmpty()) return
        main.post { broadcast(me()) }
    }

    private fun skipLabel(type: String): String = when (type.lowercase()) {
        "intro", "op", "mixed-op" -> "Skip intro"
        "outro", "ed", "mixed-ed", "credits", "movie-credits", "ending" -> "Skip credits"
        "recap" -> "Skip recap"
        else -> "Skip"
    }

    // ---------------------------------------------------------------- the picture

    private var framesRunning = false
    private var mini: Bitmap? = null

    private fun startFrames() {
        if (framesRunning) return
        framesRunning = true
        main.post(frameTick)
    }

    /** A tiny copy of the picture about 12 times a second for the Thor's lights, only while someone wants it. */
    private val frameTick = object : Runnable {
        override fun run() {
            val wanted = player != null && clients.any { it.miniFrames }
            if (!wanted) {
                framesRunning = false
                return
            }
            val target = mini ?: Bitmap.createBitmap(MINI_W, MINI_H, Bitmap.Config.ARGB_8888).also { mini = it }
            copyVideo(target) { ok ->
                if (ok) {
                    val pixels = IntArray(MINI_W * MINI_H)
                    target.getPixels(pixels, 0, MINI_W, 0, 0, MINI_W, MINI_H)
                    val rgb = ByteArray(pixels.size * 3)
                    pixels.forEachIndexed { i, p ->
                        rgb[i * 3] = (p shr 16).toByte()
                        rgb[i * 3 + 1] = (p shr 8).toByte()
                        rgb[i * 3 + 2] = p.toByte()
                    }
                    val message = JSONObject().put("t", "mini").put("w", MINI_W).put("h", MINI_H)
                        .put("rgb", Base64.encodeToString(rgb, Base64.NO_WRAP))
                    clients.filter { it.miniFrames }.forEach { it.send(message) }
                }
                main.postDelayed(this, 80L)
            }
        }
    }

    /** A snapshot of the picture for recognising faces on the Thor. */
    private fun snapshot(client: Client, width: Int) {
        val w = width.coerceIn(160, 960)
        val target = Bitmap.createBitmap(w, w * 9 / 16, Bitmap.Config.ARGB_8888)
        copyVideo(target) { ok ->
            if (!ok) {
                client.send(JSONObject().put("t", "snapshot").put("ok", false))
                target.recycle()
                return@copyVideo
            }
            io.execute {
                val out = ByteArrayOutputStream()
                target.compress(Bitmap.CompressFormat.JPEG, 75, out)
                target.recycle()
                client.send(JSONObject().put("t", "snapshot").put("ok", true).put("jpg", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)))
            }
        }
    }

    private fun copyVideo(target: Bitmap, done: (Boolean) -> Unit) {
        val root = resumed?.get()?.window?.decorView
        val video = root?.let { biggestVideo(it) }
        when (video) {
            is TextureView -> done(runCatching { video.getBitmap(target); true }.getOrDefault(false))
            is SurfaceView -> {
                if (video.holder.surface?.isValid != true) { done(false); return }
                runCatching { PixelCopy.request(video, target, { result -> done(result == PixelCopy.SUCCESS) }, frames) }
                    .onFailure { done(false) }
            }
            else -> done(false)
        }
    }

    private fun biggestVideo(root: View): View? {
        var best: View? = null
        var bestArea = 0
        fun walk(view: View) {
            if (view.visibility != View.VISIBLE) return
            if ((view is SurfaceView || view is TextureView) && view.width * view.height > bestArea) {
                best = view
                bestArea = view.width * view.height
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(root)
        return best
    }

    private fun toast(text: String) {
        val context = app ?: return
        main.post { runCatching { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() } }
    }

    @Suppress("unused")
    private fun localAddress(): String? = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()
}
