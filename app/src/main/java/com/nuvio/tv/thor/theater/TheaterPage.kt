package com.nuvio.tv.thor.theater

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyChat
import com.nuvio.tv.thor.ds.drawLightSwatches
import com.nuvio.tv.thor.ds.Ambilight
import com.nuvio.tv.thor.ds.CinemaView
import com.nuvio.tv.thor.ds.DualScreenBridge
import com.nuvio.tv.thor.ds.ThorData
import com.nuvio.tv.thor.ds.ThorFx
import com.nuvio.tv.thor.theater.TheaterScene.drawAvatar
import com.nuvio.tv.thor.theater.TheaterScene.drawBanner
import com.nuvio.tv.thor.theater.TheaterScene.drawPausePill
import com.nuvio.tv.thor.theater.TheaterScene.drawRoom
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

// True black: the Thor's bottom screen is OLED, so black is off.
private val INK = Color(0xFF000000)
private val SURFACE = Color(0xFF15181B)
private val RAISED = Color(0xFF22272C)
private val GOLD = Color(0xFFFFC94A)
private val PAPER = Color(0xFFF6F8FB)
private val MUTED = Color(0xFFA9B2BD)

/** The popcorn message in the party chat: "🍿 → Name". Other Nuvio apps show it as a line of chat. */
private const val POPCORN = "🍿 → "
private val QUICK_REPLIES = listOf("LOL", "No way!", "Pause?", "Rewind that", "This part 🔥", "brb", "I'm back", "Good night!")

/** The theater's own screens over the room (for the controller's B), and which party already opened it. */
object TheaterUi {
    var openedFor: String? = null
    val chat = kotlinx.coroutines.flow.MutableStateFlow(false)
    val editing = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** Popcorn in hand: picking a friend (◀ ▶ and A, or a tap). */
    val picking = kotlinx.coroutines.flow.MutableStateFlow(false)

    /**
     * The controller on whatever is on top (the theater's buttons, popcorn, chat's quick replies, My look): a key
     * press (down) the layer used, else false. Set by that layer while it's showing.
     */
    @Volatile var keys: ((Int) -> Boolean)? = null

    /** B: puts the popcorn down, closes My look (keeping the old look) or chat; false when there was nothing to close. */
    fun back(): Boolean = when {
        picking.value -> { picking.value = false; true }
        editing.value -> { editing.value = false; true }
        chat.value -> { chat.value = false; true }
        else -> false
    }

    fun reset() { chat.value = false; editing.value = false; picking.value = false }
}

/** Installs [handler] as the controller's layer while this is on screen (the newest one wins; the old one comes back). */
@Composable
private fun ControllerLayer(handler: (Int) -> Boolean) {
    val current by rememberUpdatedState(handler)
    DisposableEffect(Unit) {
        val before = TheaterUi.keys
        val mine: (Int) -> Boolean = { current(it) }
        TheaterUi.keys = mine
        onDispose { if (TheaterUi.keys === mine) TheaterUi.keys = before }
    }
}

/** Sizes from the design's 1080-wide pixels: [u] is one of them in dp. */
private class Px(val u: Dp, private val density: androidx.compose.ui.unit.Density) {
    operator fun invoke(px: Float): Dp = u * px
    fun sp(px: Float): TextUnit = with(density) { (u * px).toSp() }
}

/**
 * The watch party's theater, the whole bottom screen (Nuvio Thor v2, pages 01-07): the room with the reactions and
 * buttons below it, or ([cinema]) the room alone. Chat slides up over it; My look takes its place.
 */
