package com.nuvio.tv.core.tvlink

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.PowerManager
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nuvio.tv.MainActivity
import com.nuvio.tv.R
import com.nuvio.tv.core.deeplink.AreaLink.Area
import com.nuvio.tv.core.launcher.AndroidButtonActionPlatformBridge
import com.nuvio.tv.core.launcher.ButtonAction
import com.nuvio.tv.core.launcher.LauncherInFront
import com.nuvio.tv.core.media.NowPlaying
import com.nuvio.tv.core.media.NowPlayingSource
import com.nuvio.tv.core.player.WatchQueue
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.livetv.sports.SportsEntryPoint
import com.nuvio.tv.livetv.sports.SportsEventCodec
import com.nuvio.tv.livetv.sports.SportsLive
import com.nuvio.tv.livetv.ui.LiveTvFullscreen
import com.nuvio.tv.livetv.ui.LiveTvPip
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge
import com.nuvio.tv.music.InAppMusic
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.youtube.NuTubeBackground
import com.nuvio.tv.youtube.NuTubeQueue
import com.nuvio.tv.youtube.toItem
import com.nuvio.tv.youtube.toWaiting
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The film, show or nuTube video playing in Nuvio's player, for the phone's remote ([TvLinkPlayerHook]). */
internal interface WatchedOnTv {
    fun state(): TvState
    fun setPaused(paused: Boolean)
    fun skip(forward: Boolean)
    fun seekTo(positionMs: Long)
    /** The sound or subtitles with this id ([OnTvFilm]). */
    fun choose(audio: Boolean, id: String)
    /** What plays and where it is, to go on with on another screen; null for what only this device has. */
    fun request(): PlayOnTvRequest?
    /** Closes the player: it plays on another screen now. */
    fun leave()
}

/** The playlist a nuTube video on the TV is from ([com.nuvio.tv.youtube.TvLinkPlaylistHook]). */
internal interface PlaylistOnTv {
    /** What plays after the video that is on. */
    fun rest(): List<WaitingVideo>
    /** Plays one of them, staying in the playlist. False for another video. */
    fun play(id: String): Boolean
}

/**
 * The TV's end of the phone link: phones on the same Wi-Fi find this TV, play on it and are its remote, once the person
 * at the TV has let them in. Nothing to set up: it listens from the first time Nuvio opens until its process ends.
 */
internal object TvLinkHost : TvLinkOwner {
    const val SERVICE = "_nuvio-tv._tcp."
    private const val PREFS = "phone_tv_link"

    /** A phone waiting for an answer on the TV. */
    class Asking(val phone: String, val name: String, val code: String) { internal val answer = CompletableDeferred<Answer>() }
    /** [NOT_NOW]: the question was closed, which refuses nobody. */
    enum class Answer { ALLOW, DONT_ALLOW, NOT_NOW }
    /** What a phone asked to play, until the app's pages take it ([TvLinkEffect]). Old ones are dropped. */
    class Wanted(val what: PlayOnTvRequest, private val at: Long = SystemClock.elapsedRealtime()) {
        fun isFresh() = SystemClock.elapsedRealtime() - at < 60_000L
    }

    val asking = MutableStateFlow<Asking?>(null)
    val wanted = MutableStateFlow<Wanted?>(null)
    var player by mutableStateOf<WatchedOnTv?>(null)
    var playlist: PlaylistOnTv? = null
    /** The open search page, which shows what a phone types. */
    var typing: ((String) -> Unit)? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val keys = TvKeyPresses(onHome = { AndroidButtonActionPlatformBridge(context).startNuvioWithAction(ButtonAction.GoToTopOfHome) })
    private lateinit var context: Context
    private lateinit var known: KnownDevices
    private var server: TvLinkServer? = null
    private var advert: NsdManager.RegistrationListener? = null
    private var watching: Job? = null
    private val searches by lazy { TvSearches(context, scope) }
    /** The phone last told Don't Allow, and when it may be asked about again: at once the first time, in case that was a slip; after that not for a while, so a neighbour's phone can't keep putting the question up. */
    private var denied: Pair<String, Long>? = null

