package com.nuvio.tv.thor.link

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.thorlink.LinkTrack
import com.nuvio.thorlink.PairingBook
import com.nuvio.thorlink.ResumeTicket
import com.nuvio.thorlink.AudioWish
import com.nuvio.thorlink.SubtitleWish
import com.nuvio.thorlink.TicketApply
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.json.JSONObject
import java.security.SecureRandom

/** org.json (what the link speaks) to kotlinx JSON (what the shared core reads) and back. */
internal fun JSONObject.toKotlinx(): JsonObject? = runCatching { Json.parseToJsonElement(toString()) as? JsonObject }.getOrNull()
internal fun JsonObject.toOrgJson(): JSONObject = JSONObject(toString())

// ================================================================================================ pairing

/**
 * Which Thors (and phones, later) may control this TV. A new one waits until someone presses Allow on
 * the TV; then it gets a token and is let straight in next time. Turning "Ask before a new device
 * connects" off lets anything on the home Wi-Fi in, as before.
 */
object LinkPairing {
    private const val PREFS = "thor_link_pairing"
    /** Thors from before protocol 2 can't keep a token, so they're remembered by their address. */
    const val LEGACY_TOKEN = "legacy-address"

    private var context: Context? = null
    @Volatile var book: PairingBook = PairingBook()
        private set

    private val mutableRequireApproval = MutableStateFlow(true)
    val requireApproval: StateFlow<Boolean> = mutableRequireApproval.asStateFlow()

    private val mutableDevices = MutableStateFlow<List<com.nuvio.thorlink.TrustedDevice>>(emptyList())
    val devices: StateFlow<List<com.nuvio.thorlink.TrustedDevice>> = mutableDevices.asStateFlow()

    /** A device waiting for Allow on the TV. */
    data class Request(val clientKey: Int, val name: String, val code: String, val deviceId: String, val sinceMs: Long)

    private val mutableRequest = MutableStateFlow<Request?>(null)
    val request: StateFlow<Request?> = mutableRequest.asStateFlow()

    private val random = SecureRandom()

    fun init(context: Context) {
        this.context = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mutableRequireApproval.value = prefs.getBoolean("require", true)
        book = runCatching { PairingBook.fromJson(Json.parseToJsonElement(prefs.getString("devices", "[]") ?: "[]") as? JsonArray) }
            .getOrDefault(PairingBook())
        mutableDevices.value = book.all
    }

    private fun save() {
        val ctx = context ?: return
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("devices", book.toJson().toString())
            .putBoolean("require", mutableRequireApproval.value)
            .apply()
        mutableDevices.value = book.all
    }

    fun isTrusted(deviceId: String, token: String?, legacy: Boolean): Boolean =
        !mutableRequireApproval.value || book.isTrusted(deviceId, if (legacy) LEGACY_TOKEN else token)

    fun newNonce(): String = token(6)

    private fun token(bytes: Int): String {
        val b = ByteArray(bytes)
        random.nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }

    fun ask(request: Request) {
        mutableRequest.value = request
    }

    fun clearRequest(clientKey: Int) {
        if (mutableRequest.value?.clientKey == clientKey) mutableRequest.value = null
    }

    /** Approves a waiting device and returns its new token. */
    fun approve(deviceId: String, name: String, legacy: Boolean): String {
        val token = if (legacy) LEGACY_TOKEN else token(24)
        book.approve(deviceId, name, token, System.currentTimeMillis())
        save()
        return token
    }

    fun forget(deviceId: String) {
        book.revoke(deviceId)
        save()
    }

    fun setRequireApproval(on: Boolean) {
        mutableRequireApproval.value = on
        save()
    }
}

// ================================================================================================ tickets