@Composable
internal fun TheaterTab(cinema: Boolean = false) {
    val context = LocalContext.current
    remember { TheaterPrefs.init(context.applicationContext); 0 }
    val repo = remember { ThorData.deps()?.partyRepository() }
    val party = repo?.state?.collectAsState()?.value?.party
    val player by DualScreenBridge.state.collectAsState()
    val mine by TheaterPrefs.mine.collectAsState()
    val pad by com.nuvio.tv.thor.ds.DualScreenGamepad.ui.collectAsState()
    val editing by TheaterUi.editing.collectAsState()
    val chatting by TheaterUi.chat.collectAsState()
    val glow by CinemaView.glow.collectAsState()
    val light = rememberFilmLight()
    val clock = rememberClock()
    // One idle scheduler for the room, whichever view shows it (seeded by the party, so every Thor moves alike).
    val idle = remember(party?.id) { RoomIdle(party?.id?.hashCode()?.toLong() ?: 0L) }

    DisposableEffect(Unit) {
        Ambilight.theaterOpen = true
        onDispose { Ambilight.theaterOpen = false }
    }

    // Who's here, and what they're doing.
    val reacted = remember { mutableStateMapOf<String, Pair<String, Long>>() }
    val arrived = remember { mutableStateMapOf<String, Long>() }
    val bubbles = remember { mutableStateMapOf<String, Pair<String, Long>>() }
    val thrown = remember { mutableStateMapOf<String, Long>() }
    val flying = remember { mutableStateListOf<Pair<Pair<String, String>, Long>>() }
    var banner by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var bannerPaused by remember { mutableStateOf(false) }
    val picking by TheaterUi.picking.collectAsState()
    var pickFocus by remember { mutableStateOf(0) }
    var actionFocus by remember { mutableStateOf(-1) }

    // Everything here goes by member id (two Alexes are two people); a guest typing on a TV's web page has no seat.
    if (repo != null && party != null) {
        val messages by repo.chat.messages.collectAsState()
        val partyPlayback by repo.playback.collectAsState()
        val seen = remember { mutableSetOf<String>().apply { messages.forEach { add(it.key) } } }
        val known = remember { mutableSetOf<String>().apply { party.members.forEach { add(it.id) } } }
        LaunchedEffect(repo) {
            repo.chat.reactions.collect { r ->
                val id = r.memberId ?: return@collect
                reacted[id] = r.emoji to SystemClock.uptimeMillis()
                ThorFx.flash(emojiColor(r.emoji).toArgb(), 180L) // one soft pulse on the sticks
                ThorFx.tap(context, strong = false)
            }
        }
        LaunchedEffect(repo) {
            repo.events.collect { e ->
                val text = when (e) {
                    is com.nuvio.tv.core.party.PartyEvent.MemberJoined -> "${e.name} joined"
                    is com.nuvio.tv.core.party.PartyEvent.MemberLeft -> "${e.name} left"
                    is com.nuvio.tv.core.party.PartyEvent.MediaChanged -> "Now watching ${e.media.title}"
                    is com.nuvio.tv.core.party.PartyEvent.ControlChanged -> if (e.hostOnly) "Only the host controls playback" else "Everyone can control playback"
                    else -> null
                }
                if (text != null) { banner = text to SystemClock.uptimeMillis(); bannerPaused = false }
            }
        }
        LaunchedEffect(partyPlayback?.seq) {
            val pb = partyPlayback ?: return@LaunchedEffect
            val who = party.member(pb.memberId)?.displayName ?: return@LaunchedEffect
            if (pb.memberId == party.memberId) return@LaunchedEffect
            banner = (if (pb.paused) "$who paused" else "$who pressed play") to SystemClock.uptimeMillis()
            bannerPaused = pb.paused
        }
        // New messages by their keys, not the count: the chat keeps its last 200, so a full list stays at 200.
        LaunchedEffect(messages) {
            val now = SystemClock.uptimeMillis()
            messages.filter { it.key !in seen }.forEach { m ->
                seen += m.key
                if (m.guest != null) return@forEach
                if (m.body.startsWith(POPCORN)) {
                    // Popcorn names its target ("🍿 → Maya", readable in any Nuvio app): the one of that name who isn't the thrower.
                    val name = m.body.removePrefix(POPCORN).trim()
                    val target = party.members.firstOrNull { it.displayName == name && it.id != m.memberId } ?: return@forEach
                    thrown[m.memberId] = now
                    flying += (m.memberId to target.id) to now
                    if (target.id == party.memberId) ThorFx.tap(context, strong = false)
                } else bubbles[m.memberId] = m.body to now
            }
            flying.removeAll { now - it.second > 2_000L }
        }
        val ids = party.members.map { it.id }
        LaunchedEffect(ids) {
            val fresh = ids.filter { it !in known }
            known.clear(); known.addAll(ids)
            if (fresh.isEmpty()) return@LaunchedEffect
            val now = SystemClock.uptimeMillis()
            fresh.forEach { arrived[it] = now }
            val first = party.members.first { it.id == fresh.first() }
            ThorFx.flash(TheaterLook.of(first.id, first.displayName, first.avatarColor).topColor.toArgb(), 700L)
            ThorFx.tap(context, strong = true)
        }
    }

    // Friends as they made themselves (their Thor sends it), else the look made from their name.
    val looks = repo?.looks?.collectAsState()?.value ?: emptyMap()
    val guests = if (party != null) guestsOf(party, mine, looks, reacted, arrived, bubbles, thrown)
        else listOf(Guest("me", "You", mine ?: TheaterLook.of("me", "You", null), TheaterScene.seatFor(0), true))
    val byId = guests.associateBy { it.id }
    val throws = flying.mapNotNull { (who, at) ->
        val from = byId[who.first]?.seat ?: return@mapNotNull null
        val to = byId[who.second]?.seat ?: return@mapNotNull null
        Throw(from, to, at)
    }
    // Friends left to right, near row first: the order ◀ ▶ picks them in.
    val friends = guests.filter { !it.me }.sortedWith(compareBy({ it.seat / 5 }, { it.seat % 5 }))
    fun throwAt(target: Guest) { repo?.chat?.send(POPCORN + target.name); TheaterUi.picking.value = false }
    fun popcorn() {
        when {
            friends.isEmpty() -> Unit
            friends.size == 1 -> throwAt(friends.first())
            else -> { pickFocus = 0; TheaterUi.picking.value = !picking }
        }
    }
    fun react(index: Int) {
        val emoji = PartyChat.REACTIONS.getOrNull(index)
        if (emoji != null) repo?.react(emoji) else popcorn()
    }
    val onEmote by rememberUpdatedState<(Int) -> Unit>(::react)
    DisposableEffect(Unit) {
        com.nuvio.tv.thor.ds.TheaterControls.onEmote = { onEmote(it) }
        onDispose { com.nuvio.tv.thor.ds.TheaterControls.onEmote = null }
    }

    // The line along the top: popcorn to throw, someone to wait for, the last event, or a quiet pause sign.
    val partyPlayback = repo?.playback?.collectAsState()?.value
    val paused = partyPlayback?.paused ?: (player?.isPlaying == false)
    val waitingOn = guests.filter { it.status == GuestStatus.Waiting }.map { it.name }
    val bannerNow = when {
        picking -> Banner("Throw popcorn at ${friends.getOrNull(pickFocus)?.name ?: "a friend"} · A", false, 0L)
        partyPlayback?.waiting == true && waitingOn.isNotEmpty() -> Banner("Waiting for " + waitingOn.joinToString(", ") + "…", false, 0L)
        banner != null -> Banner(banner!!.first, bannerPaused, banner!!.second)
        else -> null
    }
    LaunchedEffect(banner) { if (banner != null && !picking) { kotlinx.coroutines.delay(2_400L); banner = null } }

    // The controller: popcorn's target with ◀ ▶ and A; ▼ to the buttons below, ◀ ▶ along them, A to press, ▲ back up;
    // X: Glow in cinema view. (Y and the emote bar, and B, are the gamepad's own.)
    val actionsCount = 4
    ControllerLayer { code ->
        when {
            picking && friends.isNotEmpty() -> when (code) {
                android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { pickFocus = (pickFocus - 1).mod(friends.size); true }
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { pickFocus = (pickFocus + 1).mod(friends.size); true }
                android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_DPAD_CENTER -> { throwAt(friends[pickFocus.coerceIn(0, friends.lastIndex)]); true }
                else -> false
            }
            cinema -> if (code == android.view.KeyEvent.KEYCODE_BUTTON_X) { CinemaView.toggleGlow(); CinemaView.showControls(); true } else false
            else -> when (code) {
                android.view.KeyEvent.KEYCODE_DPAD_DOWN -> { if (actionFocus < 0) actionFocus = 0; true }
                android.view.KeyEvent.KEYCODE_DPAD_UP -> { val was = actionFocus >= 0; actionFocus = -1; was }
                android.view.KeyEvent.KEYCODE_DPAD_LEFT -> if (actionFocus >= 0) { actionFocus = (actionFocus - 1).mod(actionsCount); true } else false
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> if (actionFocus >= 0) { actionFocus = (actionFocus + 1).mod(actionsCount); true } else false
                android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_DPAD_CENTER -> if (actionFocus >= 0) { dockAction(actionFocus); true } else false
                else -> false
            }
        }
    }

    if (editing) {
        LookEditor(mine ?: guests.firstOrNull { it.me }?.look ?: TheaterLook.of("me", "You", null), onDone = { TheaterUi.editing.value = false })
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(INK)) {
        val px = Px(maxWidth / 1080f, LocalDensity.current)
        val onGuest: (Guest?) -> Unit = { g ->
            when {
                g != null && !g.me && (picking || friends.isNotEmpty()) && repo != null -> throwAt(g)
                !cinema -> TheaterUi.picking.value = false
                else -> CinemaView.showControls()
            }
        }
        when {
            chatting && repo != null && party != null -> {
                RoomCanvas(Framing.Theater, guests, light, clock, throws, false, null, false, Modifier.fillMaxSize(), shiftY = -423f, idle = idle) {}
                val messages by repo.chat.messages.collectAsState()
                ChatSheet(px, messages, guests) { repo.chat.send(it) }
            }
            cinema -> {
                if (glow) com.nuvio.tv.thor.ds.CinemaGlow { CinemaView.showControls() }
                else RoomCanvas(Framing.Cinema, guests, light, clock, throws, picking, bannerNow, paused, Modifier.fillMaxSize(), pick = friends.getOrNull(pickFocus)?.id, idle = idle, onTap = onGuest)
                CinemaButtons(px, inParty = party != null)
            }
            else -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                    RoomCanvas(Framing.Theater, guests, light, clock, throws, picking, bannerNow, paused, Modifier.fillMaxSize(), pick = friends.getOrNull(pickFocus)?.id, idle = idle, onTap = onGuest)
                    // Out of the theater, back to the remote (B on the controller).
                    Box(
                        Modifier.padding(start = px(24f), top = px(24f)).size(px(110f)).clip(CircleShape)
                            .background(INK.copy(alpha = 0.7f)).clickable { CinemaView.close() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to the remote", tint = PAPER, modifier = Modifier.size(px(52f))) }
                }
                Dock(px, pad.emoteIndex, picking, actionFocus, ::react)
            }
        }
    }
}

