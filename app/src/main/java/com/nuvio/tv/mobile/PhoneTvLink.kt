package com.nuvio.tv.mobile

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Immutable
import com.nuvio.tv.core.tvlink.KnownDevices
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.core.tvlink.Refusal
import com.nuvio.tv.core.tvlink.TV_ID
import com.nuvio.tv.core.tvlink.TvLinkAnswer
import com.nuvio.tv.core.tvlink.TvLinkClient
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.core.tvlink.TvLinkIdentity
import com.nuvio.tv.core.tvlink.TvLinkServer
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.core.tvlink.deviceName
import java.io.Closeable
import java.net.InetSocketAddress
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A TV running Nuvio on this Wi-Fi. [id]: the start of its key. [awake]: false in standby. */
@Immutable
internal data class NearbyTv(val id: String, val name: String, val address: String, val port: Int, val awake: Boolean = true)

/** What the phone knows about the TVs around it and the one it plays on ([PhoneTvLink]). */
@Immutable
internal data class PhoneTvState(
    val tvs: List<NearbyTv> = emptyList(),
    /** The TV picked: being connected to, or [connected]. */
    val tv: NearbyTv? = null,
    val connected: Boolean = false,
    /** The number the TV shows too while it asks. */
    val code: String? = null,
    val problem: Problem? = null,
    val now: TvState = TvState(),
    /** When [now] was heard, to count its position on. */
    val heardAt: Long = 0L,
) {
    enum class Problem { DENIED, NOT_NOW, NOT_OPEN, NO_ANSWER }

    /** There is a TV, in standby or not. */
    val any: Boolean get() = tvs.isNotEmpty() || tv != null
    /** There is one worth room on the screen: a TV in standby waits in More. */
    val anyAwake: Boolean get() = if (tv == null) tvs.any { it.awake } else !connected || now.awake || now.kind != TvState.Kind.NOTHING
}

/** The phone's end of the TV link: finds TVs while the app is open, connects to the one picked, and carries what the remote does. */
internal object PhoneTvLink {
    private const val PREFS = "phone_tv_link"
    /** Coming back to the app within this long, the phone picks up the TV it was on; later it plays by itself again. */
    private const val RETURN_MS = 30 * 60_000L
    private const val TRIES = 4
    private val RESOLVE_AGAIN_MS = longArrayOf(0L, 2_000L, 4_000L, 8_000L, 15_000L, 30_000L)
    private const val TOLD = "told_about_tvs"

    private val _state = MutableStateFlow(PhoneTvState())
    val state: StateFlow<PhoneTvState> = _state.asStateFlow()

    private val _isNew = MutableStateFlow(false)
    /** A TV was found for the first time ever: Home says once what the phone can do with it ([MobileTvFoundCard]). */
    val isNew: StateFlow<Boolean> = _isNew.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var context: Context
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val known by lazy { KnownDevices(prefs) }
    private var client: TvLinkClient? = null
    private var linking: Job? = null
    private var opening: Closeable? = null
    private var finding: Job? = null
    private var search: NsdManager.DiscoveryListener? = null
    private var isOpen = false
    /** The names on the network now, each with its TV once that is known. */
    private val announced = mutableMapOf<String, String?>()
    private val resolving = Mutex()
    private var closedAt = 0L

    /** The app is on screen: look for TVs, and go back to the one it was on. */
    fun appOpened(appContext: Context) {
        context = appContext.applicationContext
        isOpen = true
        look()
        lookAtKnown()
        PhoneBoxLink.follow(context, scope)
        if (closedAt > 0L && SystemClock.elapsedRealtime() - closedAt > RETURN_MS) disconnect()
        closedAt = 0L
        if (_state.value.connected || linking?.isActive == true) return
        scope.launch {
            val last = withContext(Dispatchers.IO) {
                val at = prefs.getLong("on_tv_at", 0L)
                prefs.getString("on_tv", null)?.takeIf { System.currentTimeMillis() - at in 0..RETURN_MS }?.let { key -> known.all()[key]?.let { NearbyTv(key.take(TV_ID), it.name, it.address, it.port) } }
            } ?: return@launch
            // One that was put in standby or turned off meanwhile is left alone. The Wi-Fi may need a moment.
            repeat(TRIES) {
                val awake = isAwake(last)
                if (awake == false || !isOpen || _state.value.tv != null) return@launch
                if (awake == true) return@launch connect(last, quietly = true)
                delay(1_500L)
            }
        }
    }