/** Builds tickets from the TV's player, and brings a new player in line with one from the Thor. */
internal object TvTickets {
    fun from(vm: PlayerViewModel): ResumeTicket? {
        val c = vm.controller
        val s = c.uiState.value
        val time = c.playbackTimeline.value
        val url = s.currentStreamUrl?.takeIf { it.isNotBlank() } ?: return null
        val audio = s.audioTracks.firstOrNull { it.index == s.selectedAudioTrackIndex } ?: s.audioTracks.firstOrNull { it.isSelected }
        val addon = s.selectedAddonSubtitle
        val sub = if (addon == null) s.subtitleTracks.firstOrNull { it.index == s.selectedSubtitleTrackIndex && s.selectedSubtitleTrackIndex >= 0 } else null
        val args = c.navigationArgs
        return ResumeTicket(
            title = s.title.ifBlank { args.title },
            url = url,
            headers = runCatching { c.currentHeaders }.getOrDefault(emptyMap()),
            contentId = c.contentId,
            contentType = s.contentType ?: args.contentType,
            contentName = s.contentName ?: args.contentName,
            videoId = s.currentVideoId ?: args.videoId,
            season = s.currentSeason,
            episode = s.currentEpisode,
            episodeTitle = s.currentEpisodeTitle,
            poster = args.poster,
            backdrop = s.backdrop ?: args.backdrop,
            logo = s.logo ?: args.logo,
            sourceName = s.currentStreamName ?: args.streamName,
            positionMs = time.currentPosition.coerceAtLeast(0L),
            durationMs = time.duration.coerceAtLeast(0L),
            playing = s.isPlaying,
            live = time.isLive,
            audio = audio?.let { AudioWish(it.language, it.name) },
            subtitle = when {
                addon != null -> SubtitleWish(language = addon.lang, name = addon.label ?: addon.getDisplayLanguage(), addonId = addon.id, addonUrl = addon.url)
                sub != null -> SubtitleWish(language = sub.language, name = sub.name)
                else -> SubtitleWish(off = true)
            },
            subtitleDelayMs = s.subtitleDelayMs,
            speed = s.playbackSpeed,
        )
    }

    /**
     * Applies [ticket]'s tracks, caption offset and speed to the open player. Returns true once it has
     * done all it can (tracks listed and add-on subtitles loaded, or [waitedMs] long enough).
     */
    fun apply(vm: PlayerViewModel, ticket: ResumeTicket, waitedMs: Long): Boolean {
        val s = vm.controller.uiState.value
        val tracksKnown = s.audioTracks.isNotEmpty() || waitedMs > 8_000L
        val addonsKnown = s.addonSubtitles.isNotEmpty() || waitedMs > 12_000L || ticket.subtitle?.addonId == null
        if (!tracksKnown || !addonsKnown) return false
        val plan = TicketApply.plan(
            ticket = ticket,
            audio = s.audioTracks.map { LinkTrack("a${it.index}", it.name, it.language, it.index == s.selectedAudioTrackIndex || it.isSelected) },
            subtitles = s.subtitleTracks.map { LinkTrack("s${it.index}", it.name, it.language, s.selectedAddonSubtitle == null && it.index == s.selectedSubtitleTrackIndex) },
            addonSubtitles = s.addonSubtitles.map { LinkTrack(it.id, it.label ?: it.getDisplayLanguage(), it.lang, s.selectedAddonSubtitle?.id == it.id) },
            currentSubtitleDelayMs = s.subtitleDelayMs,
            currentSpeed = s.playbackSpeed,
        )
        fun send(event: PlayerEvent) = runCatching { vm.onEvent(event) }
        plan.audioKey?.removePrefix("a")?.toIntOrNull()?.let { send(PlayerEvent.OnSelectAudioTrack(it)) }
        when {
            plan.subtitlesOff -> send(PlayerEvent.OnDisableSubtitles)
            plan.addonSubtitleKey != null -> s.addonSubtitles.firstOrNull { it.id == plan.addonSubtitleKey }?.let { send(PlayerEvent.OnSelectAddonSubtitle(it)) }
            plan.subtitleKey != null -> plan.subtitleKey.removePrefix("s").toIntOrNull()?.let { send(PlayerEvent.OnSelectSubtitleTrack(it)) }
        }
        if (plan.subtitleDelayDeltaMs != 0) send(PlayerEvent.OnAdjustSubtitleDelay(plan.subtitleDelayDeltaMs, showOverlay = false))
        plan.speed?.let { send(PlayerEvent.OnSetPlaybackSpeed(it)) }
        return true
    }
}