private data class Banner(val line: String, val paused: Boolean, val at: Long)

/** A still of the theater, for checking the design: a fixed light and moment, optionally a banner or the chat. */
@Composable
internal fun TheaterStill(
    guests: List<Guest>, light: FilmLight, now: Long, framing: Framing = Framing.Theater, throws: List<Throw> = emptyList(),
    banner: Pair<String, Boolean>? = null, paused: Boolean = false, chat: List<com.nuvio.tv.core.party.PartyChatMessage>? = null,
    idle: RoomIdle? = null,
) {
    val l = remember { mutableStateOf(light) }
    val c = remember { mutableLongStateOf(now) }
    val b = banner?.let { Banner(it.first, it.second, 0L) }
    BoxWithConstraints(Modifier.fillMaxSize().background(INK)) {
        val px = Px(maxWidth / 1080f, LocalDensity.current)
        when {
            chat != null -> {
                RoomCanvas(Framing.Theater, guests, l, c, throws, false, null, false, Modifier.fillMaxSize(), shiftY = -423f, idle = idle) {}
                ChatSheet(px, chat, guests) {}
            }
            framing == Framing.Cinema -> RoomCanvas(Framing.Cinema, guests, l, c, throws, false, b, paused, Modifier.fillMaxSize(), idle = idle) {}
            else -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                    RoomCanvas(Framing.Theater, guests, l, c, throws, false, b, paused, Modifier.fillMaxSize(), idle = idle) {}
                }
                Dock(px, 0, false, -1) {}
            }
        }
    }
}

