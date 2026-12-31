package com.nuvio.tv.thor.theater

import android.os.SystemClock
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyChat
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.thor.bottom.BrightnessRow
import com.nuvio.tv.thor.bottom.Label
import com.nuvio.tv.thor.bottom.Pill
import com.nuvio.tv.thor.bottom.RoundButton
import com.nuvio.tv.thor.effects.Ambilight
import com.nuvio.tv.thor.effects.Rumble
import com.nuvio.tv.thor.theater.TheaterScene.drawTheater
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import com.nuvio.tv.livetv.mui.Mui

/** Seats filled in this order: the middle of the front row first, then outwards and back. */
private val FILL = listOf(2, 1, 3, 7, 6, 8, 0, 4, 5, 9)
private const val MY_USUAL_SEAT = 7

/**
 * The watch party as a movie theater on the Thor's bottom screen, like Netflix parties on the Xbox 360: everyone in a
 * seat with their name over their head, seen from behind them or from the screen. The film lights the room and the
 * characters; the house lights come up on pause; reactions pop over heads, flash the joystick lights and tap the motors,
 * and so does someone arriving. Tap an empty seat to move there.
 */
@Composable
internal fun TheaterPage(activity: ComponentActivity, repo: PartyRepository, vm: PlayerViewModel?) {
    val context = LocalContext.current
    remember { TheaterPrefs.init(context.applicationContext); 0 }
    val state by repo.state.collectAsState()
    val party = state.party ?: return
    val playing = vm?.uiState?.collectAsState()?.value?.isPlaying ?: false
    val front by TheaterPrefs.front.collectAsState()
    val lighting by TheaterPrefs.lighting.collectAsState()
    val mine by TheaterPrefs.mine.collectAsState()
    val seatPick by TheaterPrefs.seat.collectAsState()
    var editing by remember { mutableStateOf(false) }

    // Reactions (by name, as the party sends them) and arrivals (by member id).
    val reacted = remember { mutableStateMapOf<String, Pair<String, Long>>() }
    val arrived = remember { mutableStateMapOf<String, Long>() }
    val known = remember { mutableSetOf<String>().apply { party.members.forEach { add(it.id) } } }
    LaunchedEffect(repo) {
        repo.chat.reactions.collect { r ->
            reacted[r.name] = r.emoji to SystemClock.uptimeMillis()
            Ambilight.flash(emojiColor(r.emoji).toArgb(), 380L)
            Rumble.tap(strong = false)
        }
    }
    val ids = party.members.map { it.id }
    LaunchedEffect(ids) {
        val fresh = ids.filter { it !in known }
        known.clear(); known.addAll(ids)
        if (fresh.isEmpty()) return@LaunchedEffect
        val now = SystemClock.uptimeMillis()
        fresh.forEach { arrived[it] = now }
        val first = party.members.first { it.id == fresh.first() }
        Ambilight.flash(TheaterLook.of(first.id, first.displayName, first.avatarColor).topColor.toArgb(), 700L)
        Rumble.tap(strong = true)
    }

    val guests = guestsOf(party, mine, seatPick, reacted, arrived)

    if (editing) {
        LookEditor(mine ?: guests.firstOrNull { it.me }?.look ?: TheaterLook.of(party.memberId, "", null), onDone = { editing = false })
        return
    }

    Column(Modifier.fillMaxSize()) {
        TheaterView(guests, playing, front, lighting, Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp))) { seat: Int ->
            if (guests.none { it.seat == seat }) TheaterPrefs.setSeat(seat)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            PartyChat.REACTIONS.forEach { emoji ->
                Box(Modifier.size(44.dp).clip(CircleShape).background(Mui.Card).clickable { repo.react(emoji) }, contentAlignment = Alignment.Center) {
                    androidx.tv.material3.Text(emoji, fontSize = 21.sp)
                }
            }
            Spacer(Modifier.weight(1f))
            if (vm != null) RoundButton(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, 48.dp, primary = true) { vm.onEvent(PlayerEvent.OnPlayPause) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("From behind", selected = !front) { TheaterPrefs.setFront(false) }
            Pill("From the screen", selected = front) { TheaterPrefs.setFront(true) }
            Pill("Film lighting", selected = lighting) { TheaterPrefs.setLighting(!lighting) }
            Pill("My look") { editing = true }
        }
        BrightnessRow(activity)
    }
}

/** The theater itself, drawn live; [onSeat] gets the seat under a tap. */
@Composable
internal fun TheaterView(
    guests: List<Guest>, playing: Boolean, front: Boolean, lighting: Boolean, modifier: Modifier,
    /** Pictures for checking the look: a fixed light and moment instead of the live ones. */
    still: Pair<Ambilight.Light?, Long>? = null,
    onSeat: (Int) -> Unit = {},
) {
    val text = rememberTextMeasurer()
    val live by Ambilight.light.collectAsState()
    val picture = if (still != null) still.first else live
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
            detectTapGestures { o -> TheaterScene.seatAt(o, size.width.toFloat(), size.height.toFloat(), front)?.let(onSeat) }
        },
    ) {
        now.let { drawTheater(guests, light, front, it, text) }
    }
}

private fun guestsOf(
    party: ActiveParty,
    mine: TheaterLook?,
    seatPick: Int,
    reacted: Map<String, Pair<String, Long>>,
    arrived: Map<String, Long>,
): List<Guest> {
    val taken = mutableSetOf<Int>()
    val me = party.members.firstOrNull { it.id == party.memberId }
    val mySeat = seatPick.takeIf { it in 0 until TheaterScene.SEATS } ?: MY_USUAL_SEAT
    val out = ArrayList<Guest>()
    if (me != null) {
        taken += mySeat
        val r = reacted[me.displayName]
        out += Guest(me.id, me.displayName, mine ?: TheaterLook.of(me.id, me.displayName, me.avatarColor), mySeat, true, arrived[me.id] ?: 0L, r?.first, r?.second ?: 0L)
    }
    party.members.filter { it.id != party.memberId }.forEach { m ->
        val seat = FILL.firstOrNull { it !in taken } ?: return@forEach
        taken += seat
        val r = reacted[m.displayName]
        out += Guest(m.id, m.displayName, TheaterLook.of(m.id, m.displayName, m.avatarColor), seat, false, arrived[m.id] ?: 0L, r?.first, r?.second ?: 0L)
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
            Pill("Save", selected = true) { TheaterPrefs.setMine(look); onDone() }
            Pill("Cancel") { onDone() }
        }
    }
}

@Composable
private fun Swatches(title: String, colors: List<Color>, chosen: Int, onPick: (Int) -> Unit) {
    Label(title, 14.sp, FontWeight.Bold, color = Mui.Dim)
    Spacer(Modifier.height(6.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(colors) { i, c ->
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(c)
                    .border(if (i == chosen) 3.dp else 1.dp, if (i == chosen) Color.White else Mui.Line, CircleShape)
                    .clickable { onPick(i) },
            )
        }
    }
}

@Composable
private fun Choices(title: String, names: List<String>, chosen: Int, onPick: (Int) -> Unit) {
    Label(title, 14.sp, FontWeight.Bold, color = Mui.Dim)
    Spacer(Modifier.height(6.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(names) { i, name -> Pill(name, selected = i == chosen.mod(names.size)) { onPick(i) } }
    }
}
