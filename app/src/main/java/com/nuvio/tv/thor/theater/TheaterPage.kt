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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyChat
import com.nuvio.tv.thor.ds.AmbiColors
import com.nuvio.tv.thor.ds.Ambilight
import com.nuvio.tv.thor.ds.DualScreenBridge
import com.nuvio.tv.thor.ds.ThorData
import com.nuvio.tv.thor.ds.ThorFx
import com.nuvio.tv.thor.theater.TheaterScene.drawTheater

private val Surface = Color(0xFF15181B)
private val Muted = Color(0xFF9AA1A8)

/** Seats filled in this order: the middle of the party's row first, then outwards, then the rows ahead. */
private val FILL = listOf(2, 1, 3, 0, 4, 7, 6, 8, 5, 9, 12, 11, 13, 10, 14)
private const val MY_USUAL_SEAT = 2

/** The picture's light, as the theater uses it (from Ambilight's colours, or fixed for pictures of the look). */
data class TheaterLight(val left: Int, val right: Int, val average: Int, val brightness: Float, val pulse: Float)

internal fun AmbiColors.forTheater(): TheaterLight {
    val all = edge.ifEmpty { listOf(left, right) }
    val r = all.sumOf { android.graphics.Color.red(it) } / all.size
    val g = all.sumOf { android.graphics.Color.green(it) } / all.size
    val b = all.sumOf { android.graphics.Color.blue(it) } / all.size
    val average = android.graphics.Color.rgb(r, g, b)
    return TheaterLight(left, right, average, Color(average).luminance().coerceIn(0f, 1f), pulse)
}

/** The popcorn message in the party chat: "🍿 → Name". Other Nuvio apps show it as a line of chat. */
private const val POPCORN = "🍿 → "

private val QUICK_REPLIES = listOf("LOL", "No way!", "Pause?", "Rewind that", "This part 🔥", "brb", "I'm back", "Good night!")

/**
 * The remote's Theater tab: the watch party as a movie theater, like the Xbox 360's Netflix parties and past them.
 * Everyone sits in the row along the bottom, seen from behind, looking up at the top screen; the film's own picture
 * spills down as the projector's light and lights them (from Ambilight); the house lights come up on pause. Reactions are
 * acted out (cheer, clap, laugh, gasp, hearts, tears) and flash the joystick lights; chat appears in speech bubbles;
 * tap someone to throw popcorn at them, tap an empty seat to move there. The host wears a crown; anyone whose player is
 * loading or buffering shows a spinner, and anyone in the menus is faded. Y opens the emote bar on the controller.
 */