/** The room, drawn to fit the width (the design's 1080 px across), [shiftY] design px up or down. */
@Composable
private fun RoomCanvas(
    framing: Framing, guests: List<Guest>, light: State<FilmLight>, clock: State<Long>, throws: List<Throw>, picking: Boolean,
    banner: Banner?, paused: Boolean, modifier: Modifier, shiftY: Float = 0f, pick: String? = null,
    idle: RoomIdle? = null, onTap: (Guest?) -> Unit,
) {
    val text = rememberTextMeasurer()
    val motion by TheaterPrefs.motion.collectAsState()
    val context = LocalContext.current
    // The system's animations off: no body motion (chat, reactions' icons and status still show).
    val reduced = remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val current by rememberUpdatedState(guests)
    val tap by rememberUpdatedState(onTap)
    val raw = com.nuvio.tv.thor.ds.Ambilight.screenLight.collectAsState()
    Canvas(
        modifier.pointerInput(framing, shiftY) {
            detectTapGestures { o ->
                val s = size.width / TheaterScene.W
                val dy = min(0f, size.height / s - framing.height)
                tap(TheaterScene.guestAt(Offset(o.x / s, o.y / s - shiftY - dy), framing, current))
            }
        },
    ) {
        val s = size.width / TheaterScene.W
        val now = clock.value
        // Shorter than the design: the room sits on the bottom (the seats stay whole; the ceiling gives way).
        val dy = min(0f, size.height / s - framing.height)
        withTransform({ scale(s, s, Offset.Zero); translate(0f, shiftY + dy) }) {
            idle?.mode = motion
            drawRoom(framing, guests, light.value, now, text, throws, picking, pick, idle, com.nuvio.tv.thor.ds.Ambilight.colors.value?.pulse ?: 0f, reduced)
        }
        withTransform({ scale(s, s, Offset.Zero) }) {
            if (banner != null && (now - banner.at < 2_400L || banner.at == 0L)) drawBanner(banner.line, banner.paused, if (banner.at == 0L) 1_000L else now - banner.at, text)
            else if (paused && shiftY == 0f) drawPausePill()
        }
        drawLightSwatches(raw.value)
    }
}

/** The reactions (Y on the controller, then ◀ ▶ and A) and the theater's four buttons. */
@Composable
private fun Dock(px: Px, focus: Int, picking: Boolean, actionFocus: Int, onReact: (Int) -> Unit) {
    val lighting by TheaterPrefs.lighting.collectAsState()
    Column(Modifier.fillMaxWidth().height(px(340f)).background(INK).padding(start = px(36f), end = px(36f), top = px(22f))) {
        Row(horizontalArrangement = Arrangement.spacedBy(px(14f))) {
            (PartyChat.REACTIONS + "🍿").forEachIndexed { i, emoji ->
                val on = focus == i || (picking && emoji == "🍿")
                Box(
                    Modifier.size(px(132f)).clip(RoundedCornerShape(px(42f))).background(if (on) RAISED else SURFACE)
                        .border(if (on) px(5f) else 0.dp, if (on) GOLD else Color.Transparent, RoundedCornerShape(px(42f)))
                        .clickable { onReact(i) },
                    contentAlignment = Alignment.Center,
                ) { Text(emoji, fontSize = px.sp(66f)) }
            }
        }
        Spacer(Modifier.height(px(20f)))
        Row(horizontalArrangement = Arrangement.spacedBy(px(12f))) {
            DockButton(px, Icons.Outlined.ChatBubbleOutline, "Chat", actionFocus == 0) { dockAction(0) }
            DockButton(px, Icons.Rounded.CropFree, "Cinema", actionFocus == 1) { dockAction(1) }
            DockButton(px, if (lighting) Icons.Outlined.LightMode else Icons.Outlined.DarkMode, if (lighting) "Lights" else "Lights down", actionFocus == 2) { dockAction(2) }
            DockButton(px, Icons.Outlined.PersonOutline, "My look", actionFocus == 3) { dockAction(3) }
        }
    }
}

/** The theater's four buttons: Chat, Cinema, Lights, My look. */
private fun dockAction(index: Int) {
    when (index) {
        0 -> TheaterUi.chat.value = true
        1 -> CinemaView.open()
        2 -> TheaterPrefs.setLighting(!TheaterPrefs.lighting.value)
        3 -> TheaterUi.editing.value = true
    }
}

