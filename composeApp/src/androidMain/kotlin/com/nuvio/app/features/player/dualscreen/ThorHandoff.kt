package com.nuvio.app.features.player.dualscreen

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.nuvio.app.features.player.PlayerLaunch
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.thor.ThorStore
import com.nuvio.thorlink.AudioWish
import com.nuvio.thorlink.HandoffAction
import com.nuvio.thorlink.HandoffMachine
import com.nuvio.thorlink.HandoffState
import com.nuvio.thorlink.LinkProtocol
import com.nuvio.thorlink.LinkTrack
import com.nuvio.thorlink.ResumeTicket
import com.nuvio.thorlink.SubtitleWish
import com.nuvio.thorlink.TicketApply
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.UUID

private const val TAG = "ThorHandoff"

/** Who this Thor is to a TV, the tokens TVs gave it, and the TV it last used. */
internal object ThorLinkIdentity {
    private const val ID_KEY = "thor_link_id"
    private const val TOKENS_KEY = "thor_link_tokens"
    private const val LAST_KEY = "thor_link_last_tv"

    fun deviceId(): String = ThorStore.get(ID_KEY) ?: ("thor-" + UUID.randomUUID().toString()).also { ThorStore.put(ID_KEY, it) }

    private fun tokens(): JSONObject = runCatching { JSONObject(ThorStore.get(TOKENS_KEY) ?: "{}") }.getOrDefault(JSONObject())

    fun token(tvId: String): String? = tokens().optString(tvId).ifBlank { null }

    fun saveToken(tvId: String, token: String) {
        ThorStore.put(TOKENS_KEY, tokens().put(tvId, token).toString())
    }

    fun rememberTv(tv: CastTv) {
        ThorStore.put(LAST_KEY, JSONObject().put("id", tv.id).put("name", tv.name).put("host", tv.host).put("port", tv.port).toString())
    }

    fun lastTv(): CastTv? = runCatching {
        val o = JSONObject(ThorStore.get(LAST_KEY) ?: return null)
        CastTv(o.getString("id"), o.getString("name"), "Nuvio TV Thor · direct link", o.getString("host"), o.getInt("port"), kind = "nuvio")
    }.getOrNull()
}

/**
 * Thor Link 2.0 on the Thor: one player at a time. Sending to the TV pauses the Thor's player and
 * closes it once the TV confirms it's playing (freeing its decoder); taking it back opens the Thor's
 * player from the TV's place and tracks, and stops the TV only once the Thor is playing. The rules live
 * in [HandoffMachine] (shared with the TV and unit tested); this carries out what it decides.
 *
 * Used only with a TV on protocol 2 and while "One player" is on; otherwise ThorCast works as before.
 */
internal object ThorHandoff {
    private val main = Handler(Looper.getMainLooper())

    /** TVs this session has talked to, by id: where to reach them for a quick pause or stop. */
    private val knownTvs = LinkedHashMap<String, CastTv>()

    // The TV may need a while to start a slow source; the Thor stays paused meanwhile, so nothing doubles.
    val machine = HandoffMachine(tvNames = { id -> knownTvs[id]?.name ?: "the TV" }, sendTimeoutMs = 30_000L)

    private val mutableState = MutableStateFlow<HandoffState>(HandoffState.Local)
    /** For the UI: who has the movie (sending, on the TV, coming back, out of touch). */
    val state: StateFlow<HandoffState> = mutableState.asStateFlow()

    /** The Thor's own launch for what it sent, to reopen the same source and settings on take-back. */
    private var sentLaunch: PlayerLaunch? = null

    /** A take-back in progress: the ticket to bring the new player in line with. */
    private var landing: ResumeTicket? = null
    private var landingSince = 0L
    private var landingApplied = false

    fun enabled(): Boolean =
        DualScreenSettings.isOn(DualScreenSettings.Feature.OnePlayer) && ThorLink.supports(LinkProtocol.CAP_HANDOFF)

