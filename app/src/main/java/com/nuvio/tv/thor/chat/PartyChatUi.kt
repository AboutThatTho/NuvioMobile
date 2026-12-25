package com.nuvio.tv.thor.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.thor.avatar.AvatarMood
import com.nuvio.tv.thor.avatar.AvatarOrPhoto
import com.nuvio.tv.thor.avatar.AvatarStore
import com.nuvio.tv.thor.avatar.PartyAvatars
import kotlinx.coroutines.delay

private val Gold = Color(0xFFF5C451)

/** The chat over everything (videos included) while in a party. */
@Composable
fun PartyChatOverlay() {
    val party by PartyChat.party.collectAsState()
    val settings by PartyChat.settings.collectAsState()
    val messages by PartyChat.messages.collectAsState()
    val p = party ?: return
    if (!settings.enabled) return
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val visible = messages.takeLast(6).filter { settings.fadeSeconds == 0 || now - it.at < settings.fadeSeconds * 1_000L }
    val latest = messages.lastOrNull()
    val talkingId = latest?.takeIf { now - it.at < 4_000L }?.memberId
    val scale = when (settings.size) { 0 -> 0.85f; 2 -> 1.25f; else -> 1f }
    val alignment = when (settings.position) {
        PartyChat.Position.TopLeft -> Alignment.TopStart
        PartyChat.Position.Top -> Alignment.TopCenter
        PartyChat.Position.TopRight -> Alignment.TopEnd
        PartyChat.Position.Left -> Alignment.CenterStart
        PartyChat.Position.Right -> Alignment.CenterEnd
        PartyChat.Position.BottomLeft -> Alignment.BottomStart
        PartyChat.Position.Bottom -> Alignment.BottomCenter
        PartyChat.Position.BottomRight -> Alignment.BottomEnd
    }
    val showRow = settings.avatars == PartyChat.AvatarMode.Row
    if (visible.isEmpty() && !(showRow && settings.fadeSeconds == 0)) return
    Box(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 32.dp), contentAlignment = alignment) {
        Column(
            modifier = Modifier.widthIn(max = (420 * scale).dp),
            horizontalAlignment = when (settings.position) {
                PartyChat.Position.TopRight, PartyChat.Position.Right, PartyChat.Position.BottomRight -> Alignment.End
                PartyChat.Position.Top, PartyChat.Position.Bottom -> Alignment.CenterHorizontally
                else -> Alignment.Start
            },
            verticalArrangement = Arrangement.spacedBy((6 * scale).dp),
        ) {
            if (showRow) AvatarRow(p, talkingId, scale)
            visible.forEach { message ->
                androidx.compose.runtime.key(message.id) {
                    MessageBubble(message, p, settings, scale, talking = message.memberId == talkingId && message == latest)
                }
            }
        }
    }
}