@Composable
internal fun TheaterTab(cinema: Boolean = false) {
    val context = LocalContext.current
    remember { TheaterPrefs.init(context.applicationContext); 0 }
    val repo = remember { ThorData.deps()?.partyRepository() }
    val party = repo?.state?.collectAsState()?.value?.party
    if (repo == null || party == null) {
        if (cinema) SoloCinema() else Text("Join or start a watch party to fill the theater.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
        return
    }
    val player by DualScreenBridge.state.collectAsState()
    val playing = player?.isPlaying ?: false
    val lighting by TheaterPrefs.lighting.collectAsState()
    val mine by TheaterPrefs.mine.collectAsState()
    val seatPick by TheaterPrefs.seat.collectAsState()
    val pad by com.nuvio.tv.thor.ds.DualScreenGamepad.ui.collectAsState()
    val messages by repo.chat.messages.collectAsState()
    val partyPlayback by repo.playback.collectAsState()
    var editing by remember { mutableStateOf(false) }
    var chatting by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary

    // Reactions (by name, as the party sends them), arrivals (by member id), speech bubbles and popcorn.
    val reacted = remember { mutableStateMapOf<String, Pair<String, Long>>() }
    val arrived = remember { mutableStateMapOf<String, Long>() }
    val bubbles = remember { mutableStateMapOf<String, Pair<String, Long>>() }
    val thrown = remember { mutableStateMapOf<String, Long>() }
    val flying = remember { androidx.compose.runtime.mutableStateListOf<Pair<Pair<String, String>, Long>>() }
    val seen = remember { mutableSetOf<String>().apply { messages.forEach { add(it.key) } } }
    val known = remember { mutableSetOf<String>().apply { party.members.forEach { add(it.id) } } }
    var banner by remember { mutableStateOf<Pair<String, Long>?>(null) }

    LaunchedEffect(repo) {
        repo.chat.reactions.collect { r ->
            reacted[r.name] = r.emoji to SystemClock.uptimeMillis()
            ThorFx.flash(emojiColor(r.emoji).toArgb(), 380L)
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
            if (text != null) banner = text to SystemClock.uptimeMillis()
        }
    }
    // Who paused or played, from the party's playback.
    LaunchedEffect(partyPlayback?.seq) {
        val pb = partyPlayback ?: return@LaunchedEffect
        val who = party.member(pb.memberId)?.displayName ?: return@LaunchedEffect
        if (pb.memberId == party.memberId) return@LaunchedEffect
        banner = (if (pb.paused) "$who paused" else "$who pressed play") to SystemClock.uptimeMillis()
    }
    // New chat: a bubble over the sender, or popcorn flying.
    LaunchedEffect(messages.size) {
        val now = SystemClock.uptimeMillis()
        messages.filter { it.key !in seen }.forEach { m ->
            seen += m.key
            val sender = m.guest ?: m.name
            if (m.body.startsWith(POPCORN)) {
                val target = m.body.removePrefix(POPCORN).trim()
                thrown[sender] = now
                flying += (sender to target) to now
                if (target == party.member(party.memberId)?.displayName) ThorFx.tap(context, strong = false)
            } else {
                bubbles[sender] = m.body to now
            }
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

    val guests = guestsOf(party, mine, seatPick, reacted, arrived, bubbles, thrown)
    val byName = guests.associateBy { it.name }
    val throws = flying.mapNotNull { (who, at) ->
        val from = byName[who.first]?.seat ?: return@mapNotNull null
        val to = byName[who.second]?.seat ?: return@mapNotNull null
        Throw(from, to, at)
    }
    val me = guests.firstOrNull { it.me }
    fun throwAt(target: Guest) = repo.chat.send(POPCORN + target.name)

    // The controller's emote bar sends from here.
    androidx.compose.runtime.DisposableEffect(repo) {
        com.nuvio.tv.thor.ds.TheaterControls.onEmote = { index ->
            val emoji = PartyChat.REACTIONS.getOrNull(index)
            if (emoji != null) repo.react(emoji)
            else guests.firstOrNull { !it.me }?.let { throwAt(it) } // popcorn: at the nearest friend
        }
        Ambilight.theaterOpen = true
        onDispose {
            com.nuvio.tv.thor.ds.TheaterControls.onEmote = null
            Ambilight.theaterOpen = false
        }
    }

    if (editing) {
        LookEditor(mine ?: me?.look ?: TheaterLook.of(party.memberId, "", null), onDone = { editing = false })
        return
    }
    if (chatting) {
        PartyChatView(repo, accent, onTheater = { chatting = false })
        return
    }

    // Everyone waiting on someone's player (Jellyfin SyncPlay-style): who.
    val waitingOn = guests.filter { it.status == GuestStatus.Waiting }.map { it.name }

    if (cinema) {
        // Cinema view: only the theater, the whole screen. A tap on the room brings back the emotes and Exit for a moment.
        var controls by remember { mutableStateOf(0L) }
        val glow by com.nuvio.tv.thor.ds.CinemaView.glow.collectAsState()
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (glow) com.nuvio.tv.thor.ds.CinemaGlow { controls = SystemClock.uptimeMillis() } else
            TheaterView(
                guests, playing, front = false, lighting = lighting, modifier = Modifier.fillMaxSize(), throws = throws,
                onBackground = { controls = SystemClock.uptimeMillis() },
            ) { seat: Int ->
                val target = guests.firstOrNull { it.seat == seat }
                when {
                    target == null -> TheaterPrefs.setSeat(seat)
                    !target.me -> throwAt(target)
                    else -> controls = SystemClock.uptimeMillis()
                }
            }
            val nowMs = SystemClock.uptimeMillis()
            val line = if (partyPlayback?.waiting == true && waitingOn.isNotEmpty()) "Waiting for " + waitingOn.joinToString(", ") + "…"
                else banner?.takeIf { nowMs - it.second < 3_500L }?.first
            if (line != null) {
                Text(
                    line, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            if (banner != null) LaunchedEffect(banner) { kotlinx.coroutines.delay(3_600L); banner = null }
            CinemaControls(controls, onHide = { controls = 0L }) {
                (PartyChat.REACTIONS + "🍿").forEachIndexed { index, emoji ->
                    val focused = pad.emoteIndex == index
                    Box(
                        Modifier.size(46.dp).clip(CircleShape).background(if (focused) accent.copy(alpha = 0.4f) else Color.Black.copy(alpha = 0.55f))
                            .clickable {
                                controls = SystemClock.uptimeMillis()
                                if (emoji == "🍿") guests.firstOrNull { !it.me }?.let { throwAt(it) } else repo.react(emoji)
                            },
                        contentAlignment = Alignment.Center,
                    ) { Text(emoji, fontSize = 21.sp) }
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
            TheaterView(guests, playing, front = false, lighting = lighting, modifier = Modifier.fillMaxSize(), throws = throws) { seat: Int ->
                val target = guests.firstOrNull { it.seat == seat }
                when {
                    target == null -> TheaterPrefs.setSeat(seat)
                    !target.me -> throwAt(target)
                }
            }
            // News along the top: who joined, left, paused.
            val b = banner
            val nowMs = SystemClock.uptimeMillis()
            val line = when {
                partyPlayback?.waiting == true && waitingOn.isNotEmpty() -> "Waiting for " + waitingOn.joinToString(", ") + "…"
                b != null && nowMs - b.second < 3_500L -> b.first
                else -> null
            }
            if (line != null) {
                Text(
                    line, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            if (banner != null) LaunchedEffect(banner) { kotlinx.coroutines.delay(3_600L); banner = null }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            (PartyChat.REACTIONS + "🍿").forEachIndexed { index, emoji ->
                val focused = pad.emoteIndex == index
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(if (focused) accent.copy(alpha = 0.35f) else Surface)
                        .border(if (focused) 2.dp else 0.dp, if (focused) accent else Color.Transparent, CircleShape)
                        .clickable {
                            if (emoji == "🍿") guests.firstOrNull { !it.me }?.let { throwAt(it) } else repo.react(emoji)
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(emoji, fontSize = 19.sp) }
            }
            Spacer(Modifier.weight(1f))
            Chip("Chat", selected = false, accent = accent) { chatting = true }
            Chip("⛶", selected = false, accent = accent) { com.nuvio.tv.thor.ds.CinemaView.open() }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (pad.emoteIndex >= 0) "◀ ▶ pick · A send · B close" else "Tap a friend to throw popcorn · Y emotes",
                color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f),
            )
            Chip("Lights", selected = lighting, accent = accent) { TheaterPrefs.setLighting(!lighting) }
            Chip("My look", selected = false, accent = accent) { editing = true }
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Color.Black else Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(if (selected) accent else Surface).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/** The theater itself, drawn live; [onSeat] gets the seat under a tap. */
@Composable
internal fun TheaterView(
    guests: List<Guest>, playing: Boolean, front: Boolean, lighting: Boolean, modifier: Modifier,
    /** Pictures for checking the look: a fixed light and moment instead of the live ones. */
    still: Pair<TheaterLight?, Long>? = null,
    throws: List<Throw> = emptyList(),
    onBackground: () -> Unit = {},
    onSeat: (Int) -> Unit = {},
) {
    val strip by Ambilight.ambientStrip.collectAsState()
    val pictureImage = remember(strip) { strip?.asImageBitmap() }
    val text = rememberTextMeasurer()
    val live by Ambilight.colors.collectAsState()
    val picture = if (still != null) still.first else live?.forTheater()
    val house by animateFloatAsState(if (playing && picture != null) 0f else 1f, tween(if (playing) 2_400 else 1_200), label = "house")
    val now by produceState(still?.second ?: SystemClock.uptimeMillis()) {
        if (still == null) while (true) withFrameMillis { value = SystemClock.uptimeMillis() }
    }
    val p = picture
    val light = RoomLight(
        left = p?.let { Color(it.left) } ?: Color(0xFF8090B0),
        right = p?.let { Color(it.right) } ?: Color(0xFF8090B0),
        average = p?.let { Color(it.average) } ?: Color(0xFF8090B0),
        brightness = p?.brightness ?: 0.25f,
        pulse = p?.pulse ?: 0f,
        house = house,
        filmOn = lighting,
    )
    Canvas(
        modifier.pointerInput(front) {
            detectTapGestures { o ->
                val seat = TheaterScene.seatAt(o, size.width.toFloat(), size.height.toFloat(), front)
                if (seat != null) onSeat(seat) else onBackground()
            }
        },
    ) {
        now.let { drawTheater(guests, light, front, it, text, throws, if (still == null) pictureImage else null) }
    }
}

private fun guestsOf(
    party: ActiveParty,
    mine: TheaterLook?,
    seatPick: Int,
    reacted: Map<String, Pair<String, Long>>,
    arrived: Map<String, Long>,
    bubbles: Map<String, Pair<String, Long>> = emptyMap(),
    thrown: Map<String, Long> = emptyMap(),
): List<Guest> {
    val taken = mutableSetOf<Int>()
    val me = party.members.firstOrNull { it.id == party.memberId }
    val mySeat = seatPick.takeIf { it in 0 until TheaterScene.SEATS } ?: MY_USUAL_SEAT
    val out = ArrayList<Guest>()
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
    fun guest(m: com.nuvio.tv.core.party.PartyMember, seat: Int, isMe: Boolean, look: TheaterLook): Guest {
        val r = reacted[m.displayName]
        val b = bubbles[m.displayName]
        return Guest(
            m.id, m.displayName, look, seat, isMe, arrived[m.id] ?: 0L, r?.first, r?.second ?: 0L,
            host = m.id == party.hostMemberId, status = statusOf(m.id),
            bubble = b?.first, bubbleAt = b?.second ?: 0L, throwAt = thrown[m.displayName] ?: 0L,
        )
    }
    if (me != null) {
        taken += mySeat
        out += guest(me, mySeat, true, mine ?: TheaterLook.of(me.id, me.displayName, me.avatarColor))
    }
    party.members.filter { it.id != party.memberId }.forEach { m ->
        val seat = FILL.firstOrNull { it !in taken } ?: return@forEach
        taken += seat
        out += guest(m, seat, false, TheaterLook.of(m.id, m.displayName, m.avatarColor))
    }
    return out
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

// ------------------------------------------------------------------------------------------------ my look

/** Pick your own character: skin, hair, hair colour, top and eyes, seen in the theater as you change them. */
@Composable
private fun LookEditor(start: TheaterLook, onDone: () -> Unit) {
    var look by remember { mutableStateOf(start) }
    Column(Modifier.fillMaxSize()) {
        TheaterView(
            listOf(Guest("me", "You", look, 2, true)), playing = false, front = true, lighting = true,
            modifier = Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(16.dp)),
        )
        Spacer(Modifier.height(10.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Swatches("Skin", TheaterLook.SKINS, look.skin) { look = look.copy(skin = it) }
            Choices("Hair", TheaterLook.HAIR_NAMES, look.hair) { look = look.copy(hair = it) }
            Swatches("Hair colour", TheaterLook.HAIR_COLORS, look.hairColor) { look = look.copy(hairColor = it) }
            Swatches("Top", TheaterLook.TOPS, look.top) { look = look.copy(top = it) }
            Choices("Eyes", TheaterLook.EYE_NAMES, look.eyes) { look = look.copy(eyes = it) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Save", selected = true, accent = MaterialTheme.colorScheme.primary) { TheaterPrefs.setMine(look); onDone() }
            Chip("Cancel", selected = false, accent = MaterialTheme.colorScheme.primary) { onDone() }
        }
    }
}

@Composable
private fun Swatches(title: String, colors: List<Color>, chosen: Int, onPick: (Int) -> Unit) {
    Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Muted)
    Spacer(Modifier.height(6.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(colors) { i, c ->
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(c)
                    .border(if (i == chosen) 3.dp else 1.dp, if (i == chosen) Color.White else Color.White.copy(alpha = 0.15f), CircleShape)
                    .clickable { onPick(i) },
            )
        }
    }
}

@Composable
private fun Choices(title: String, names: List<String>, chosen: Int, onPick: (Int) -> Unit) {
    Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Muted)
    Spacer(Modifier.height(6.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(names) { i, name -> Chip(name, selected = i == chosen.mod(names.size), accent = MaterialTheme.colorScheme.primary) { onPick(i) } }
    }
}


// ------------------------------------------------------------------------------------------------ chat

/** The party's chat on the bottom screen: messages, reactions, and a line to type in. */
@Composable
private fun PartyChatView(repo: com.nuvio.tv.core.party.PartyRepository, accent: Color, onTheater: () -> Unit) {
    val state by repo.state.collectAsState()
    val party = state.party ?: return
    val messages by repo.chat.messages.collectAsState()
    var text by remember { mutableStateOf("") }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) list.animateScrollToItem(messages.size - 1) }
    fun send() {
        if (text.isNotBlank()) {
            repo.chat.send(text.trim())
            text = ""
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(party.members.joinToString("  ·  ") { it.displayName }, color = Muted, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
            Chip("Theater", selected = false, accent = accent, onClick = onTheater)
        }
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (messages.isEmpty()) item { Text("No messages yet. Say hi, or send a reaction.", color = Muted, fontSize = 14.sp) }
            items(messages.size, key = { messages[it].key }) { i ->
                val m = messages[i]
                Row {
                    Text((m.guest ?: m.name) + "  ", color = if (m.mine) accent else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(m.body, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, maxLines = 4)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PartyChat.REACTIONS.forEach { emoji ->
                Box(Modifier.size(42.dp).clip(CircleShape).background(Surface).clickable { repo.react(emoji) }, contentAlignment = Alignment.Center) {
                    Text(emoji, fontSize = 20.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        // Quick replies, one tap each (as in console party chat): no typing mid-film.
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(QUICK_REPLIES.size) { i -> Chip(QUICK_REPLIES[i], selected = false, accent = accent) { repo.chat.send(QUICK_REPLIES[i]) } }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(23.dp)).background(Surface).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text("Message", color = Muted, fontSize = 15.sp)
                androidx.compose.foundation.text.BasicTextField(
                    value = text, onValueChange = { text = it.take(300) }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Send),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSend = { send() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.size(8.dp))
            Chip("Send", selected = true, accent = accent) { send() }
        }
    }
}


// ------------------------------------------------------------------------------------------------ cinema view

/** Cinema view with no party: you in your seat, the film lighting the room. */
@Composable
private fun SoloCinema() {
    val mine by TheaterPrefs.mine.collectAsState()
    val seatPick by TheaterPrefs.seat.collectAsState()
    val lighting by TheaterPrefs.lighting.collectAsState()
    val player by DualScreenBridge.state.collectAsState()
    var controls by remember { mutableStateOf(0L) }
    val glow by com.nuvio.tv.thor.ds.CinemaView.glow.collectAsState()
    val me = Guest("me", "You", mine ?: TheaterLook.of("me", "You", null), seatPick.takeIf { it in 0 until TheaterScene.SEATS } ?: MY_USUAL_SEAT, true)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (glow) com.nuvio.tv.thor.ds.CinemaGlow { controls = SystemClock.uptimeMillis() } else
        TheaterView(
            listOf(me), player?.isPlaying ?: false, front = false, lighting = lighting, modifier = Modifier.fillMaxSize(),
            onBackground = { controls = SystemClock.uptimeMillis() },
        ) { seat: Int ->
            if (seat != me.seat) TheaterPrefs.setSeat(seat) else controls = SystemClock.uptimeMillis()
        }
        CinemaControls(controls, onHide = { controls = 0L }) {}
    }
}

/** What a tap brings up over cinema view for a few seconds: Exit, and [content] along the bottom (the emotes). */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.CinemaControls(shownAt: Long, onHide: () -> Unit, content: @Composable () -> Unit) {
    if (shownAt == 0L) return
    LaunchedEffect(shownAt) {
        kotlinx.coroutines.delay(4_000L)
        onHide()
    }
    val glow by com.nuvio.tv.thor.ds.CinemaView.glow.collectAsState()
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
    ) {
        Text(
            if (glow) "Theater" else "Glow", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(20.dp))
                .background(Color.Black.copy(alpha = 0.6f)).clickable { com.nuvio.tv.thor.ds.CinemaView.toggleGlow() }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
        Text(
            "Exit", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(20.dp))
                .background(Color.Black.copy(alpha = 0.6f)).clickable { com.nuvio.tv.thor.ds.CinemaView.close() }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
    ) { content() }
}
