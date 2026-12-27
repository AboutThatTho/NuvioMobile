package com.nuvio.tv.core.tvlink

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.SystemClock
import com.nuvio.tv.MainActivity
import com.nuvio.tv.core.launcher.AndroidButtonActionPlatformBridge
import com.nuvio.tv.core.launcher.ButtonAction
import com.nuvio.tv.core.media.NowPlaying
import com.nuvio.tv.core.player.WatchQueue
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.livetv.sports.SportsEntryPoint
import com.nuvio.tv.livetv.ui.LiveTvFullscreen
import com.nuvio.tv.livetv.ui.LiveTvPip
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The film, show or nuTube video playing in Nuvio's player, for the phone's remote ([TvLinkPlayerHook]). */
internal interface WatchedOnTv {
    fun state(): TvState
    fun setPaused(paused: Boolean)
    fun skip(forward: Boolean)
}

/**
 * The TV's end of the phone link: phones on the same Wi-Fi find this TV, play on it and are its remote, once the person
 * at the TV has let them in. Nothing to set up: it listens from the first time Nuvio opens until its process ends.
 */
internal object TvLinkHost : TvLinkOwner {
    const val SERVICE = "_nuvio-tv._tcp."
    private const val PREFS = "phone_tv_link"

    /** A phone waiting for an answer on the TV. */
    class Asking(val name: String, val code: String) { internal val answer = CompletableDeferred<Boolean>() }
    /** What a phone asked to play, until the app's pages take it ([TvLinkEffect]). Old ones are dropped. */
    class Wanted(val what: PlayOnTvRequest, private val at: Long = SystemClock.elapsedRealtime()) {
        fun isFresh() = SystemClock.elapsedRealtime() - at < 60_000L
    }

    val asking = MutableStateFlow<Asking?>(null)
    val wanted = MutableStateFlow<Wanted?>(null)
    var player: WatchedOnTv? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val keys = TvKeyPresses(onHome = { AndroidButtonActionPlatformBridge(context).startNuvioWithAction(ButtonAction.GoToTopOfHome) })
    private lateinit var context: Context
    private lateinit var known: KnownDevices
    private var server: TvLinkServer? = null
    private var advert: NsdManager.RegistrationListener? = null
    private var watching: Job? = null
    /** After a no, nobody is asked for a while: a neighbour's phone can't keep putting the question up. */
    private var quietUntil = 0L

    override lateinit var name: String
    override val state = MutableStateFlow(TvState())

    fun start(appContext: Context) {
        if (::context.isInitialized) return
        context = appContext.applicationContext
        name = deviceName(context)
        scope.launch {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            server = withContext(Dispatchers.IO) {
                known = KnownDevices(prefs)
                val identity = TvLinkIdentity.ofThisDevice() ?: return@withContext null
                runCatching { TvLinkServer(identity, this@TvLinkHost, prefs.getInt("port", 0)) }.getOrNull()?.also { prefs.edit().putInt("port", it.port).apply() }
                    ?.let { it to identity.fingerprint }
            }?.let { (made, key) -> advertise(made.port, key); made }
        }
    }

    /** Tells phones on the network that this TV is here, again on each network it joins. */
    private fun advertise(port: Int, key: String) {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return
        fun register() {
            advert?.let { runCatching { nsd.unregisterService(it) } }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) = Unit
                override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = Unit
            }
            advert = listener
            val info = NsdServiceInfo().apply {
                serviceName = name
                serviceType = SERVICE
                setPort(port)
                setAttribute("id", key.take(TV_ID))
            }
            runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
        }
        runCatching {
            context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { scope.launch { register() } }
            })
        }.onFailure { register() }
    }

    override fun knows(phone: String) = known.name(phone) != null

    override suspend fun cannotAsk(): Refusal? = withContext(Dispatchers.Main) {
        when {
            asking.value != null -> Refusal.BUSY
            SystemClock.elapsedRealtime() < quietUntil -> Refusal.DENIED
            !inFront() -> Refusal.NOT_OPEN
            else -> null
        }
    }

    override suspend fun ask(phone: String, name: String, code: String): Boolean {
        val question = Asking(name, code)
        if (!asking.compareAndSet(null, question)) return false
        val yes = try { withTimeoutOrNull(TvLinkClient.ASK_MS) { question.answer.await() } } finally { asking.compareAndSet(question, null) }
        if (yes == true) known.remember(phone, name)
        if (yes == false) quietUntil = SystemClock.elapsedRealtime() + 60_000L
        return yes == true
    }

    fun answer(yes: Boolean) { asking.value?.answer?.complete(yes) }

    private val phones = mutableListOf<String>()

    override fun connected(phone: String) {
        known.used(phone)
        scope.launch {
            phones += phone
            if (watching?.isActive != true) watching = scope.launch {
                while (isActive) { tell(); delay(1_000) }
            }
        }
    }

    override fun left(phone: String) {
        scope.launch {
            keys.left(phone)
            phones -= phone
            if (phones.isEmpty()) watching?.cancel()
        }
    }

    override fun act(phone: String, message: PhoneSays) {
        scope.launch {
            when (message) {
                is PhoneSays.Key -> return@launch keys.press(phone, message.key, message.phase)
                is PhoneSays.Play -> {
                    wanted.value = Wanted(message.what)
                    if (!inFront()) bringUp()
                }
                is PhoneSays.Queue -> if (message.add) WatchQueue.add(message.title) else WatchQueue.remove(message.title)
                is PhoneSays.Pause -> pause(message.paused)
                is PhoneSays.Skip -> player?.skip(message.forward) ?: if (message.forward) NowPlaying.skipNext() else NowPlaying.skipPrevious()
                else -> return@launch
            }
            tell()
        }
    }

    private fun tell() {
        state.value = look().copy(queue = WatchQueue.items.value.map { it.copy(poster = null, backdrop = null, logo = null) })
    }

    private fun inFront() = TvKeyPresses.focusedWindow() != null

    private fun bringUp() {
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
        }
    }

    /** Live TV's player while a channel is what is being watched, not only waiting behind another page. */
    private fun liveTv(): LiveTvPlaybackController? {
        if (!LiveTvFullscreen.active.value && !LiveTvPip.active.value && com.nuvio.tv.youtube.NuTubeBackground.currentRoute != com.nuvio.tv.ui.navigation.Screen.LiveTv.route) return null
        return EntryPointAccessors.fromApplication(context, SportsEntryPoint::class.java).sportsPlayback().takeIf { it.playingChannel != null }
    }

    private fun pause(paused: Boolean) {
        player?.let { return it.setPaused(paused) }
        liveTv()?.let { return it.setPaused(paused) }
        if (heard()?.isPlaying == paused) NowPlaying.playPause()
    }

    private fun look(): TvState {
        val front = inFront()
        player?.let { return it.state().copy(inFront = front) }
        liveTv()?.let { live ->
            return TvState(live.playingChannel?.name.orEmpty(), live.state.value.catchupTitle.orEmpty(), TvState.Kind.LIVE, playing = !live.state.value.userPaused, inFront = front)
        }
        val music = heard() ?: return TvState(inFront = front)
        return TvState(music.title, music.subtitle, TvState.Kind.MUSIC, music.isPlaying, canSkip = music.canSkipNext, inFront = front)
    }

    /** Music, or another app's sound or video, playing or just paused. */
    private fun heard() = NowPlaying.current.value?.takeIf { it.isPlaying } ?: NowPlaying.card.value
}

/** How much of a TV's key it shows on the network, so a phone knows a TV it met before. */
internal const val TV_ID = 16
