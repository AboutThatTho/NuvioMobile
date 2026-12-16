package com.nuvio.app.features.player.dualscreen.avatar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
        val level: Int,
        val title: String,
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
    val unlocks = MutableStateFlow<List<Unlock>>(emptyList())

    fun onMe(m: JSONObject) {
        me.value = Me(
            look = AvatarLook.fromJson(m.optJSONObject("look")),
            face = m.optString("face").takeIf { it.isNotBlank() }?.let { b64 ->
                runCatching {
                    val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            } ?: me.value?.face.takeIf { m.optString("face").isBlank() && m.has("body") },
            level = m.optInt("level", 1),
            title = m.optString("title"),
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
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.35f)).padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(accent.copy(alpha = 0.3f))) {
            val face = m.face
            if (face != null) androidx.compose.foundation.Image(face, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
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