    override lateinit var name: String
    override val state = MutableStateFlow(TvState())
    override val awake: Boolean get() = context.getSystemService(PowerManager::class.java)?.isInteractive != false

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

    /** Tells phones on the network that this TV is here, again on each network it joins, and for as long as it isn't in standby. */
    private fun advertise(port: Int, key: String) {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return
        fun register(tries: Int = 5) {
            advert?.let { runCatching { nsd.unregisterService(it) } }
            advert = null
            if (!LauncherInFront.screenIsOn.value) return
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) {
                    val failed = this
                    scope.launch {
                        delay(5_000L)
                        if (advert === failed && tries > 0) { advert = null; register(tries - 1) }
                    }
                }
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
        scope.launch { LauncherInFront.screenIsOn.drop(1).collect { register() } }
    }

    override fun knows(phone: String) = known.name(phone) != null

    override suspend fun cannotAsk(phone: String): Refusal? = withContext(Dispatchers.Main) {
        // The same phone tries again: its question from before has nobody waiting for it any more.
        asking.value?.takeIf { it.phone == phone }?.let { old ->
            old.answer.complete(Answer.NOT_NOW)
            asking.compareAndSet(old, null)
        }
        when {
            asking.value != null -> Refusal.BUSY
            denied.let { it?.first == phone && SystemClock.elapsedRealtime() < it.second } -> Refusal.DENIED
            !inFront() -> Refusal.NOT_OPEN
            else -> null
        }
    }

    override suspend fun ask(phone: String, name: String, code: String): Refusal? {
        val question = Asking(phone, name, code)
        if (!asking.compareAndSet(null, question)) return Refusal.BUSY
        val answer = try { withTimeoutOrNull(TvLinkClient.ASK_MS) { question.answer.await() } } finally { asking.compareAndSet(question, null) }
        return withContext(Dispatchers.Main) {
            when (answer) {
                Answer.ALLOW -> { denied = null; known.remember(phone, name); null }
                Answer.DONT_ALLOW -> { denied = phone to (if (denied?.first == phone) SystemClock.elapsedRealtime() + 60_000L else 0L); Refusal.DENIED }
                Answer.NOT_NOW, null -> Refusal.NOT_NOW
            }
        }
    }

    fun answer(answer: Answer) { asking.value?.answer?.complete(answer) }

    private val phones = mutableListOf<String>()
    private var given: GivenVideo? = null
    private val _canGive = MutableStateFlow(false)
    /** A phone is connected that could go on with the video. */
    val canGive = _canGive.asStateFlow()

    /** Hands the video that plays to the phone used last. It closes here once that phone has it. */
    fun giveToPhone() {
        val player = player ?: return
        val what = player.request() ?: return
        val giving = GivenVideo(SystemClock.elapsedRealtime(), phones.lastOrNull() ?: return, what)
        given = giving
        player.setPaused(true)
        scope.launch {
            tell()
            delay(TAKE_MS)
            if (given !== giving) return@launch // This very one: two in the same millisecond are equal
            given = null
            player.setPaused(false)
            tell()
            Toast.makeText(context, context.getString(R.string.tv_link_open_on_phone), Toast.LENGTH_LONG).show()
        }
    }

    override fun connected(phone: String) {
        known.used(phone)
        scope.launch {
            phones += phone
            _canGive.value = true
            if (watching?.isActive != true) watching = scope.launch {
                launch { searches.watch() }
                while (isActive) { tell(); delay(1_000) }
            }
        }
    }

    override fun left(phone: String) {
        scope.launch {
            keys.left(phone)
            phones -= phone
            _canGive.value = phones.isNotEmpty()
            if (phones.isEmpty()) watching?.cancel()
        }
    }

