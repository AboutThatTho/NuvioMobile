package com.nuvio.app.features.player.dualscreen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.party.ActiveParty
import com.nuvio.app.features.party.PartyChat
import com.nuvio.app.features.party.PartyChatContent
import com.nuvio.app.features.party.PartyMember
import com.nuvio.app.features.party.PartyMemberStatus
import com.nuvio.app.features.player.dualscreen.avatar.Avatar3DLook
import com.nuvio.app.features.player.dualscreen.avatar.Avatar3DView
import com.nuvio.app.features.player.dualscreen.avatar.AvatarEngine
import com.nuvio.app.features.player.dualscreen.avatar.AvatarStage
import com.nuvio.app.features.player.dualscreen.avatar.ThorAvatar
import com.nuvio.app.features.thor.Nuvitars
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** In a Watch Together room the bottom screen is the room: everyone's Nuvitar, the chat, or the remote. */
internal object PartyRoomUi {
    enum class Mode(val label: String) { Room("Nuvitars"), Chat("Chat"), Remote("Remote") }

    val mode = MutableStateFlow(Mode.Room)
}

private val Gold = Color(0xFFF5C451)
private val RoomBackground = Color(0xFF07080C)
private const val BUBBLE_MS = 7_000L
private val REACTIONS = listOf("👍", "😂", "😮", "🔥", "👏", "😭")

/** Everyone in the room standing together in 3D, chat bubbles over whoever's talking. Video stays on top. */
@Composable
internal fun PartyRoom(
    party: ActiveParty,
    state: DualScreenPlayerState,
    actions: DualScreenPlayerActions?,
) {
    val mode by PartyRoomUi.mode.collectAsState()
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize().background(RoomBackground)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            RoomHeader(party = party, mode = mode, accent = accent)
            Spacer(Modifier.height(8.dp))
            MiniTransport(state = state, actions = actions, accent = accent)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (mode) {
                    PartyRoomUi.Mode.Chat -> PartyChatContent(members = party.members, modifier = Modifier.fillMaxSize())
                    else -> NuvitarLineup(party = party, accent = accent)
                }
            }
            if (mode == PartyRoomUi.Mode.Room) {
                Spacer(Modifier.height(8.dp))
                QuickChat(accent = accent)
            }
        }
        if (mode == PartyRoomUi.Mode.Room) {
            Text(
                if (ThorAvatar.me.collectAsState().value?.body == null) "Make your Nuvitar" else "Edit mine",
                color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 112.dp, end = 18.dp)
                    .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f))
                    .clickable { com.nuvio.app.features.player.dualscreen.avatar.NuvitarStudio.open.value = true }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        com.nuvio.app.features.player.dualscreen.avatar.NuvitarStudioHost()
    }
}

@Composable
private fun RoomHeader(party: ActiveParty, mode: PartyRoomUi.Mode, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text("Watch Together", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(
                "${party.members.size} in the room · code ${party.code}",
                color = DualMuted, fontSize = 12.sp,
            )
        }
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(DualSurface).padding(3.dp),
        ) {
            PartyRoomUi.Mode.entries.forEach { m ->
                val selected = m == mode
                Text(
                    m.label,
                    color = if (selected) Color.Black else Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) accent else Color.Transparent)
                        .clickable { PartyRoomUi.mode.value = m }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun MiniTransport(state: DualScreenPlayerState, actions: DualScreenPlayerActions?, accent: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(DualSurface).padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(40.dp).clip(CircleShape).background(accent).clickable { actions?.togglePlayback() },
        ) {
            Text(if (state.isPlaying) "❚❚" else "▶", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(state.title, state.episodeLabel).joinToString(" · "),
                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val f = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            Box(Modifier.padding(vertical = 5.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f))) {
                Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(accent))
            }
            Text(
                if (state.durationMs > 0) "${clock(state.positionMs)} / ${clock(state.durationMs)}" else if (state.isLoading) "Loading…" else "",
                color = DualMuted, fontSize = 11.sp,
            )
        }
    }
}

