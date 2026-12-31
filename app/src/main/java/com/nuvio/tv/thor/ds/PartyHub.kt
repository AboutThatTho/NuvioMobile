package com.nuvio.tv.thor.ds

import android.content.Context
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PARTY_CODE_ALPHABET
import com.nuvio.tv.core.party.PARTY_CODE_LENGTH
import com.nuvio.tv.core.party.PartyError
import com.nuvio.tv.core.party.PartyMemberStatus
import com.nuvio.tv.core.party.PartyPreview
import com.nuvio.tv.core.party.formatPartyCode
import kotlinx.coroutines.launch

/*
 * Watch Together from the bottom screen: a card on the home screen (what the party watches, who's in and how they're
 * doing, the code to read out, one tap to watch with them), and a big code pad to join one, with a look at the party
 * before you're in. Ideas from Teleparty (one code), Plex (a card on home) and Jellyfin SyncPlay (who's waiting).
 */

private const val PREFS = "nuvio_thor_party"

/** The last codes joined here, newest first. */
internal object RecentParties {
    fun all(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("recent", "").orEmpty()
            .split(',').filter { it.length == PARTY_CODE_LENGTH }

    fun add(context: Context, code: String) {
        val list = (listOf(code) + all(context).filter { it != code }).take(4)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("recent", list.joinToString(",")).apply()
    }
}

/** How a party member is doing, in a few words and a colour. */
internal fun ActiveParty.statusOf(memberId: String): Pair<String, Color> {
    val presence = presence[memberId]
    return when {
        presence == null -> "Here" to Color(0xFF9AA1A8)
        presence.mediaKey != null && presence.mediaKey != media.key -> "Watching something else" to Color(0xFF9AA1A8)
        presence.status == PartyMemberStatus.Browsing -> "In the menus" to Color(0xFF9AA1A8)
        presence.status == PartyMemberStatus.Loading -> "Loading" to Color(0xFFFFC94A)
        presence.status == PartyMemberStatus.Buffering -> "Buffering" to Color(0xFFFFC94A)
        presence.status == PartyMemberStatus.Behind -> "Catching up" to Color(0xFFFF8A4A)
        else -> "Watching" to Color(0xFF46C46E)
    }
}

/** The home screen's Watch Party card. */
@Composable
internal fun WatchPartyCard(accent: Color, tap: (() -> Unit) -> Unit, onJoin: () -> Unit) {
    val repo = remember { ThorData.deps()?.partyRepository() } ?: return
    val state by repo.state.collectAsState()
    val canUse by repo.canUse.collectAsState()
    val party = state.party
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DualSurface)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Groups, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Watch Party", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (party != null) {
                Text(formatPartyCode(party.code), color = accent, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (party == null) {
            Text(
                if (canUse) "Same film, same moment, with friends anywhere. Join with their code, or start one from the player."
                else "Sign in to your Nuvio account to watch together.",
                color = DualMuted, fontSize = 12.sp,
            )
            if (canUse) {
                Spacer(Modifier.height(10.dp))
                // The last party, one tap away (as the 360 put you back in after a drop).
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                val last = remember { RecentParties.all(context).firstOrNull() }
                var rejoin by remember { mutableStateOf<String?>(null) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    HubButton("Join with a code", accent, filled = true) { tap(onJoin) }
                    if (last != null) {
                        HubButton(if (rejoin == "…") "Joining…" else "Rejoin " + formatPartyCode(last), accent, filled = false) {
                            if (rejoin == "…") return@HubButton
                            tap {
                                rejoin = "…"
                                scope.launch {
                                    val error = repo.join(last)
                                    rejoin = if (error == null) null else "That party has ended or can't be reached."
                                    if (error == null) DualScreenAppBridge.navigator?.openParty()
                                }
                            }
                        }
                    }
                }
                rejoin?.takeIf { it != "…" }?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = DualMuted, fontSize = 12.sp)
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = party.media.poster ?: party.media.background,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(width = 44.dp, height = 64.dp).clip(RoundedCornerShape(8.dp)).background(DualSurfaceRaised),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(party.media.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    party.media.episodeTitle?.let { Text(it, color = DualMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Text(
                        "${party.members.size} of ${party.maxMembers} · " + if (party.isHost) "you're the host" else "hosted by ${party.member(party.hostMemberId)?.displayName ?: "?"}",
                        color = DualMuted, fontSize = 11.sp,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            MemberList(party, accent)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!party.isWatchingHere) {
                    HubButton("Watch with the party", accent, filled = true, icon = Icons.Rounded.PlayArrow) {
                        tap { DualScreenAppBridge.navigator?.openParty() }
                    }
                }
                HubButton(if (party.isHost) "End" else "Leave", accent, filled = false, icon = Icons.AutoMirrored.Rounded.Logout) {
                    tap { if (party.isHost) repo.end() else repo.leave() }
                }
            }
        }
    }
}

/** Everyone in the party: name, host crown, and how they're doing. */
@Composable
internal fun MemberList(party: ActiveParty, accent: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        party.members.forEach { m ->
            val (status, color) = party.statusOf(m.id)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(8.dp))
                Text(
                    (if (m.id == party.hostMemberId) "👑 " else "") + m.displayName + if (m.id == party.memberId) " (you)" else "",
                    color = if (m.id == party.memberId) accent else Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(status, color = color, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun HubButton(label: String, accent: Color, filled: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (filled) accent else DualSurfaceRaised)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (filled) Color.Black else Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = if (filled) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Join with a code: six big slots, the code's letters and numbers as keys (the codes never use 0, 1, I or O, so the pad
 * only has the ones that can be in one), and the party shown before you join.
 */
@Composable
internal fun JoinPartyPad(accent: Color, tap: (() -> Unit) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { ThorData.deps()?.partyRepository() } ?: return
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<PartyPreview?>(null) }
    var looking by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val recent = remember { RecentParties.all(context) }

    LaunchedEffect(code) {
        preview = null
        problem = null
        if (code.length == PARTY_CODE_LENGTH) {
            looking = true
            preview = repo.preview(code)
            looking = false
        }
    }
    fun join() {
        if (joining || code.length != PARTY_CODE_LENGTH) return
        joining = true
        scope.launch {
            val error = repo.join(code)
            joining = false
            if (error == null) {
                RecentParties.add(context, code)
                DualScreenAppBridge.navigator?.openParty()
                onClose()
            } else {
                problem = when (error) {
                    PartyError.NotFound -> "No watch party with that code."
                    PartyError.Full -> "That party is full."
                    PartyError.Removed -> "You can't join that party."
                    PartyError.Ended -> "That party has ended."
                    PartyError.SignInRequired -> "Sign in to your Nuvio account first."
                    PartyError.RateLimited -> "Too many tries. Wait a moment."
                    else -> "Couldn't reach the party. Check the connection."
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White,
                modifier = Modifier.size(36.dp).clip(CircleShape).clickable { tap(onClose) }.padding(6.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text("Join a Watch Party", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        // The code, in six slots.
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            repeat(PARTY_CODE_LENGTH) { i ->
                val ch = code.getOrNull(i)?.toString() ?: ""
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(DualSurface)
                        .border(2.dp, if (i == code.length) accent else Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp)),
                ) {
                    Text(ch, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
                if (i == 2) Spacer(Modifier.width(6.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        // What you're about to join.
        Box(Modifier.fillMaxWidth().height(64.dp)) {
            val p = preview
            when {
                problem != null -> Text(problem!!, color = Color(0xFFFF7A6B), fontSize = 13.sp)
                looking -> Text("Looking for the party…", color = DualMuted, fontSize = 13.sp)
                p != null && p.error != null -> Text(if (p.error == "network") "Couldn't reach the party." else "No watch party with that code.", color = Color(0xFFFF7A6B), fontSize = 13.sp)
                p?.media != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = p.media.poster ?: p.media.background, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(width = 42.dp, height = 60.dp).clip(RoundedCornerShape(6.dp)).background(DualSurfaceRaised),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.media.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(p.host?.displayName?.let { "Hosted by $it" }, "${p.members} of ${p.maxMembers}").joinToString(" · "),
                            color = DualMuted, fontSize = 12.sp,
                        )
                        if (p.isFull) Text("Full", color = Color(0xFFFF7A6B), fontSize = 12.sp)
                    }
                    HubButton(if (joining) "Joining…" else "Join", accent, filled = true) { tap(::join) }
                }
                code.isEmpty() && recent.isNotEmpty() -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent", color = DualMuted, fontSize = 12.sp)
                    recent.forEach { r -> HubButton(formatPartyCode(r), accent, filled = false) { tap { code = r } } }
                }
                else -> Text("Type the 6-character code your friend shared.", color = DualMuted, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        // The keys: every letter and number a code can have, and delete.
        val keys = PARTY_CODE_ALPHABET.toList()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            keys.chunked(8).forEachIndexed { row, chunk ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    chunk.forEach { k ->
                        Key(k.toString(), Modifier.weight(1f)) { tap { if (code.length < PARTY_CODE_LENGTH) code += k } }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(10.dp)).background(DualSurfaceRaised)
                        .clickable { tap { code = code.dropLast(1) } },
                ) { Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Delete", tint = Color.White) }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(10.dp)).background(DualSurfaceRaised)
                        .clickable { tap { code = "" } },
                ) { Text("Clear", color = Color.White, fontSize = 14.sp) }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(2f).fillMaxSize().clip(RoundedCornerShape(10.dp))
                        .background(if (code.length == PARTY_CODE_LENGTH) accent else DualSurface)
                        .clickable { tap(::join) },
                ) {
                    Text(
                        if (joining) "Joining…" else "Join",
                        color = if (code.length == PARTY_CODE_LENGTH) Color.Black else DualMuted,
                        fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun Key(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(DualSurface).clickable(onClick = onClick),
    ) {
        Text(label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
    }
}