    override fun act(phone: String, message: PhoneSays) {
        scope.launch {
            if (phones.remove(phone)) phones += phone // The one used last
            if (!awake && (message is PhoneSays.Play || message is PhoneSays.Key)) {
                wake()
                if (message is PhoneSays.Key) return@launch // As on the TV's own remote, the first press only wakes it
            }
            when (message) {
                is PhoneSays.Key -> return@launch keys.press(phone, message.key, message.phase)
                is PhoneSays.Play -> if (message.what.kind != PlayOnTvRequest.Kind.NUTUBE || message.what.movedAtMs >= 0L || !inFront() || playlist?.play(message.what.id) != true) {
                    open(message.what)
                }
                is PhoneSays.Type -> return@launch typing?.invoke(message.words) ?: Unit
                is PhoneSays.Search -> {
                    open(PlayOnTvRequest(PlayOnTvRequest.Kind.SEARCH, name = message.words, type = message.area.name))
                    searches.searched(message.area)
                }
                // Only while Nuvio is in front: connecting doesn't take the screen from another app.
                is PhoneSays.Page -> if (inFront()) open(PlayOnTvRequest(PlayOnTvRequest.Kind.PAGE, id = message.route))
                is PhoneSays.Party -> party(message)
                is PhoneSays.Took -> if (given?.number == message.number) {
                    given = null
                    player?.leave()
                }
                is PhoneSays.Queue -> if (message.add) WatchQueue.add(message.title) else WatchQueue.remove(message.title)
                is PhoneSays.Pause -> pause(message.paused)
                is PhoneSays.Seek -> player?.seekTo(message.positionMs) ?: ownAudio()?.let { InAppMusic.seekTo(message.positionMs) }
                is PhoneSays.Choose -> player?.choose(message.audio, message.id)
                is PhoneSays.Video -> message.video.toItem().let { video ->
                    when (message.place) {
                        QueuePlace.NEXT -> NuTubeQueue.playNext(video)
                        QueuePlace.LAST -> NuTubeQueue.add(video)
                        QueuePlace.OUT -> NuTubeQueue.remove(video.videoId)
                    }
                }
                is PhoneSays.QueueSong -> InAppMusic.queue(context, message.song.toSong(), message.next)
                is PhoneSays.PickSong -> InAppMusic.pick(message.id, message.at, message.remove)
                is PhoneSays.Skip -> player?.skip(message.forward) ?: if (message.forward) NowPlaying.skipNext() else NowPlaying.skipPrevious()
                else -> return@launch
            }
            tell()
        }
    }

    private suspend fun party(message: PhoneSays.Party) {
        if (message.change != PartyChange.START) return InAppMusic.changeParty(message.change, message.id)
        InAppMusic.startParty(context)
        // Its page shows the code to scan on the big screen too.
        if (inFront()) open(PlayOnTvRequest(PlayOnTvRequest.Kind.PAGE, id = Screen.Music.route, type = PARTY))
    }

    private fun open(what: PlayOnTvRequest) {
        wanted.value = Wanted(what)
        if (!inFront()) bringUp()
    }

    /** Where a search would look: in the part of Nuvio that is open. */
    private fun area(now: TvState): Area = when (NuTubeBackground.currentRoute) {
        Screen.YouTube.route -> Area.NUTUBE
        Screen.Music.route -> Area.MUSIC
        Screen.LiveTv.route, Screen.LiveTvPlayer.route -> Area.LIVE_TV
        Screen.Search.route -> if (LiveTvSearchBridge.origin.value == LiveTvSearchBridge.LIVE_TV) Area.LIVE_TV else Area.MAIN
        else -> if (player != null && now.nuTube.isNotEmpty()) Area.NUTUBE else Area.MAIN
    }

    private fun tell() {
        val now = look()
        val area = area(now)
        state.value = now.copy(awake = awake, given = given, search = TvSearch(area, searches.of(area)), party = InAppMusic.party(), queue = WatchQueue.items.value.map { it.copy(poster = null, backdrop = null, logo = null) })
    }

    private fun inFront() = TvKeyPresses.focusedWindow() != null