    fun appClosed() {
        closedAt = SystemClock.elapsedRealtime()
        isOpen = false
        if (_state.value.connected) client?.let { rememberOn(it.tv) }
        finding?.cancel()
        search?.let { runCatching { context.getSystemService(NsdManager::class.java)?.stopServiceDiscovery(it) } }
        search = null
        announced.clear()
    }

    private fun look() {
        if (search != null || !isOpen) return
        val nsd = context.getSystemService(NsdManager::class.java) ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, code: Int) {
                scope.launch { search = null; delay(5_000L); look() }
            }
            override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) { scope.launch { announced(nsd, info) } }
            override fun onServiceLost(info: NsdServiceInfo) { scope.launch { gone(info.serviceName) } }
        }
        search = listener
        runCatching { nsd.discoverServices(TvLinkHost.SERVICE, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { search = null }
    }

    /** Some routers and phones lose the announcements, and a TV in standby makes none: one used before is also looked for where it was. */
    private fun lookAtKnown() {
        finding?.cancel()
        finding = scope.launch {
            val before = withContext(Dispatchers.IO) { known.all() }.filterValues { it.port > 0 }.map { (key, tv) -> NearbyTv(key.take(TV_ID), tv.name, tv.address, tv.port) }
            (_state.value.tvs + before).distinctBy { it.id }.forEach { launch { lookAgain(it) } }
        }
    }

    private suspend fun lookAgain(tv: NearbyTv) {
        val awake = isAwake(tv)
        val listed = _state.value.tvs.firstOrNull { it.id == tv.id }
        when {
            tv.id in announced.values -> Unit // Heard from meanwhile
            awake != null -> found((listed ?: tv).copy(awake = awake))
            listed != null && _state.value.tv?.id != tv.id -> _state.update { s -> s.copy(tvs = s.tvs - listed) }
        }
    }

    /** Null: it isn't there. */
    private suspend fun isAwake(tv: NearbyTv): Boolean? = withContext(Dispatchers.IO) {
        TvLinkIdentity.ofThisDevice()?.let { me -> TvLinkClient.look(me, InetSocketAddress(tv.address, tv.port)) { it.startsWith(tv.id) } }
    }

    /** One TV that can't be found out about mustn't keep the others from the list, so it is asked about again later. */
    private suspend fun announced(nsd: NsdManager, info: NsdServiceInfo) {
        val name = info.serviceName
        announced[name] = null
        for (wait in RESOLVE_AGAIN_MS) {
            delay(wait)
            if (name !in announced) return
            val tv = resolving.withLock { resolve(nsd, info) } ?: continue
            if (name !in announced) return
            announced[name] = tv.id
            return found(tv.copy(awake = isAwake(tv) ?: true))
        }
    }

    /** No longer announced: turned off, or in standby and still answering. */
    private suspend fun gone(name: String) {
        val id = announced.remove(name)
        _state.value.tvs.firstOrNull { it.id == id }?.let { lookAgain(it) }
    }

    private fun found(tv: NearbyTv) {
        if (!prefs.getBoolean(TOLD, false) && known.all().isEmpty()) _isNew.value = true
        _state.update { s -> s.copy(tvs = (s.tvs.filter { it.id != tv.id } + tv).sortedBy { it.name.lowercase() }) }
    }

    /** The card was drawn: it doesn't come back when the app is next started. */
    fun told() = prefs.edit().putBoolean(TOLD, true).apply()

    fun cardAnswered() { _isNew.value = false }

    /** Where a TV is. One at a time: older phones refuse a second question while the first is open. */
    @Suppress("DEPRECATION") // Its replacement needs Android 14
    private suspend fun resolve(nsd: NsdManager, info: NsdServiceInfo): NearbyTv? = withTimeoutOrNull(5_000L) {
        suspendCancellableCoroutine { done ->
            val listener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, code: Int) { if (done.isActive) done.resume(null) }
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val address = info.host?.hostAddress
                    val id = info.attributes["id"]?.let(::String)?.takeIf { it.length == TV_ID }
                    if (done.isActive) done.resume(if (address != null && id != null) NearbyTv(id, info.serviceName, address, info.port) else null)
                }
            }
            if (Build.VERSION.SDK_INT >= 34) done.invokeOnCancellation { runCatching { nsd.stopServiceResolution(listener) } }
            runCatching { nsd.resolveService(info, listener) }.onFailure { if (done.isActive) done.resume(null) }
        }
    }

    /** Connects to [tv]. [quietly]: by itself, so a TV that doesn't answer isn't reported. */
    fun connect(tv: NearbyTv, quietly: Boolean = false) {
        disconnect()
        cardAnswered()
        _state.update { it.copy(tv = tv) }
        linking = scope.launch {
            // One that was on, or is gone back to, is tried a few times: the Wi-Fi may only have dropped for a moment.
            var tries = if (quietly) TRIES else 1
            while (isActive) {
                val answer = withContext(Dispatchers.IO) { open(tv) }
                if (answer is TvLinkAnswer.Connected) {
                    stayOn(tv, answer.link)
                    val asleep = !_state.value.now.awake
                    _state.update { it.copy(connected = false, now = TvState()) }
                    // Put away, the phone lets go; opened again, it comes back by itself ([appOpened]). A TV in standby may turn its Wi-Fi off.
                    if (!isOpen || asleep) { _state.update { it.copy(tv = null) }; return@launch }
                    tries = TRIES
                    continue
                }
                if (answer is TvLinkAnswer.NoAnswer && --tries > 0) { delay(1_500L); continue }
                val problem = when ((answer as? TvLinkAnswer.Refused)?.why) {
                    Refusal.DENIED -> PhoneTvState.Problem.DENIED
                    Refusal.NOT_NOW -> PhoneTvState.Problem.NOT_NOW
                    Refusal.NOT_OPEN -> PhoneTvState.Problem.NOT_OPEN
                    else -> PhoneTvState.Problem.NO_ANSWER
                }
                _state.update { if (quietly) PhoneTvState(tvs = it.tvs) else it.copy(code = null, problem = problem) }
                return@launch
            }
        }
    }

    /** Until the TV is gone. */
    private suspend fun stayOn(tv: NearbyTv, link: TvLinkClient) = coroutineScope {
        client = link
        known.remember(link.tv, link.tvName, tv.address, tv.port)
        rememberOn(link.tv)
        _state.update { it.copy(tv = tv.copy(name = link.tvName), connected = true, code = null) }
        val beat = launch { while (isActive) { delay(TvLinkServer.BEAT_MS); link.send(PhoneSays.Ping) } }
        try {
            withContext(Dispatchers.IO) { link.listen { now -> _state.update { it.copy(now = now, heardAt = SystemClock.elapsedRealtime()) } } }
        } finally {
            beat.cancel()
            link.close()
            client = null
        }
    }

    private fun open(tv: NearbyTv): TvLinkAnswer {
        val identity = TvLinkIdentity.ofThisDevice() ?: return TvLinkAnswer.NoAnswer
        return TvLinkClient.connect(
            identity, InetSocketAddress(tv.address, tv.port), deviceName(context), expected = { it.startsWith(tv.id) },
            onAsk = { code -> _state.update { it.copy(code = code) } }, onSocket = { opening = it },
        )
    }

    /** Stops playing on the TV from here; what plays there plays on. */
    fun disconnect() {
        linking?.cancel()
        linking = null
        opening?.let { socket -> scope.launch(Dispatchers.IO) { runCatching { socket.close() } } }
        opening = null
        client?.close()
        client = null
        prefs.edit().remove("on_tv").apply()
        _state.update { PhoneTvState(tvs = it.tvs) }
    }

    @VisibleForTesting
    fun pretend(state: PhoneTvState) { _state.value = state }

    private fun rememberOn(tv: String) = prefs.edit().putString("on_tv", tv).putLong("on_tv_at", System.currentTimeMillis()).apply()

    /** Whether [key] is this phone's. */
    fun isMe(key: String): Boolean = client?.phone == key

    /** True when the TV was asked to play [what]. */
    fun play(what: PlayOnTvRequest): Boolean = send(PhoneSays.Play(what))

    fun send(message: PhoneSays): Boolean {
        if (!_state.value.connected) return false
        client?.send(message) ?: return false
        return true
    }
}