@Composable
private fun AvatarRow(party: ActiveParty, talkingId: String?, scale: Float) {
    val seen by PartyAvatars.members.collectAsState()
    val mine by AvatarStore.profile.collectAsState()
    Row(horizontalArrangement = Arrangement.spacedBy((8 * scale).dp), verticalAlignment = Alignment.Bottom) {
        party.members.take(6).forEach { member ->
            val talking = member.id == talkingId
            val grow by animateFloatAsState(if (talking) 1.18f else 1f, tween(250), label = "talk")
            val look = if (member.id == party.memberId) mine.look else seen[member.id]?.look
            val body = if (member.id == party.memberId) mine.body else seen[member.id]?.body
            val color = Color(PartyChat.colorFor(member.id, party))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                    AvatarOrPhoto(
                        look, member.avatarUrl, member.avatarColor, member.displayName,
                        Modifier.size((52 * scale).dp, (62 * scale).dp).scale(grow)
                            .border(if (talking) 3.dp else 0.dp, if (talking) color else Color.Transparent, RoundedCornerShape(16.dp)),
                        mood = if (talking) AvatarMood.Happy else AvatarMood.Idle,
                        body = body,
                    )
                    if (talking) {
                        Box(Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                            Text("…", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
                Text(member.displayName, color = color, fontSize = (11 * scale).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = (64 * scale).dp))
            }
        }
    }
}

@Composable
private fun MessageBubble(message: PartyChat.Message, party: ActiveParty, settings: PartyChat.Settings, scale: Float, talking: Boolean) {
    val seen by PartyAvatars.members.collectAsState()
    val mine by AvatarStore.profile.collectAsState()
    val color = Color(PartyChat.colorFor(message.memberId, party))
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    AnimatedVisibility(visible = appeared, enter = fadeIn(tween(250)) + slideInHorizontally(tween(250)) { it / 4 }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape((16 * scale).dp))
                .background(Color.Black.copy(alpha = settings.background))
                .border(if (talking) 2.dp else 0.dp, if (talking) color.copy(alpha = 0.8f) else Color.Transparent, RoundedCornerShape((16 * scale).dp))
                .padding(horizontal = (10 * scale).dp, vertical = (7 * scale).dp),
        ) {
            if (settings.avatars == PartyChat.AvatarMode.Beside) {
                val member = party.members.firstOrNull { it.id == message.memberId }
                val look = if (message.memberId == party.memberId) mine.look else seen[message.memberId]?.look
                val body = if (message.memberId == party.memberId) mine.body else seen[message.memberId]?.body
                val grow by animateFloatAsState(if (talking) 1.12f else 1f, tween(250), label = "talkBeside")
                AvatarOrPhoto(
                    look, member?.avatarUrl, member?.avatarColor, message.name,
                    Modifier.size((34 * scale).dp, (40 * scale).dp).scale(grow),
                    mood = if (talking) AvatarMood.Happy else AvatarMood.Idle,
                    body = body,
                )
                Spacer(Modifier.width((8 * scale).dp))
            }
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) { append(if (message.mine) "You" else message.name) }
                    append("  ")
                    withStyle(SpanStyle(color = Color.White)) { append(message.text) }
                },
                fontSize = (15 * scale).sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ====================================================================== in the party panel

/** Chat in the party panel: scan to chat from your phone, and the on-screen chat settings. */
@Composable
fun PartyChatCard() {
    val party by PartyChat.party.collectAsState()
    val settings by PartyChat.settings.collectAsState()
    if (party == null) return
    val url = remember(party?.id) { PhoneChatServer.url() }
    val qr = remember(url) { url?.let { runCatching { com.nuvio.tv.core.qr.QrCodeGenerator.generate(it, 360, 1).asImageBitmap() }.getOrNull() } }
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.05f)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (qr != null) {
                Image(qr, contentDescription = "Chat from your phone", modifier = Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).padding(4.dp))
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("Chat", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (qr != null) "Scan with your phone (same Wi-Fi) to see the room: everyone's Nuvitar in 3D, chat bubbles and reactions. You can chat from your AYN Thor too, and change the TV chat settings on either."
                    else "Connect the TV to Wi-Fi to chat from your phone.",
                    color = Color(0xFFB4BAC4), fontSize = 12.sp,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(if (settings.enabled) "Chat on" else "Chat off", settings.enabled) { PartyChat.update { it.copy(enabled = !it.enabled) } }
            Chip(settings.position.label, true) {
                val all = PartyChat.Position.entries
                PartyChat.update { it.copy(position = all[(all.indexOf(it.position) + 1) % all.size]) }
            }
            Chip(settings.avatars.label, true) {
                val all = PartyChat.AvatarMode.entries
                PartyChat.update { it.copy(avatars = all[(all.indexOf(it.avatars) + 1) % all.size]) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("👋", "😂", "🔥", "😮", "👏").forEach { emoji -> Chip(emoji, false) { PartyChat.post(emoji, via = "tv") } }
        }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (focused) Color.White.copy(alpha = 0.22f) else if (on) Gold.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f))
            .border(2.dp, if (focused) Gold else Color.Transparent, RoundedCornerShape(50))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, maxLines = 1)
    }
}
