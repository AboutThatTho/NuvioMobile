package com.nuvio.app.features.player.dualscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

/**
 * The Watch Together chat on the Thor, through Nuvio TV Thor: read it on the top screen, type on the bottom one,
 * and set how it shows on the TV (where, avatars or names, size, how long it stays).
 */
internal object ThorChat {
    data class Message(val id: String, val name: String, val text: String, val color: Color, val mine: Boolean, val at: Long)
    data class Member(val id: String, val name: String, val color: Color)
    data class State(
        val inParty: Boolean = false,
        val members: List<Member> = emptyList(),
        val enabled: Boolean = true,
        val position: String = "BottomRight",
        val avatars: String = "Beside",
        val size: Int = 1,
        val fadeSeconds: Int = 12,
    )

    val messages = MutableStateFlow<List<Message>>(emptyList())
    val state = MutableStateFlow(State())

    private fun color(hex: String?): Color = runCatching { Color(android.graphics.Color.parseColor(hex ?: "#FFFFFF")) }.getOrDefault(Color.White)

    fun onChat(m: JSONObject) {
        val message = Message(m.optString("id"), m.optString("name"), m.optString("text"), color(m.optString("color")), m.optBoolean("mine"), m.optLong("at"))
        if (messages.value.any { it.id == message.id }) return
        messages.value = (messages.value + message).takeLast(60)
    }

    fun onState(m: JSONObject) {
        val s = m.optJSONObject("settings") ?: JSONObject()
        val members = m.optJSONArray("members")?.let { a ->
            (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { Member(it.optString("id"), it.optString("name"), color(it.optString("color"))) } }
        }.orEmpty()
        val inParty = m.optBoolean("inParty")
        if (!inParty) messages.value = emptyList()
        m.optJSONArray("messages")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let(::onChat) }
        state.value = State(
            inParty = inParty,
            members = members,
            enabled = s.optBoolean("enabled", true),
            position = s.optString("position", "BottomRight"),
            avatars = s.optString("avatars", "Beside"),
            size = s.optInt("size", 1),
            fadeSeconds = s.optInt("fadeSeconds", 12),
        )
    }

    fun send(text: String) {
        if (text.isBlank()) return
        ThorLink.send(JSONObject().put("t", "chatSend").put("text", text.trim()))
    }

    fun set(change: JSONObject.() -> Unit) {
        ThorLink.send(JSONObject().put("t", "chatSettings").put("settings", JSONObject().apply(change)))
    }
}

private val Gold = Color(0xFFF5C451)

/** The chat, big, for the top screen. */
@Composable
internal fun ThorChatThread(modifier: Modifier = Modifier, textColor: Color = Color.White) {
    val messages by ThorChat.messages.collectAsState()
    val state by ThorChat.state.collectAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            state.members.forEach { m -> Text(m.name, color = m.color, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        }
        if (messages.isEmpty()) Text("No messages yet. Type on the bottom screen.", color = textColor.copy(alpha = 0.6f), fontSize = 15.sp)
        messages.takeLast(8).forEach { m ->
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = m.color, fontWeight = FontWeight.Bold)) { append(if (m.mine) "You" else m.name) }
                    append("  ")
                    withStyle(SpanStyle(color = textColor)) { append(m.text) }
                },
                fontSize = 17.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The bottom screen's chat: type, quick reactions, and how the chat shows on the TV. */
@Composable
internal fun ThorChatControls(surface: Color, text: Color, muted: Color) {
    val state by ThorChat.state.collectAsState()
    val messages by ThorChat.messages.collectAsState()
    var draft by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        messages.takeLast(3).forEach { m ->
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = m.color, fontWeight = FontWeight.Bold)) { append(if (m.mine) "You" else m.name) }
                    append("  ")
                    withStyle(SpanStyle(color = text)) { append(m.text) }
                },
                fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (draft.isEmpty()) Text("Say something…", color = muted, fontSize = 14.sp)
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it.take(280) },
                    singleLine = true,
                    textStyle = TextStyle(color = text, fontSize = 14.sp),
                    cursorBrush = SolidColor(Gold),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { ThorChat.send(draft); draft = "" }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(8.dp))
            ChatChip("Send", true) { ThorChat.send(draft); draft = "" }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf("👋", "😂", "🔥", "😮", "😭", "👏", "💀").forEach { e -> ChatChip(e, false) { ThorChat.send(e) } }
        }
        Text("On the TV", color = muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        // Where: a 3 × 3 pad (the middle is the picture).
        val grid = listOf(listOf("TopLeft", "Top", "TopRight"), listOf("Left", "", "Right"), listOf("BottomLeft", "Bottom", "BottomRight"))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            grid.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { pos ->
                        val on = pos == state.position
                        Box(
                            Modifier.size(width = 46.dp, height = 26.dp).clip(RoundedCornerShape(6.dp))
                                .background(if (pos.isEmpty()) Color.Transparent else if (on) Gold else surface)
                                .border(1.dp, if (pos.isEmpty()) muted.copy(alpha = 0.3f) else Color.Transparent, RoundedCornerShape(6.dp))
                                .clickable(enabled = pos.isNotEmpty()) { ThorChat.set { put("position", pos) } },
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf("Beside" to "Nuvitars beside", "Row" to "Nuvitars above", "Off" to "Names only").forEach { (v, l) ->
                ChatChip(l, state.avatars == v) { ThorChat.set { put("avatars", v) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf(0 to "Small", 1 to "Medium", 2 to "Large").forEach { (v, l) -> ChatChip(l, state.size == v) { ThorChat.set { put("size", v) } } }
            listOf(6 to "6 s", 12 to "12 s", 30 to "30 s", 0 to "Stays").forEach { (v, l) -> ChatChip(l, state.fadeSeconds == v) { ThorChat.set { put("fadeSeconds", v) } } }
            ChatChip(if (state.enabled) "Chat on TV: on" else "Chat on TV: off", state.enabled) { ThorChat.set { put("enabled", !state.enabled) } }
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun ChatChip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (on) Gold else Color.White.copy(alpha = 0.10f)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(label, color = if (on) Color(0xFF15120A) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