@Composable
private fun DockButton(px: Px, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, focused: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(px(243f)).height(px(138f)).clip(RoundedCornerShape(px(36f))).background(if (focused) RAISED else SURFACE)
            .border(if (focused) px(5f) else 0.dp, if (focused) GOLD else Color.Transparent, RoundedCornerShape(px(36f)))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = GOLD, modifier = Modifier.size(px(58f)))
        Spacer(Modifier.height(px(6f)))
        Text(label, color = PAPER, fontSize = px.sp(34f), fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Cinema view's buttons, top right: back to the Theater, Glow, Exit. Shown by a tap or A, gone after 4 s. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.CinemaButtons(px: Px, inParty: Boolean) {
    val shownAt by CinemaView.reveal.collectAsState()
    val glow by CinemaView.glow.collectAsState()
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(shownAt) {
        if (shownAt == 0L) return@LaunchedEffect
        visible = true
        kotlinx.coroutines.delay(4_000L)
        visible = false
    }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(200), label = "cinema buttons")
    if (alpha <= 0f) return
    Row(
        Modifier.align(Alignment.TopEnd).padding(top = px(36f), end = px(36f)).alpha(alpha),
        horizontalArrangement = Arrangement.spacedBy(px(12f)),
    ) {
        @Composable
        fun button(label: String, onClick: () -> Unit) = Box(
            Modifier.width(px(210f)).height(px(130f)).clip(RoundedCornerShape(px(40f))).background(INK.copy(alpha = 0.82f))
                .clickable { CinemaView.showControls(); onClick() },
            contentAlignment = Alignment.Center,
        ) { Text(label, color = PAPER, fontSize = px.sp(35f), fontWeight = FontWeight.Bold) }
        if (inParty) button("Theater") { CinemaView.openTheater() }
        button(if (glow) "Room" else "Glow") { CinemaView.toggleGlow() }
        button("Exit") { CinemaView.close() }
    }
}

// ------------------------------------------------------------------------------------------------ light and time

/** A clock for the drawing (read in the draw phase only, so nothing else recomposes every frame). */
@Composable
private fun rememberClock(): State<Long> {
    val clock = remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(Unit) { while (true) withFrameMillis { clock.longValue = SystemClock.uptimeMillis() } }
    return clock
}

/**
 * The film's light for the room: the shared screen light (the same filtered sample as Glow and the remote, see
 * ScreenLightFilter), turned into the room's light here without any second smoothing. Lights up / down eases over
 * 320 ms. Nothing being read: the design's warm room.
 */
@Composable
private fun rememberFilmLight(): State<FilmLight> {
    val lit = com.nuvio.tv.thor.ds.rememberScreenLight()
    val lighting by TheaterPrefs.lighting.collectAsState()
    val lightsUp by rememberUpdatedState(lighting)
    val out = remember { mutableStateOf(filmLightOf(lit.value, if (lighting) 1f else 0.45f)) }
    LaunchedEffect(Unit) {
        var last = 0L
        var dim = if (lightsUp) 1f else 0.45f
        while (true) withFrameMillis { t ->
            val dt = if (last == 0L) 16f else (t - last).toFloat().coerceIn(1f, 100f)
            last = t
            dim += ((if (lightsUp) 1f else 0.45f) - dim) * (1f - exp(-dt / 320f))
            out.value = filmLightOf(lit.value, dim)
        }
    }
    return out
}

/**
 * The room's light from the screen light. Intensity comes from the scene's luminance, once: a smooth fade in between
 * 0.5% and 2.5% (so black leaves only the aisle lights), then the square root, capped at 0.9, times [dim]. Colours are
 * every zone divided by the brightest channel of any zone: zones keep their energy relative to each other (a black
 * zone beside an orange one stays black), no colour is pushed (Natural; Vivid is applied once, at the sample), and a
 * bright, nearly neutral picture is marked [FilmLight.pale] so the room takes a softer spill instead of going grey.
 */
internal fun filmLightOf(lit: com.nuvio.tv.thor.ds.ScreenLit?, dim: Float): FilmLight {
    if (lit == null) return FilmLight.DEFAULT.copy(k = FilmLight.DEFAULT.k * dim)
    val z = lit.zones
    val n = lit.count
    if (n == 0) return FilmLight.DEFAULT.copy(k = 0f)
    var y = 0f; var top = 0f
    val mean = FloatArray(3)
    for (i in 0 until n) {
        val r = z[i * 3]; val g = z[i * 3 + 1]; val b = z[i * 3 + 2]
        y += 0.2126f * r + 0.7152f * g + 0.0722f * b
        top = max(top, max(r, max(g, b)))
        mean[0] += r; mean[1] += g; mean[2] += b
    }
    y /= n
    for (c in 0 until 3) mean[c] /= n
    val fade = smoothstep(0.005f, 0.025f, y)
    val k = min(0.9f, sqrt(y) * 1.2f) * fade * dim
    if (top < 1e-5f) return FilmLight(Color.Black, Color.Black, 0f, List(n) { Color.Black })
    fun col(r: Float, g: Float, b: Float, over: Float) = com.nuvio.tv.thor.ds.linearToColor(r / over, g / over, b / over)
    val edge = List(n) { i -> col(z[i * 3], z[i * 3 + 1], z[i * 3 + 2], top) }
    val from = if (n >= 4) n / 4 else 0
    val to = if (n >= 4) n - n / 4 else n
    val mid = FloatArray(3)
    for (i in from until to) for (c in 0 until 3) mid[c] += z[i * 3 + c] / (to - from)
    val wall = FloatArray(3) { (lit.left[it] + lit.right[it]) / 2f }
    val wallTop = max(top, max(wall[0], max(wall[1], wall[2])))
    // Bright and nearly neutral (white, a pale sky): above 55% luminance with the colour's channels within 0.10.
    val shown = com.nuvio.tv.thor.ds.linearToColor(mean[0], mean[1], mean[2])
    val spread = max(shown.red, max(shown.green, shown.blue)) - min(shown.red, min(shown.green, shown.blue))
    val pale = smoothstep(0.55f, 0.7f, y) * (1f - smoothstep(0.06f, 0.10f, spread))
    return FilmLight(col(mid[0], mid[1], mid[2], top), col(wall[0], wall[1], wall[2], wallTop), k, edge, pale)
}

