package com.nuvio.app.features.player.dualscreen.avatar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONObject

/**
 * Your avatar, level and Screen Cred from Nuvio TV Thor (sent over the Thor Link), and the badges you unlock,
 * shown on the Thor's top screen while the TV plays.
 */
internal object ThorAvatar {
    data class Me(
        val look: AvatarLook?,
        /** The TV's head shot of your 3D avatar. */
        val face: androidx.compose.ui.graphics.ImageBitmap? = null,
        /** Your full-body 3D avatar, drawn on the Thor too. */
        val body: Avatar3DLook? = null,
        val level: Int,
        val title: String,
        /** Rewards the TV says are unlocked (ids from NuvitarRewards), and the Cred left to spend. */
        val unlocked: Set<String> = emptySet(),
        val balance: Int = 0,
        val xp: Long,
        val levelXp: Long,
        val nextLevelXp: Long,
        val cred: Int,
        val badges: Int,
    ) {
        val progress: Float get() = ((xp - levelXp).toFloat() / (nextLevelXp - levelXp).coerceAtLeast(1)).coerceIn(0f, 1f)
    }

    data class Unlock(val title: String, val subtitle: String, val cred: Int, val level: Int?)

    val me = MutableStateFlow<Me?>(null)
    /** The big "you" panel on the top screen (tap your chip). */
    val spotlight = MutableStateFlow(false)
    val unlocks = MutableStateFlow<List<Unlock>>(emptyList())

    /** Shows the Nuvitar we last heard about, before the TV is around (MainActivity). */
    fun restore() {
        ThorStage.load()
        if (me.value != null) return
        com.nuvio.app.features.thor.Nuvitars.meJson.value?.let { runCatching { apply(JSONObject(it)) } }
    }

    fun onMe(m: JSONObject) {
        apply(m)
        com.nuvio.app.features.thor.Nuvitars.setMe(m.toString())
    }

    private fun apply(m: JSONObject) {
        me.value = Me(
            look = AvatarLook.fromJson(m.optJSONObject("look")),
            face = m.optString("face").takeIf { it.isNotBlank() }?.let { b64 ->
                runCatching {
                    val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            } ?: me.value?.face.takeIf { m.optString("face").isBlank() && m.has("body") },
            body = Avatar3DLook.fromJson(m.optJSONObject("body")),
            level = m.optInt("level", 1),
            title = m.optString("title"),
            unlocked = m.optJSONArray("unlocked")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }.orEmpty(),
            balance = m.optInt("balance"),
            xp = m.optLong("xp"),
            levelXp = m.optLong("levelXp"),
            nextLevelXp = m.optLong("nextLevelXp", 100),
            cred = m.optInt("cred"),
            badges = m.optInt("badges"),
        )
    }

    fun onUnlock(m: JSONObject) {
        unlocks.value = unlocks.value + Unlock(
            title = m.optString("title"),
            subtitle = m.optString("subtitle"),
            cred = m.optInt("cred"),
            level = m.optInt("level", -1).takeIf { it > 0 },
        )
    }
}

private val Gold = Color(0xFFF5C451)

/** A small "you" chip for the top screen: avatar, level and progress, Screen Cred. */
@Composable
internal fun ThorAvatarChip(accent: Color) {
    val me by ThorAvatar.me.collectAsState()
    val m = me ?: return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.35f))
            .clickable { ThorAvatar.spotlight.value = !ThorAvatar.spotlight.value }
            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(accent.copy(alpha = 0.3f))) {
            val face = m.face
            val body = m.body
            if (face != null) androidx.compose.foundation.Image(face, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else if (body != null) AvatarPicture(body, Modifier.fillMaxSize(), framing = Framing.Head, size = 96)
            else m.look?.let { Avatar(it, Modifier.fillMaxSize()) }
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text("Lv ${m.level} · ${m.cred} cred", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Box(Modifier.width(80.dp).height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.15f))) {
                Box(Modifier.fillMaxWidth(m.progress).fillMaxHeight().background(Gold))
            }
        }
    }
}