    /** The TV has the movie and the Thor has let go of its player (the stage stays full size). */
    fun heldByTv(): Boolean = machine.state.let { it is HandoffState.OnTv || it is HandoffState.Detached || it is HandoffState.Moving }

    fun know(tv: CastTv) {
        knownTvs[tv.id] = tv
    }

    // ------------------------------------------------------------------------------------ tickets

    /** Everything about what the Thor is playing, for the TV. */
    fun ticketFor(state: DualScreenPlayerState, url: String, startMs: Long): ResumeTicket {
        val audio = state.audioTracks.firstOrNull { it.selected }
        val sub = state.subtitleTracks.firstOrNull { it.selected }
        return ResumeTicket(
            title = state.title,
            url = url,
            headers = state.streamHeaders,
            contentId = state.metaId,
            contentType = state.metaType,
            contentName = state.title,
            videoId = state.videoId,
            season = state.seasonNumber,
            episode = state.episodeNumber,
            episodeTitle = state.episodeLabel?.substringAfter("  ", "")?.takeIf { it.isNotBlank() },
            poster = state.posterUrl,
            backdrop = state.backdropUrl,
            logo = state.logoUrl,
            sourceName = state.sourceName,
            positionMs = startMs,
            durationMs = state.durationMs,
            playing = state.isPlaying || state.isLoading,
            live = state.liveChannelKey != null,
            audio = audio?.let { AudioWish(it.language ?: state.audioLanguage, it.label) },
            subtitle = when {
                sub == null || state.subtitlesOff -> SubtitleWish(off = true)
                sub.url != null -> SubtitleWish(language = sub.language, name = sub.label, addonId = sub.key, addonUrl = sub.url)
                else -> SubtitleWish(language = sub.language, name = sub.label)
            },
            subtitleDelayMs = state.subtitleDelayMs,
            speed = state.playbackSpeed,
        )
    }

    // ------------------------------------------------------------------------------------ what ThorCast calls

    /** Send what the Thor plays to [tv] (the link is open). Returns false to let the old path handle it. */
    fun send(tv: CastTv, state: DualScreenPlayerState, url: String, startMs: Long): Boolean {
        if (!enabled()) return false
        know(tv)
        sentLaunch = DualScreenBridge.actions?.handoffLaunch()
        val ticket = ticketFor(state, url, startMs)
        carry(machine.send(tv.id, ticket, localPlaying = state.isPlaying, nowMs = SystemClock.elapsedRealtime()))
        return true
    }

    fun onPlaying(tv: CastTv, requestId: String?, session: String?, ticket: ResumeTicket?) {
        carry(machine.onTvPlaying(tv.id, requestId, session, ticket))
    }

    fun onPlayFailed(tv: CastTv, requestId: String?, reason: String?) {
        carry(machine.onTvFailed(tv.id, requestId, reason))
    }

    /** A status from the TV: keep its ticket fresh, and follow a TV that was already playing. */
    fun onStatus(tv: CastTv, status: ThorLink.Status) {
        val ticket = status.ticket ?: return
        if (machine.state == HandoffState.Local && status.requestId != null) {
            // Still playing a send the Thor gave up on (the answer went to a dropped connection): stop it there.
            val out = machine.onTvPlaying(tv.id, status.requestId, status.session, ticket)
            if (out.isNotEmpty()) { carry(out); return }
        }
        when (val s = machine.state) {
            is HandoffState.OnTv -> if (s.tv == tv.id) machine.onTvTicket(tv.id, ticket)
            is HandoffState.Detached -> carry(machine.onLinkRestored(tv.id, status.session, ticket))
            HandoffState.Local -> if (DualScreenBridge.state.value == null && status.session != null && !status.ended) {
                // The Thor app (re)opened while the TV plays: follow it without playing anything here.
                carry(machine.onLinkRestored(tv.id, status.session, ticket))
            }
            else -> Unit
        }
        publish()
    }

    fun onTvClosed(tv: CastTv) = carry(machine.onTvClosed(tv.id))

    fun onLinkLost(tv: CastTv) = carry(machine.onLinkLost(tv.id))

