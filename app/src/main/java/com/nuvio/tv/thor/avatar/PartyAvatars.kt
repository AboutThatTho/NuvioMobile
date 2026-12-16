package com.nuvio.tv.thor.avatar

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyMemberStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Avatars in Watch Together. Our avatar rides along in the party's presence messages as an extra field
 * ("thor_avatar"), which other Nuvio apps ignore; people without it are shown with their profile picture.
 */
object PartyAvatars {
    data class Seen(val look: AvatarLook?, val level: Int?, val body: Avatar3DLook? = null, val title: String? = null)

    val members = MutableStateFlow<Map<String, Seen>>(emptyMap())

    /** Adds our avatar to the presence we send. */
    fun withOwnAvatar(presence: JsonObject): JsonObject {
        val profile = AvatarStore.profile.value
        if (profile.look == null && profile.body == null) return presence
        val extra = kotlinx.serialization.json.buildJsonObject {
            profile.look?.let { put("look", kotlinx.serialization.json.Json.parseToJsonElement(it.toJson().toString())) }
            profile.body?.let { put("body", kotlinx.serialization.json.Json.parseToJsonElement(it.toJson().toString())) }
            put("level", JsonPrimitive(profile.level))
            put("title", JsonPrimitive(AvatarStore.displayTitle(profile)))
        }
        return JsonObject(presence + ("thor_avatar" to extra))
    }

    /** A presence or status message arrived: keep the sender's avatar, if they sent one. */
    fun seen(memberId: String?, payload: JsonElement?) {
        val obj = runCatching { payload?.jsonObject }.getOrNull() ?: return
        val id = memberId ?: (obj["member_id"] as? JsonPrimitive)?.contentOrNull ?: return
        val extra = runCatching { obj["thor_avatar"]?.jsonObject }.getOrNull() ?: return
        val look = AvatarLook.fromJsonString(extra["look"]?.toString())
        val level = (extra["level"] as? JsonPrimitive)?.intOrNull
        val body = Avatar3DLook.fromJsonString(extra["body"]?.toString())
        val title = (extra["title"] as? JsonPrimitive)?.contentOrNull
        members.value = members.value + (id to Seen(look, level, body, title))
    }
}

/** The party's lounge: everyone's avatar side by side, the way Xbox 360 parties showed them. */
@Composable
fun PartyLounge(party: ActiveParty) {
    val seen by PartyAvatars.members.collectAsState()
    val mine by AvatarStore.profile.collectAsState()
    LaunchedEffect(party.id, party.members.size) {
        AvatarStore.onParty(party.id, party.members.map { it.id }.filter { it != party.memberId })
    }
    @Composable
    fun Card(index: Int) {
        val member = party.members[index]
        val me = member.id == party.memberId
        val theirs = if (me) mine.look else seen[member.id]?.look
        val level = if (me) mine.level else seen[member.id]?.level
        val status = party.presence[member.id]?.status
        val mood = when (status) {
            PartyMemberStatus.Ready -> AvatarMood.Happy
            null -> AvatarMood.Idle
            else -> if (status.name.contains("Wait", true) || status.name.contains("Buffer", true)) AvatarMood.Sleepy else AvatarMood.Idle
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(84.dp)) {
            AvatarOrPhoto(theirs, member.avatarUrl, member.avatarColor, member.displayName, Modifier.size(width = 84.dp, height = 100.dp), mood = mood)
            Spacer(Modifier.height(4.dp))
            Text(if (me) "You" else member.displayName, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (level != null) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0x33F5C451)).padding(horizontal = 6.dp, vertical = 1.dp)) {
                    Text("Lv $level", color = Color(0xFFF5C451), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    if (PartyLineup3D(party, seen, mine) { Card(it) }) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
    ) {
        party.members.take(6).indices.forEach { Card(it) }
    }
}