/** Badge unlocked / level up, big on the Thor's top screen. */
@Composable
internal fun ThorUnlockToast() {
    val queue by ThorAvatar.unlocks.collectAsState()
    val me by ThorAvatar.me.collectAsState()
    val current = queue.firstOrNull()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(current) {
        if (current == null) return@LaunchedEffect
        shown = true
        delay(4_500)
        shown = false
        delay(400)
        ThorAvatar.unlocks.value = ThorAvatar.unlocks.value.drop(1)
    }
    Box(Modifier.fillMaxSize().padding(bottom = 40.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = shown && current != null,
            enter = slideInVertically(tween(350)) { it } + fadeIn(tween(350)),
            exit = slideOutVertically(tween(300)) { it } + fadeOut(tween(300)),
        ) {
            val unlock = current ?: return@AnimatedVisibility
            val body = me?.body
            Row(verticalAlignment = Alignment.Bottom) {
            if (body != null) {
                Avatar3DView(
                    looks = listOf(body),
                    modifier = Modifier.size(width = 110.dp, height = 170.dp),
                    yaw = 0.3f,
                    onStage = { stage -> stage.play(if (unlock.level != null) "Wave" else "Interact") },
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(Color(0xF2202A20), Color(0xF20E1014))))
                    .border(1.dp, Gold.copy(alpha = 0.6f), RoundedCornerShape(50))
                    .padding(start = 8.dp, end = 24.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(Gold), contentAlignment = Alignment.Center) {
                    val look = me?.look
                    val face = me?.face
                    if (face != null) androidx.compose.foundation.Image(face, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else if (look != null) Avatar(look, Modifier.fillMaxSize(), mood = AvatarMood.Happy)
                    else Text(unlock.level?.toString() ?: "★", color = Color(0xFF0E1014), fontSize = 22.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(if (unlock.level != null) "Level up" else "Badge unlocked", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(unlock.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(unlock.subtitle, color = Color(0xFFB4BAC4), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(16.dp))
                Text("+${unlock.cred} cred", color = Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            }
        }
    }
}


/** Tap your chip on the top screen: you, full size in 3D, with your level, Screen Cred and badges. */
@Composable
internal fun ThorAvatarSpotlight() {
    val open by ThorAvatar.spotlight.collectAsState()
    val me by ThorAvatar.me.collectAsState()
    val m = me
    AnimatedVisibility(visible = open && m != null, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
        val you = m ?: return@AnimatedVisibility
        var stage by remember { mutableStateOf<AvatarStage?>(null) }
        var yaw by remember { mutableStateOf(0.25f) }
        LaunchedEffect(stage) { delay(300); stage?.play("Wave") }
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.horizontalGradient(listOf(Color(0xF2141A2C), Color(0xE60E1014))))
                .clickable { ThorAvatar.spotlight.value = false },
        ) {
            Row(Modifier.fillMaxSize().padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                    StageBackdrop(ThorStage.current.collectAsState().value, Modifier.matchParentSize())
                    val body = you.body
                    if (body != null) {
                        Avatar3DView(listOf(body), Modifier.fillMaxSize(), yaw = yaw, onStage = { stage = it })
                    } else if (you.look != null) {
                        Avatar(you.look, Modifier.size(width = 200.dp, height = 240.dp), mood = AvatarMood.Happy)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text("Level ${you.level}", color = Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(you.title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.15f))) {
                        Box(Modifier.fillMaxWidth(you.progress).fillMaxHeight().background(Gold))
                    }
                    Text("${you.xp - you.levelXp} / ${you.nextLevelXp - you.levelXp} XP to level ${you.level + 1}", color = Color(0xFFB4BAC4), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("${you.cred} Screen Cred · ${you.badges} badges", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(18.dp))
                    if (you.body != null) {
                        Row {
                            listOf("Wave" to "Wave", "Interact" to "Thumbs up", "Run" to "Run", "Roll" to "Roll").forEach { (anim, label) ->
                                Text(
                                    label,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(end = 8.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))
                                        .clickable { stage?.play(anim) }.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row {
                            Text("◀ Turn", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(end = 8.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).clickable { yaw -= 0.6f }.padding(horizontal = 12.dp, vertical = 7.dp))
                            Text("Turn ▶", color = Color.White, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).clickable { yaw += 0.6f }.padding(horizontal = 12.dp, vertical = 7.dp))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (you.body == null) "Make your Nuvitar" else "Edit Nuvitar",
                        color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Gold)
                            .clickable { ThorAvatar.spotlight.value = false; NuvitarStudio.open.value = true }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Changes reach Nuvio TV Thor when they're linked. Tap anywhere else to close.", color = Color(0xFF8A919A), fontSize = 12.sp)
                }
            }
        }
    }
}