    fun onRejoinExpired(tv: CastTv) = carry(machine.onRejoinExpired(tv.id))

    /** "Continue on Thor": bring it back here, from where the TV is now. */
    fun takeBack(positionMs: Long, playing: Boolean) {
        val fresh = when (val s = machine.state) {
            is HandoffState.OnTv -> s.ticket.copy(positionMs = positionMs, playing = playing, ageMs = 0L)
            is HandoffState.Detached -> s.ticket
            else -> null
        }
        carry(machine.takeBack(SystemClock.elapsedRealtime(), fresh))
    }

    /** "Just stop". */
    fun stop() = carry(machine.stop())

    /** Move the movie to another TV running Nuvio TV Thor. */
    fun moveTo(tv: CastTv) {
        know(tv)
        carry(machine.moveTo(tv.id, SystemClock.elapsedRealtime()))
    }

    fun reset() {
        landing = null
        main.removeCallbacks(tick)
        if (machine.state !is HandoffState.Local) carry(machine.stop().filterNot { it is HandoffAction.SendStop })
        publish()
    }

    // ------------------------------------------------------------------------------------ carrying out

    private fun carry(actions: List<HandoffAction>) {
        actions.forEach { action ->
            Log.i(TAG, "→ $action")
            runCatching { perform(action) }.onFailure { Log.w(TAG, "Couldn't $action", it) }
        }
        publish()
        // After a move fell through, the link goes back to the TV that still has the movie.
        (machine.state as? HandoffState.OnTv)?.let { s ->
            val link = ThorCast.linkedTv()
            if (link != null && link.id != s.tv) knownTvs[s.tv]?.let { tv -> ThorCast.switchLinkTo(tv) {} }
        }
        main.removeCallbacks(tick)
        if (machine.state is HandoffState.Sending || machine.state is HandoffState.Moving || machine.state is HandoffState.TakingBack) {
            main.postDelayed(tick, 400L)
        }
    }

    private fun publish() {
        mutableState.value = machine.state
    }

    private fun perform(action: HandoffAction) {
        val local = DualScreenBridge.actions
        when (action) {
            HandoffAction.PauseLocal -> local?.setLocalPlaying(false)
            HandoffAction.PlayLocal -> local?.setLocalPlaying(true)
            HandoffAction.ReleaseLocal -> {
                // The TV has it: keep what's on screen for the stage and remote, then close the Thor's player.
                DualScreenBridge.state.value?.let { ThorCast.remember(it) }
                CastStageUi.minimized.value = false
                local?.exitPlayer()
            }
            HandoffAction.AbandonLocal -> {
                landing = null
                if (DualScreenBridge.state.value != null) DualScreenBridge.actions?.exitPlayer()
            }
            is HandoffAction.OpenLocal -> {
                val launch = launchFor(action.ticket)
                if (launch == null) {
                    carry(machine.onLocalFailed("nothing to reopen"))
                    return
                }
                landing = action.ticket
                landingSince = SystemClock.elapsedRealtime()
                landingApplied = false
                val navigator = DualScreenAppBridge.navigator
                if (navigator == null) {
                    carry(machine.onLocalFailed("the app isn't ready"))
                    return
                }
                navigator.openPlayer(launch)
            }
            is HandoffAction.SendPlay -> {
                val link = ThorCast.linkedTv()
                if (link?.id == action.tv && ThorLink.isOpen()) {
                    ThorLink.playTicket(action.ticket, action.requestId)
                } else {
                    // Moving to another TV: the main link goes there, then the movie follows.
                    val target = knownTvs[action.tv] ?: return
                    ThorCast.switchLinkTo(target) { ThorLink.playTicket(action.ticket, action.requestId) }
                }
            }
            is HandoffAction.SendPause -> command(action.tv, action.session, "pause")
            is HandoffAction.SendResume -> command(action.tv, action.session, "play")
            is HandoffAction.SendStop -> command(action.tv, action.session, "stop")
            is HandoffAction.Notify -> ThorCast.note(action.text)
        }
    }

