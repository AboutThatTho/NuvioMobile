package com.nuvio.tv.thor.avatar

import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.thor.ui.redesign.Thor
import com.nuvio.tv.thor.ui.redesign.ThorText
import org.json.JSONObject

/**
 * Your Nuvitar as *you*, everywhere, the way a Mii is the face of a Wii: the profile picker, the sidebar and the
 * profile pill, every Thor section's header, and the notes Live TV shows over the picture. Faces are the small head
 * shots the studio saves with a look (see [AvatarStore.saveBody]); a profile without one keeps its usual picture.
 */
object NuvitarFaces {
    private const val SETTINGS = "thor_nuvitar_faces"
    private val decoded = LruCache<String, ImageBitmap>(12)

    /** Whether the Nuvitar replaces the profile picture (on unless turned off in Settings → Nuvitar & Screen Cred). */
    val on = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)

    fun enabled(context: Context): Boolean = on.value
        ?: context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getBoolean("as_picture", true).also { on.value = it }

    fun setEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit().putBoolean("as_picture", value).apply()
        on.value = value
    }

    /** The saved head shot (base64 JPEG) of any profile on this TV, or null. */
    fun faceOf(context: Context, profileId: Int): String? = runCatching {
        val raw = context.getSharedPreferences("thor_avatar_p$profileId", Context.MODE_PRIVATE).getString("data", null) ?: return null
        JSONObject(raw).optString("face").takeIf { it.isNotBlank() }
    }.getOrNull()

    /** The level of any profile on this TV (1 without progress). */
    fun levelOf(context: Context, profileId: Int): Int = runCatching {
        val raw = context.getSharedPreferences("thor_avatar_p$profileId", Context.MODE_PRIVATE).getString("data", null) ?: return 1
        AvatarStore.levelFor(JSONObject(raw).optLong("xp"))
    }.getOrDefault(1)

    fun decode(face: String): ImageBitmap? {
        val key = face.hashCode().toString() + ":" + face.length
        decoded.get(key)?.let { return it }
        return runCatching {
            val bytes = android.util.Base64.decode(face, android.util.Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()?.also { decoded.put(key, it) }
    }
}

/**
 * The Nuvitar face of [profileId] (the profile in use when null), or null when it has none or faces are off.
 * Follows the studio: saving a new look changes it everywhere at once.
 */
@Composable
fun rememberNuvitarFace(profileId: Int? = null): ImageBitmap? {
    val context = LocalContext.current
    val mine by AvatarStore.profile.collectAsState()
    val active = runCatching { com.nuvio.tv.core.profile.ActiveProfile.id }.getOrDefault(1)
    val id = profileId ?: active
    val face = if (id == active) mine.face else remember(id, mine.face) { NuvitarFaces.faceOf(context, id) }
    val setting by NuvitarFaces.on.collectAsState()
    val on = setting ?: remember { NuvitarFaces.enabled(context) }
    if (!on || face == null) return null
    return remember(face) { NuvitarFaces.decode(face) }
}

/** A Nuvitar head in a circle; nothing when there's no face. */
@Composable
fun NuvitarHead(face: ImageBitmap, size: Dp, modifier: Modifier = Modifier, ring: Color? = null) {
    Image(
        face, contentDescription = null, contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(CircleShape).background(Thor.Card)
            .then(if (ring != null) Modifier.border(2.dp, ring, CircleShape) else Modifier),
    )
}

/**
 * You, beside the clock in a section's header: your Nuvitar and your level, like the Wii U showing your Mii at the
 * top of every screen. Just presence: it never takes focus, and it's not there until you've made a Nuvitar.
 */
@Composable
fun NuvitarPresence(modifier: Modifier = Modifier) {
    val face = rememberNuvitarFace() ?: return
    val profile by AvatarStore.profile.collectAsState()
    Row(
        modifier.semantics { contentDescription = "Level ${profile.level}, ${AvatarStore.displayTitle(profile)}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            NuvitarHead(face, 34.dp, ring = Color(0xFFE9B864).copy(alpha = 0.8f))
        }
        Spacer(Modifier.width(8.dp))
        ThorText("Lv ${profile.level}", 14.sp, Color(0xFFE9B864), FontWeight.Bold, tabular = true)
        Spacer(Modifier.width(18.dp))
    }
}