private fun clock(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

private fun statusLabel(status: PartyMemberStatus?): String = when (status) {
    PartyMemberStatus.Ready -> "Watching"
    PartyMemberStatus.Loading -> "Loading…"
    PartyMemberStatus.Buffering -> "Buffering…"
    PartyMemberStatus.Behind -> "Catching up"
    PartyMemberStatus.Browsing -> "Browsing"
    null -> ""
}

@Composable
private fun NuvitarLineup(party: ActiveParty, accent: Color) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val has3d = remember { AvatarEngine.ensure(context) }
    val others by Nuvitars.members.collectAsState()
    val me by ThorAvatar.me.collectAsState()
    val messages by PartyChat.messages.collectAsState()
    val members = party.members.take(6)

    fun bodyOf(m: PartyMember): Avatar3DLook? =
        if (m.id == party.memberId) me?.body
        else others[m.id]?.get("body")?.let { Avatar3DLook.fromJsonString(it.toString()) }

    val withBodies = if (has3d) members.mapNotNull { m -> bodyOf(m)?.let { m to it } } else emptyList()
    val withoutBodies = members.filter { m -> withBodies.none { it.first.id == m.id } }

    // Speech bubbles: the newest message from each person, for a few seconds.
    val bubbles = remember { mutableStateMapOf<String, Pair<String, Long>>() }
    var seenKeys by remember { mutableStateOf<Set<String>?>(null) }
    var stage by remember { mutableStateOf<AvatarStage?>(null) }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); tick = System.currentTimeMillis() } }
    LaunchedEffect(messages) {
        val keys = messages.map { it.key }.toSet()
        val before = seenKeys
        seenKeys = keys
        if (before == null) return@LaunchedEffect // what was there when the room opened isn't news
        messages.filter { it.key !in before }.forEach { msg ->
            bubbles[msg.memberId] = msg.body to System.currentTimeMillis()
            val index = withBodies.indexOfFirst { it.first.id == msg.memberId }
            if (index >= 0) stage?.play(if (msg.body.any { Character.isSurrogate(it) } && msg.body.length <= 4) "Interact" else "Wave", index)
        }
    }
    // Someone new arrives: they wave.
    var lastCount by remember { mutableStateOf(-1) }
    LaunchedEffect(withBodies.size, stage) {
        if (lastCount >= 0 && withBodies.size > lastCount) stage?.play("Wave", withBodies.lastIndex)
        lastCount = withBodies.size
    }

    val stageId by com.nuvio.app.features.player.dualscreen.avatar.ThorStage.current.collectAsState()
    val light = com.nuvio.app.features.player.dualscreen.avatar.NuvitarStages.of(stageId).light
    var picking by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp))) {
    com.nuvio.app.features.player.dualscreen.avatar.StageBackdrop(stageId, Modifier.matchParentSize())
    Column(Modifier.fillMaxSize()) {
        if (withBodies.isNotEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Avatar3DView(
                    looks = withBodies.map { it.second },
                    modifier = Modifier.fillMaxSize(),
                    onStage = { stage = it },
                )
                // Bubbles, one column per Nuvitar (the stage stands them in equal columns).
                Row(Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                    withBodies.forEach { (m, _) ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                            val bubble = bubbles[m.id]?.takeIf { tick - it.second < BUBBLE_MS }
                            SpeechBubble(bubble?.first)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().align(Alignment.BottomCenter)) {
                    withBodies.forEach { (m, _) ->
                        NameTag(party, m, others, Modifier.weight(1f), talking = bubbles[m.id]?.let { tick - it.second < BUBBLE_MS } == true, accent = accent, light = light)
                    }
                }
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    if (has3d) "No Nuvitars in the room yet. Make yours with \"Make your Nuvitar\" (or on Nuvio TV Thor) and it stands here with everyone else's."
                    else "Nuvitars need 3D, which isn't available here.",
                    color = if (light) Color(0xFF3A404A) else DualMuted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp),
                )
            }
        }
        if (withoutBodies.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(withoutBodies) { m ->
                    val talking = bubbles[m.id]?.let { tick - it.second < BUBBLE_MS } == true
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(74.dp)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(m.avatarColor?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: DualSurfaceRaised)
                                .border(if (talking) 3.dp else 0.dp, if (talking) Gold else Color.Transparent, CircleShape),
                        ) {
                            Text(m.displayName.take(1).uppercase(), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            if (!m.avatarUrl.isNullOrBlank()) {
                                AsyncImage(model = m.avatarUrl, contentDescription = m.displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                        }
                        Text(if (m.id == party.memberId) "You" else m.displayName, color = if (light) Color(0xFF15181F) else Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        bubbles[m.id]?.takeIf { talking }?.let {
                            Text(it.first, color = Gold, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    Text(
        "Stage ▾",
        color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f))
            .clickable { picking = true }.padding(horizontal = 12.dp, vertical = 6.dp),
    )
    if (picking) {
        com.nuvio.app.features.player.dualscreen.avatar.StageSheet(stageId, onPick = { com.nuvio.app.features.player.dualscreen.avatar.ThorStage.set(it) }, onClose = { picking = false })
    }
    }
}

@Composable
private fun NameTag(party: ActiveParty, m: PartyMember, others: Map<String, kotlinx.serialization.json.JsonObject>, modifier: Modifier, talking: Boolean, accent: Color, light: Boolean = false) {
    val level = if (m.id == party.memberId) ThorAvatar.me.value?.level
    else (others[m.id]?.get("level") as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull()
    val title = if (m.id == party.memberId) ThorAvatar.me.value?.title?.ifBlank { null }
    else (others[m.id]?.get("title") as? kotlinx.serialization.json.JsonPrimitive)?.content
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.padding(bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (m.id == party.hostMemberId) Text("👑 ", fontSize = 11.sp)
            Text(
                if (m.id == party.memberId) "You" else m.displayName,
                color = if (talking) (if (light) Color(0xFFB07A00) else Gold) else if (light) Color(0xFF15181F) else Color.White,
                fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        val status = if (m.id == party.memberId) null else party.presence[m.id]?.status
        Text(
            listOfNotNull(level?.let { "Lv $it" }, title, statusLabel(status).ifBlank { null }).joinToString(" · "),
            color = if (status == PartyMemberStatus.Buffering || status == PartyMemberStatus.Behind) accent else if (light) Color(0xFF4A5260) else DualMuted,
            fontSize = 10.sp, maxLines = 1,
        )
    }
}

/** Reactions and a one-line message, without leaving the room. */
@Composable
private fun QuickChat(accent: Color) {
    var text by remember { mutableStateOf("") }
    val unread by PartyChat.unread.collectAsState()
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            REACTIONS.forEach { r ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(DualSurface).clickable { PartyChat.send(r) }.padding(vertical = 7.dp),
                ) { Text(r, fontSize = 20.sp) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(50)).background(DualSurfaceRaised).padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (text.isEmpty()) Text("Say something to the room", color = DualMuted, fontSize = 13.sp)
                BasicTextField(
                    value = text,
                    onValueChange = { text = it.take(280) },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { PartyChat.send(text); text = "" } }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (text.isNotBlank()) "Send" else if (unread > 0) "Chat · $unread" else "Chat",
                color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(accent).clickable {
                    if (text.isNotBlank()) { PartyChat.send(text); text = "" } else PartyRoomUi.mode.value = PartyRoomUi.Mode.Chat
                }.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

/** On the remote while in a room: back to the room. */
@Composable
internal fun BoxScopeRoomPill(accent: Color, modifier: Modifier = Modifier) {
    Text(
        "Back to the room",
        color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(accent, Gold)))
            .clickable { PartyRoomUi.mode.value = PartyRoomUi.Mode.Room }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun SpeechBubble(text: String?) {
    AnimatedVisibility(visible = text != null, enter = scaleIn(tween(180)) + fadeIn(tween(180)), exit = fadeOut(tween(300))) {
        Text(
            text.orEmpty(),
            color = Color.Black,
            fontSize = if ((text?.length ?: 0) <= 4) 22.sp else 13.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(4.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