private fun smoothstep(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}


// ------------------------------------------------------------------------------------------------ who sits where

private fun guestsOf(
    party: ActiveParty,
    mine: TheaterLook?,
    looks: Map<String, String>,
    reacted: Map<String, Pair<String, Long>>,
    arrived: Map<String, Long>,
    bubbles: Map<String, Pair<String, Long>>,
    thrown: Map<String, Long>,
): List<Guest> {
    fun statusOf(id: String): GuestStatus {
        val p = party.presence[id] ?: return GuestStatus.Watching
        return when {
            p.mediaKey != null && p.mediaKey != party.media.key -> GuestStatus.Away
            p.status == com.nuvio.tv.core.party.PartyMemberStatus.Browsing -> GuestStatus.Away
            p.status == com.nuvio.tv.core.party.PartyMemberStatus.Loading ||
                p.status == com.nuvio.tv.core.party.PartyMemberStatus.Buffering ||
                p.status == com.nuvio.tv.core.party.PartyMemberStatus.Behind -> GuestStatus.Waiting
            else -> GuestStatus.Watching
        }
    }
    // You in the middle of the front row; everyone else in the order they came, keeping their seats.
    val ordered = party.members.sortedBy { if (it.id == party.memberId) 0 else 1 }
    return ordered.mapIndexed { order, m ->
        val me = m.id == party.memberId
        val r = reacted[m.id]
        val b = bubbles[m.id]
        Guest(
            m.id, m.displayName,
            (if (me) mine else TheaterLook.decode(looks[m.id])) ?: TheaterLook.of(m.id, m.displayName, m.avatarColor),
            TheaterScene.seatFor(order), me, arrived[m.id] ?: 0L, r?.first, r?.second ?: 0L,
            host = m.id == party.hostMemberId, status = statusOf(m.id),
            bubble = b?.first, bubbleAt = b?.second ?: 0L, throwAt = thrown[m.id] ?: 0L,
        )
    }
}

private fun emojiColor(emoji: String): Color = when (emoji) {
    "😂" -> Color(0xFFFFD23F)
    "😮" -> Color(0xFF3FD8FF)
    "😍" -> Color(0xFFFF4FA3)
    "😭" -> Color(0xFF4F7BFF)
    "👏" -> Color(0xFFFFA23F)
    "🔥" -> Color(0xFFFF4A1C)
    else -> Color.White
}

// ------------------------------------------------------------------------------------------------ chat