    /** A command for one TV's session: over the main link if that's the TV, else a quick separate connection. */
    private fun command(tvId: String, session: String?, name: String) {
        val link = ThorCast.linkedTv()
        if (link?.id == tvId && ThorLink.isOpen()) {
            ThorLink.commandFor(session, name)
            return
        }
        val tv = knownTvs[tvId] ?: return
        val message = JSONObject().put("t", "cmd").put("c", name).put("q", System.currentTimeMillis())
        session?.let { message.put("s", it) }
        ThorLink.oneShot(tv.host, tv.port, listOf(message))
    }

    /** The launch that reopens [ticket] here: the Thor's own if it's the same video, else one built from the TV's. */
    private fun launchFor(ticket: ResumeTicket): PlayerLaunch? {
        val position = if (ticket.live) 0L else ticket.positionAfter(0L)
        val base = sentLaunch
        if (base != null && (ticket.videoId == null || base.videoId == null || ticket.videoId == base.videoId)) {
            return base.copy(initialPositionMs = position, initialProgressFraction = null)
        }
        if (ticket.url.isBlank()) return null
        return PlayerLaunch(
            profileId = ProfileRepository.activeProfileId,
            title = ticket.contentName ?: ticket.title,
            sourceUrl = ticket.url,
            sourceHeaders = ticket.headers,
            logo = ticket.logo,
            poster = ticket.poster,
            background = ticket.backdrop,
            seasonNumber = ticket.season,
            episodeNumber = ticket.episode,
            episodeTitle = ticket.episodeTitle,
            streamTitle = ticket.sourceName ?: ticket.title,
            providerName = ticket.sourceName ?: "Nuvio TV",
            contentType = ticket.contentType,
            videoId = ticket.videoId,
            parentMetaId = ticket.contentId ?: ticket.videoId ?: ticket.url,
            parentMetaType = ticket.contentType ?: "movie",
            initialPositionMs = position,
        )
    }

    /** Watches handoffs that wait for an answer, and a take-back's new player until it's playing. */
    private val tick: Runnable = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            landing?.let { follow(it, now) }
            carry(machine.tick(now))
        }
    }

    private fun follow(ticket: ResumeTicket, now: Long) {
        val state = DualScreenBridge.state.value ?: return
        val actions = DualScreenBridge.actions ?: return
        val waited = now - landingSince
        if (!landingApplied && (state.audioTracks.isNotEmpty() || waited > 8_000L) && state.durationMs > 0) {
            landingApplied = true
            val audio = state.audioTracks.map { LinkTrack(it.key, it.label, it.language, it.selected) }
            val builtIn = state.subtitleTracks.filter { it.url == null }.map { LinkTrack(it.key, it.label, it.language, it.selected) }
            val addons = state.subtitleTracks.filter { it.url != null }.map { LinkTrack(it.key, it.label, it.language, it.selected) }
            val plan = TicketApply.plan(ticket, audio, builtIn, addons, state.subtitleDelayMs, state.playbackSpeed)
            plan.audioKey?.let { actions.selectAudio(it) }
            when {
                plan.subtitlesOff -> actions.selectSubtitle(null)
                plan.addonSubtitleKey != null -> actions.selectSubtitle(plan.addonSubtitleKey)
                plan.subtitleKey != null -> actions.selectSubtitle(plan.subtitleKey)
            }
            if (plan.subtitleDelayDeltaMs != 0) actions.nudgeSubtitleDelay(plan.subtitleDelayDeltaMs)
            plan.speed?.let { actions.setLocalSpeed(it) }
            if (plan.audioMissing) ThorCast.note("This source has no ${ticket.audio?.language ?: "matching"} audio track")
        }
        val ready = (state.durationMs > 0 || ticket.live) && !state.isLoading && (state.isPlaying || !ticket.playing || ticket.live)
        if (ready) {
            if (!ticket.playing && state.isPlaying) actions.setLocalPlaying(false)
            landing = null
            carry(machine.onLocalReady())
        }
    }
}