    @Suppress("DEPRECATION") // The new way needs a page on screen, and there is none in standby
    private fun wake() {
        runCatching {
            context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "nuvio:phone").acquire(1_000L)
        }
    }

    private fun bringUp() {
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
        }
    }

    /** Live TV's player while a channel is what is being watched, not only waiting behind another page. */
    private fun liveTv(): LiveTvPlaybackController? {
        if (!LiveTvFullscreen.active.value && !LiveTvPip.active.value && NuTubeBackground.currentRoute != Screen.LiveTv.route) return null
        return EntryPointAccessors.fromApplication(context, SportsEntryPoint::class.java).sportsPlayback().takeIf { it.playingChannel != null }
    }

    private fun pause(paused: Boolean) {
        player?.let { return it.setPaused(paused) }
        liveTv()?.let { return it.setPaused(paused) }
        if (heard()?.isPlaying == paused) NowPlaying.playPause()
    }

    private fun look(): TvState {
        val front = inFront()
        player?.let { player -> return player.state().let { it.copy(inFront = front, videos = if (it.nuTube.isEmpty()) emptyList() else videosAfter(it.nuTube)) } }
        liveTv()?.let { live ->
            return TvState(live.playingChannel?.name.orEmpty(), live.state.value.catchupTitle.orEmpty(), TvState.Kind.LIVE, playing = !live.state.value.userPaused, inFront = front, game = live.playingChannel?.key?.let(::gameOn))
        }
        val music = heard() ?: return TvState(inFront = front)
        val state = TvState(music.title, music.subtitle, TvState.Kind.MUSIC, music.isPlaying, canSkip = music.canSkipNext, inFront = front)
        val own = ownAudio() ?: return state
        val timed = state.copy(positionMs = InAppMusic.currentPositionMs(), durationMs = own.durationMs, canSeek = own.durationMs > 0L, picture = music.artUrl)
        return when (music.source) {
            NowPlayingSource.NUTUBE -> timed.copy(nuTube = own.song?.videoId.orEmpty(), videos = videosAfter(own.song?.videoId.orEmpty()))
            NowPlayingSource.MUSIC -> timed.copy(
                song = own.song?.videoId.orEmpty(),
                songs = own.upNext.map { WaitingSong(it.videoId, it.title, it.artist, it.thumbnailUrl, InAppMusic.addedBy(it.videoId)) }
            )
            else -> state // A radio station has no end and no queue
        }
    }

    /** Nuvio's own Music player, when that is what is heard. */
    private fun ownAudio() = heard()?.takeIf { it.source != NowPlayingSource.EXTERNAL }?.let { InAppMusic.state.value }

    /** The game that is on a channel. None with Hide Scores on: the page about it is all scores. */
    private fun gameOn(channel: String): OnTvGame? {
        val settings = EntryPointAccessors.fromApplication(context, SportsEntryPoint::class.java).sportsRepository().settings.value
        val game = SportsLive.cardByChannel.value[channel]?.takeIf { settings.inUse && !settings.hideScores && it.away != null && it.home != null } ?: return null
        return OnTvGame(SportsEventCodec.encode(listOf(game)), settings.scoreDelaySeconds * 1_000L)
    }

    private fun videosAfter(id: String): List<WaitingVideo> {
        val queued = NuTubeQueue.items.value.filter { it.videoId != id }.map { it.toWaiting() }
        return (queued + playlist?.rest().orEmpty()).distinctBy { it.id }.take(MOST_VIDEOS)
    }

    /** Music, or another app's sound or video, playing or just paused. */
    private fun heard() = NowPlaying.current.value?.takeIf { it.isPlaying } ?: NowPlaying.card.value
}

private const val MOST_VIDEOS = 40
/** A page of Music to open: its party. */
internal const val PARTY = "party"
/** How long the phone has to open a video handed to it. */
private const val TAKE_MS = 4_000L

/** How much of a TV's key it shows on the network, so a phone knows a TV it met before. */
internal const val TV_ID = 16