/** Party chat (page 06): the room slides up to the nearest three, the sheet below with messages, quick replies and a line to type in. */
@Composable
private fun ChatSheet(px: Px, messages: List<com.nuvio.tv.core.party.PartyChatMessage>, guests: List<Guest>, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val looks = guests.associate { it.name to it.look }
    // Stay with the newest, unless they've scrolled up to read (by the newest's key: a full chat stays at 200).
    var replyFocus by remember { mutableStateOf(-1) }
    val replies = rememberLazyListState()
    ControllerLayer { code ->
        when (code) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { replyFocus = (replyFocus - 1).coerceAtLeast(0); true }
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { replyFocus = (replyFocus + 1).coerceAtMost(QUICK_REPLIES.lastIndex); true }
            android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_DPAD_CENTER ->
                if (replyFocus >= 0) { onSend(QUICK_REPLIES[replyFocus]); true } else { replyFocus = 0; true }
            else -> false
        }
    }
    LaunchedEffect(replyFocus) { if (replyFocus >= 0) replies.animateScrollToItem((replyFocus - 1).coerceAtLeast(0)) }
    LaunchedEffect(messages.lastOrNull()?.key) {
        val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (messages.isNotEmpty() && last >= messages.size - 3) list.animateScrollToItem(messages.size - 1)
    }
    fun send() {
        if (text.isNotBlank()) { onSend(text.trim()); text = "" }
    }
    Column(
        Modifier.fillMaxSize().padding(top = px(384f)).clip(RoundedCornerShape(topStart = px(48f), topEnd = px(48f)))
            .background(INK).imePadding(),
    ) {
        Box(Modifier.fillMaxWidth().height(px(151f))) {
            Text("Party chat", color = PAPER, fontSize = px.sp(51f), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = px(36f), top = px(44f)))
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = px(19f), end = px(36f)).width(px(248f)).height(px(132f))
                    .clip(RoundedCornerShape(px(40f))).background(SURFACE).clickable { TheaterUi.chat.value = false },
                contentAlignment = Alignment.Center,
            ) { Text("Close", color = PAPER, fontSize = px.sp(35f), fontWeight = FontWeight.Bold) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = px(36f))) {
            if (messages.isEmpty()) item {
                Text("No messages yet. Say hi, or send a reaction.", color = MUTED, fontSize = px.sp(35f), modifier = Modifier.padding(vertical = px(28f)))
            }
            items(messages.size, key = { messages[it].key }) { i ->
                val m = messages[i]
                val name = if (m.mine) "You" else (m.guest ?: m.name)
                val color = (if (m.mine) guests.firstOrNull { it.me }?.look else looks[m.guest ?: m.name])?.topColor ?: GOLD
                Row(Modifier.fillMaxWidth().height(px(91f)), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(px(70f)).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                        Text((m.guest ?: m.name).take(1).uppercase(), color = INK, fontSize = px.sp(33f), fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(px(28f)))
                    Text(name, color = color, fontSize = px.sp(35f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(px(168f)))
                    Text(m.body, color = PAPER, fontSize = px.sp(35f), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        LazyRow(Modifier.fillMaxWidth().padding(top = px(12f)), state = replies, horizontalArrangement = Arrangement.spacedBy(px(14f)), contentPadding = PaddingValues(horizontal = px(36f))) {
            items(QUICK_REPLIES.size) { i ->
                val on = i == replyFocus
                Box(
                    Modifier.height(px(132f)).clip(RoundedCornerShape(px(40f))).background(if (on) RAISED else SURFACE)
                        .border(if (on) px(5f) else 0.dp, if (on) GOLD else Color.Transparent, RoundedCornerShape(px(40f)))
                        .clickable { onSend(QUICK_REPLIES[i]) }
                        .padding(horizontal = px(56f)),
                    contentAlignment = Alignment.Center,
                ) { Text(QUICK_REPLIES[i], color = PAPER, fontSize = px.sp(35f), fontWeight = FontWeight.Bold, maxLines = 1) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = px(36f), end = px(36f), top = px(25f), bottom = px(43f)), horizontalArrangement = Arrangement.spacedBy(px(17f))) {
            Box(Modifier.weight(1f).height(px(143f)).clip(RoundedCornerShape(px(50f))).background(RAISED).padding(horizontal = px(48f)), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text("Message the party", color = MUTED, fontSize = px.sp(35f), fontWeight = FontWeight.Bold)
                BasicTextField(
                    value = text, onValueChange = { text = it.take(300) }, singleLine = true,
                    textStyle = TextStyle(color = PAPER, fontSize = px.sp(35f), fontWeight = FontWeight.Bold),
                    cursorBrush = SolidColor(GOLD),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(
                Modifier.width(px(160f)).height(px(143f)).clip(RoundedCornerShape(px(50f))).background(GOLD).clickable { send() },
                contentAlignment = Alignment.Center,
            ) { Text("Send", color = INK, fontSize = px.sp(35f), fontWeight = FontWeight.Bold) }
        }
    }
}

// ------------------------------------------------------------------------------------------------ my look

/**
 * My look (page 07): your character big, from the front (tap it to turn round), and five rows of choices: skin, hair,
 * hair colour, shirt, eyes. Save keeps it; B leaves it as it was.
 */
@Composable
internal fun LookEditor(start: TheaterLook, onDone: () -> Unit) {
    var look by remember { mutableStateOf(start) }
    var back by remember { mutableStateOf(false) }
    var row by remember { mutableStateOf(-1) }
    fun step(d: Int) {
        look = when (row) {
            0 -> look.copy(skin = (look.skin + d).mod(TheaterLook.SKINS.size))
            1 -> look.copy(hair = (look.hair + d).mod(HairStyle.entries.size))
            2 -> look.copy(hairColor = (look.hairColor + d).mod(TheaterLook.HAIR_COLORS.size))
            3 -> look.copy(top = (look.top + d).mod(TheaterLook.TOPS.size))
            4 -> look.copy(eyes = (look.eyes + d).mod(EyeStyle.entries.size))
            else -> look
        }
    }
    ControllerLayer { code ->
        when (code) {
            android.view.KeyEvent.KEYCODE_DPAD_UP -> { row = (row - 1).coerceAtLeast(0); true }
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> { row = (row + 1).coerceAtMost(4); true }
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { if (row < 0) row = 0; step(-1); true }
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { if (row < 0) row = 0; step(1); true }
            android.view.KeyEvent.KEYCODE_BUTTON_X -> { back = !back; true }
            android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_BUTTON_START, android.view.KeyEvent.KEYCODE_DPAD_CENTER -> {
                TheaterPrefs.setMine(look); onDone(); true
            }
            else -> false
        }
    }
    val turn by animateFloatAsState(if (back) 1f else 0f, tween(220), label = "turn")
    BoxWithConstraints(Modifier.fillMaxSize().background(INK)) {
        val px = Px(maxWidth / 1080f, LocalDensity.current)
        Canvas(Modifier.fillMaxWidth().height(px(538f)).clipToBounds().pointerInput(Unit) { detectTapGestures { back = !back } }) {
            val s = size.width / 1080f
            withTransform({ scale(s, s, Offset.Zero) }) {
                drawRect(Brush.radialGradient(listOf(Color(0xFF7A4A1E).copy(alpha = 0.55f), Color.Transparent), Offset(175f, 0f), 520f), Offset.Zero, Size(1080f, 538f))
                drawRect(Brush.radialGradient(listOf(Color(0xFF6A1A2A).copy(alpha = 0.6f), Color.Transparent), Offset(540f, 330f), 420f), Offset.Zero, Size(1080f, 538f))
                // Turning round: squeezed to 72% by halfway, the other side, and out again.
                val squeeze = 1f - 0.28f * (1f - kotlin.math.abs(turn * 2f - 1f))
                withTransform({ translate(540f, 323f); scale(1.8f * squeeze, 1.8f, Offset.Zero) }) {
                    drawAvatar(look, front = turn < 0.5f, light = if (turn < 0.5f) null else FilmLight.DEFAULT)
                }
            }
        }
        Text("My look", color = PAPER, fontSize = px.sp(56f), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = px(36f), top = px(38f)))
        Box(
            Modifier.align(Alignment.TopEnd).padding(top = px(21f), end = px(36f)).width(px(253f)).height(px(132f))
                .clip(RoundedCornerShape(px(42f))).background(GOLD).clickable { TheaterPrefs.setMine(look); onDone() },
            contentAlignment = Alignment.Center,
        ) { Text("Save", color = INK, fontSize = px.sp(35f), fontWeight = FontWeight.Bold) }
        Column(Modifier.padding(top = px(545f)), verticalArrangement = Arrangement.spacedBy(px(7f))) {
            ChoiceRow(px, "Skin", row == 0, TheaterLook.SKINS.size, look.skin, { look = look.copy(skin = it) }) { i -> Swatch(px, TheaterLook.SKINS[i]) }
            ChoiceRow(px, "Hair", row == 1, HairStyle.entries.size, look.hair.mod(HairStyle.entries.size), { look = look.copy(hair = it) }) { i ->
                Canvas(Modifier.fillMaxSize().clipToBounds()) {
                    val s = size.width / 134f
                    withTransform({ scale(s, s, Offset.Zero); translate(67f, 74f); scale(0.42f, 0.42f, Offset.Zero) }) {
                        drawAvatar(look.copy(hair = i), front = true, light = null)
                    }
                }
            }
            ChoiceRow(px, "Hair color", row == 2, TheaterLook.HAIR_COLORS.size, look.hairColor, { look = look.copy(hairColor = it) }) { i -> Swatch(px, TheaterLook.HAIR_COLORS[i]) }
            ChoiceRow(px, "Shirt", row == 3, TheaterLook.TOPS.size, look.top, { look = look.copy(top = it) }) { i -> Swatch(px, TheaterLook.TOPS[i]) }
            ChoiceRow(px, "Eyes", row == 4, EyeStyle.entries.size, look.eyes.mod(EyeStyle.entries.size), { look = look.copy(eyes = it) }) { i -> EyesGlyph(EyeStyle.entries[i]) }
        }
    }
}

@Composable
private fun ChoiceRow(px: Px, label: String, active: Boolean, count: Int, chosen: Int, onPick: (Int) -> Unit, tile: @Composable (Int) -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { if (chosen > 3) list.scrollToItem(chosen - 2) }
    LaunchedEffect(chosen, active) { if (active) list.animateScrollToItem((chosen - 2).coerceAtLeast(0)) }
    Row(Modifier.fillMaxWidth().height(px(130f)), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = if (active) GOLD else PAPER, fontSize = px.sp(35f), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = px(36f)).width(px(282f)))
        LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(px(14f)), contentPadding = PaddingValues(end = px(36f))) {
            items(count) { i ->
                val on = i == chosen
                Box(
                    Modifier.width(px(134f)).height(px(130f)).clip(RoundedCornerShape(px(36f))).background(if (on) RAISED else SURFACE)
                        .border(if (on) px(5f) else 0.dp, if (on) GOLD else Color.Transparent, RoundedCornerShape(px(36f)))
                        .clickable { onPick(i) },
                    contentAlignment = Alignment.Center,
                ) { tile(i) }
            }
        }
    }
}

@Composable
private fun Swatch(px: Px, color: Color) = Box(Modifier.size(px(78f)).clip(CircleShape).background(color))

/** The eyes, drawn white on the tile. */
@Composable
private fun EyesGlyph(style: EyeStyle) = Canvas(Modifier.fillMaxSize()) {
    val s = size.width / 134f
    withTransform({ scale(s, s, Offset.Zero); translate(67f, 65f) }) {
        for (side in listOf(-1f, 1f)) {
            val x = 22f * side
            when (style) {
                EyeStyle.Happy -> drawArc(PAPER, 200f, 140f, false, Offset(x - 11f, -4f), Size(22f, 18f), style = Stroke(5f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                EyeStyle.Small -> drawCircle(PAPER, 5f, Offset(x, 0f))
                EyeStyle.Dots -> drawOval(PAPER, Offset(x - 8f, -11f), Size(16f, 22f))
                EyeStyle.Bold -> {
                    drawOval(PAPER, Offset(x - 10f, -2f), Size(20f, 16f))
                    drawLine(PAPER, Offset(x + 12f * side, -18f), Offset(x - 10f * side, -12f), 5f, androidx.compose.ui.graphics.StrokeCap.Round)
                }
                EyeStyle.Glasses -> {
                    drawCircle(PAPER, 17f, Offset(x, 0f), style = Stroke(4f))
                    drawOval(PAPER, Offset(x - 5f, -8f), Size(10f, 16f))
                }
            }
        }
    }
}