// ================================================================================================ the Allow prompt

private val Gold = Color(0xFFF5C451)
private val Ink = Color(0xFF0E1014)
private val Card = Color(0xFF1A1D24)
private val Muted = Color(0xFFB4BAC4)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LinkButton(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .clip(shape)
            .background(
                when {
                    focused && primary -> Gold
                    focused -> Color.White.copy(alpha = 0.22f)
                    primary -> Gold.copy(alpha = 0.18f)
                    else -> Color.White.copy(alpha = 0.08f)
                },
            )
            .border(2.dp, if (focused) Color.White else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 28.dp, vertical = 12.dp),
    ) {
        Text(label, color = if (focused && primary) Ink else Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Drawn over everything: a device asking to control this TV, with the code it shows. */
@Composable
fun PairingPrompt() {
    val request by LinkPairing.request.collectAsState()
    AnimatedVisibility(visible = request != null, enter = fadeIn() + scaleIn(initialScale = 0.96f), exit = fadeOut()) {
        val r = request ?: return@AnimatedVisibility
        val allow = remember { FocusRequester() }
        LaunchedEffect(r.clientKey) {
            delay(150)
            runCatching { allow.requestFocus() }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Card)
                    .padding(36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("${r.name} wants to control this TV", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text("Check your Thor shows the same code", color = Muted, fontSize = 17.sp)
                Spacer(Modifier.height(22.dp))
                Text(r.code.chunked(1).joinToString("  "), color = Gold, fontSize = 52.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(28.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    LinkButton("Allow", primary = true, modifier = Modifier.focusRequester(allow)) {
                        com.nuvio.tv.thor.ThorLinkTv.answerPairing(r.clientKey, allow = true)
                    }
                    LinkButton("Not now", primary = false) {
                        com.nuvio.tv.thor.ThorLinkTv.answerPairing(r.clientKey, allow = false)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Allowed devices are listed under Thor Link in the sidebar.", color = Muted, fontSize = 14.sp)
            }
        }
    }
}

// ================================================================================================ the Thor Link screen

/** The sidebar's Thor Link page: who's connected, which devices are allowed, and the approval switch. */
@Composable
fun ThorLinkScreen() {
    val devices by LinkPairing.devices.collectAsState()
    val require by LinkPairing.requireApproval.collectAsState()
    val connected by com.nuvio.tv.thor.ThorLinkTv.connectedNames.collectAsState()
    Column(Modifier.fillMaxSize().background(Ink).padding(horizontal = 56.dp, vertical = 40.dp)) {
        Text("Thor Link", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            if (connected.isEmpty()) "No Thor connected right now" else "Connected: " + connected.joinToString(", "),
            color = if (connected.isEmpty()) Muted else Gold,
            fontSize = 17.sp,
        )
        Spacer(Modifier.height(28.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Ask before a new device connects", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (require) "A new Thor shows a code here, and waits until you press Allow." else "Anything on your home Wi-Fi can control this TV.",
                    color = Muted,
                    fontSize = 15.sp,
                )
            }
            Spacer(Modifier.width(16.dp))
            LinkButton(if (require) "On" else "Off", primary = require) { LinkPairing.setRequireApproval(!require) }
        }
        Spacer(Modifier.height(28.dp))
        Text("Allowed devices", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        if (devices.isEmpty()) {
            Text("None yet. The first time your Thor connects, you'll be asked here.", color = Muted, fontSize = 16.sp)
        }
        devices.forEach { d ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(14.dp)).background(Card).padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(d.name, color = Color.White, fontSize = 18.sp)
                    Text(
                        if (d.token == LinkPairing.LEGACY_TOKEN) "Older app, recognised by its address" else "Allowed",
                        color = Muted,
                        fontSize = 14.sp,
                    )
                }
                LinkButton("Remove", primary = false) {
                    LinkPairing.forget(d.id)
                    com.nuvio.tv.thor.ThorLinkTv.disconnectDevice(d.id)
                }
            }
        }
    }
}
