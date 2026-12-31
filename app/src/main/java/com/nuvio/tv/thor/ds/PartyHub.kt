package com.nuvio.tv.thor.ds

import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

/** The home screen's Watch Party card (v2 pages 09 and 10). */
@Composable
internal fun WatchPartyCard(accent: Color, tap: (() -> Unit) -> Unit, onJoin: () -> Unit) {
    val repo = remember { ThorData.deps()?.partyRepository() } ?: return
    val state by repo.state.collectAsState()
    val canUse by repo.canUse.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val last = remember { RecentParties.all(context).firstOrNull() }
    var rejoin by remember { mutableStateOf<String?>(null) }
    WatchPartyCardContent(
        party = state.party, canUse = canUse, last = last, rejoin = rejoin, tap = tap, onJoin = onJoin,
        onRejoin = {
            if (rejoin != "…" && last != null) {
                rejoin = "…"
                scope.launch {
                    // A fresh look first: an ended party says so instead of failing.
                    val ok = try {
                        val preview = repo.preview(last)
                        preview.error == null && preview.media != null && repo.join(last) == null
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        false
                    }
                    rejoin = if (ok) null else "That party has ended or can't be reached."
                    if (ok) DualScreenAppBridge.navigator?.openParty()
                }
            }
        },
        onLeave = { repo.leave() },
        onEnd = { repo.end() },
    )
}

/** The card itself, from what's known: no party (Join / Rejoin), or the party (the film, who's in, Watch / Leave / End). */
@Composable
internal fun WatchPartyCardContent(
    party: ActiveParty?, canUse: Boolean, last: String?, rejoin: String?, tap: (() -> Unit) -> Unit,
    onJoin: () -> Unit, onRejoin: () -> Unit, onLeave: () -> Unit, onEnd: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(tween(240))
            .clip(RoundedCornerShape(px(46f)))
            .background(V2.SURFACE)
            .padding(start = px(33f), end = px(33f), top = px(26f), bottom = px(33f)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Watch Party", color = V2.PAPER, fontSize = pxSp(47f), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = px(3f)))
            Text(
                if (party != null) formatPartyCode(party.code) else "No party",
                color = if (party != null) V2.GOLD else V2.MUTED, fontSize = pxSp(35f), fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(px(26f)))
        if (party == null) {
            if (!canUse) {
                Text("Sign in to your Nuvio account to watch together.", color = V2.MUTED, fontSize = pxSp(33f))
                return@Column
            }
            // The last party, one tap away (as the 360 put you back in after a drop). Hidden when there's none.
            Row(horizontalArrangement = Arrangement.spacedBy(px(16f))) {
                V2Button("Join with a code", Modifier.weight(412f), filled = true) { tap(onJoin) }
                if (last != null) {
                    V2Button(if (rejoin == "…") "Joining…" else "Rejoin " + formatPartyCode(last), Modifier.weight(517f), color = V2.RAISED) { tap(onRejoin) }
                }
            }
            rejoin?.takeIf { it != "…" }?.let {
                Spacer(Modifier.height(px(16f)))
                Text(it, color = V2.MUTED, fontSize = pxSp(32f))
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = party.media.background ?: party.media.poster,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.width(px(243f)).height(px(97f)).clip(RoundedCornerShape(px(14f))).background(V2.RAISED),
                )
                Spacer(Modifier.width(px(27f)))
                Column(Modifier.weight(1f)) {
                    Text(party.media.title, color = V2.PAPER, fontSize = pxSp(39f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(px(10f)))
                    MemberLine(party)
                }
            }
            Spacer(Modifier.height(px(34f)))
            var confirmEnd by remember { mutableStateOf(false) }
            LaunchedEffect(confirmEnd) { if (confirmEnd) { kotlinx.coroutines.delay(3_000L); confirmEnd = false } }
            Row(horizontalArrangement = Arrangement.spacedBy(px(19f))) {
                if (party.isWatchingHere) V2Button("Open the theater", Modifier.weight(673f), filled = true) { tap { CinemaView.openTheater() } }
                else V2Button("Watch with the party", Modifier.weight(673f), filled = true) { tap { DualScreenAppBridge.navigator?.openParty() } }
                V2Button(
                    if (party.isHost) (if (confirmEnd) "End for all?" else "End") else "Leave", Modifier.weight(246f), color = V2.RAISED,
                ) {
                    tap {
                        when {
                            !party.isHost -> onLeave()
                            confirmEnd -> onEnd() // closes the room for everyone, so it asks first
                            else -> confirmEnd = true
                        }
                    }
                }
            }
            if (party.members.size >= party.maxMembers && party.maxMembers > 0) {
                Spacer(Modifier.height(px(16f)))
                Text("Full · ${party.members.size} of ${party.maxMembers}", color = V2.MUTED, fontSize = pxSp(32f))
            }
        }
    }
}

/** Who's in: "Dre · Maya · Sam · You", anyone not ready yet in gold at the end ("Kenji …"), "away" said plainly. */
@Composable
private fun MemberLine(party: ActiveParty) {
    val waiting = party.members.filter { m ->
        val st = party.presence[m.id]?.status
        st == PartyMemberStatus.Loading || st == PartyMemberStatus.Buffering || st == PartyMemberStatus.Behind
    }
    val here = party.members.filter { it !in waiting }.sortedBy { if (it.id == party.memberId) 1 else 0 }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            here.joinToString(" · ") { m ->
                val name = if (m.id == party.memberId) "You" else m.displayName
                val p = party.presence[m.id]
                val away = p != null && (p.status == PartyMemberStatus.Browsing || (p.mediaKey != null && p.mediaKey != party.media.key))
                if (away) "$name (away)" else name
            },
            color = V2.MUTED, fontSize = pxSp(32f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        )
        if (waiting.isNotEmpty()) {
            Spacer(Modifier.width(px(16f)))
            Text(waiting.joinToString(", ") { it.displayName } + " …", color = V2.GOLD, fontSize = pxSp(32f), fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/**
 * Join a party (v2 page 11): six big slots, the code's letters and numbers as keys (codes never use 0, 1, I or O),
 * and the party shown before you join; Join lights up once there's a party to join.
 */
@Composable
internal fun JoinPartyPad(accent: Color, tap: (() -> Unit) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { ThorData.deps()?.partyRepository() }
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<PartyPreview?>(null) }
    var looking by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var showRecent by remember { mutableStateOf(false) }
    val recent = remember { RecentParties.all(context) }
    val scale by DualScreenSettings.uiScale.collectAsState()

    // The preview comes after the sixth character; a change cancels the old look (the effect restarts).
    LaunchedEffect(code) {
        preview = null
        problem = null
        looking = false
        if (code.length == PARTY_CODE_LENGTH && repo != null) {
            looking = true
            // Changing the code cancels this look; "looking" ends with it either way.
            preview = try {
                repo.preview(code)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PartyPreview(error = "network")
            } finally {
                looking = false
            }
        }
    }
    fun join() {
        if (joining || code.length != PARTY_CODE_LENGTH || repo == null) return
        joining = true
        scope.launch {
            val error = try { repo.join(code) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { PartyError.Network } finally { joining = false }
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

    Column(Modifier.fillMaxSize().background(V2.INK).v2Glow()) {
        Box(Modifier.fillMaxWidth().height(px(160f))) {
            Text("Join a party", color = V2.PAPER, fontSize = pxSp(56f), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = px(36f), top = px(38f)))
            V2Button("Back", Modifier.align(Alignment.TopEnd).padding(top = px(21f), end = px(36f)).width(px(253f)), filled = true) { tap(onClose) }
        }
        // The code, in six slots: three, a gold dash, three.
        Row(Modifier.fillMaxWidth().padding(horizontal = px(36f)), verticalAlignment = Alignment.CenterVertically) {
            repeat(PARTY_CODE_LENGTH) { i ->
                val ch = code.getOrNull(i)?.toString() ?: ""
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).height(px(134f)).clip(RoundedCornerShape(px(36f))).background(V2.SURFACE)
                        .border(if (i == code.length) px(4f) else 0.dp, if (i == code.length) V2.GOLD.copy(alpha = 0.7f) else Color.Transparent, RoundedCornerShape(px(36f))),
                ) {
                    androidx.compose.animation.AnimatedContent(ch, transitionSpec = { androidx.compose.animation.fadeIn(tween(90)) togetherWith androidx.compose.animation.fadeOut(tween(90)) }, label = "slot") { c ->
                        Text(c, color = V2.PAPER, fontSize = pxSp(55f), fontWeight = FontWeight.Bold)
                    }
                }
                if (i == 2) Box(Modifier.width(px(62f)), contentAlignment = Alignment.Center) { Box(Modifier.width(px(20f)).height(px(6f)).clip(RoundedCornerShape(px(3f))).background(V2.GOLD)) }
                else if (i < PARTY_CODE_LENGTH - 1) Spacer(Modifier.width(px(14f)))
            }
        }
        // What you're about to join, or what's wrong.
        Row(Modifier.fillMaxWidth().height(px(170f)).padding(horizontal = px(36f)), verticalAlignment = Alignment.CenterVertically) {
            val p = preview
            when {
                showRecent -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(px(14f))) {
                    if (recent.isEmpty()) Text("No codes yet.", color = V2.MUTED, fontSize = pxSp(35f))
                    recent.forEach { r -> V2Button(formatPartyCode(r), color = V2.RAISED) { if (!joining) tap { code = r; showRecent = false } } }
                }
                problem != null -> Text(problem!!, color = Color(0xFFFF7A6B), fontSize = pxSp(35f))
                looking -> Text("Looking for the party…", color = V2.MUTED, fontSize = pxSp(35f))
                p != null && p.error != null -> Text(if (p.error == "network") "Couldn't reach the party." else "No watch party with that code.", color = Color(0xFFFF7A6B), fontSize = pxSp(35f))
                p?.media != null -> {
                    AsyncImage(
                        model = p.media.background ?: p.media.poster, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.width(px(279f)).height(px(112f)).clip(RoundedCornerShape(px(14f))).background(V2.RAISED),
                    )
                    Spacer(Modifier.width(px(27f)))
                    Column(Modifier.weight(1f)) {
                        Text(p.media.title, color = V2.PAPER, fontSize = pxSp(39f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val host = p.host?.displayName
                        Text(
                            if (p.isFull) "Full" else if (host != null) "$host + ${(p.members - 1).coerceAtLeast(0)} friends" else "${p.members} watching",
                            color = if (p.isFull) Color(0xFFFF7A6B) else V2.MUTED, fontSize = pxSp(35f), maxLines = 1,
                        )
                    }
                    if (!p.isFull) V2Button(if (joining) "Joining…" else "Join", Modifier.width(px(298f)), filled = true) { tap(::join) }
                }
                else -> Text("Type the 6-character code your friend shared.", color = V2.MUTED, fontSize = pxSp(35f))
            }
        }
        // The keys: 8 across (6 at Extra large, scrolling), letters dark, numbers a step lighter.
        val columns = if (scale >= 2) 6 else 8
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = px(20f)).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(px(8f)),
        ) {
            PARTY_CODE_ALPHABET.toList().chunked(columns).forEach { chunk ->
                Row(Modifier.fillMaxWidth()) {
                    chunk.forEach { k -> Key(k.toString(), k.isDigit(), Modifier.weight(1f)) { if (!joining) tap { if (code.length < PARTY_CODE_LENGTH) code += k } } }
                    repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = px(24f), end = px(24f), top = px(16f), bottom = px(44f)), horizontalArrangement = Arrangement.spacedBy(px(17f))) {
            V2Button("Recent codes", Modifier.weight(432f), focused = showRecent) { tap { showRecent = !showRecent } }
            V2Button("Clear", Modifier.weight(240f)) { if (!joining) tap { code = ""; showRecent = false } }
            V2Button("Delete", Modifier.weight(325f)) { if (!joining) tap { code = code.dropLast(1) } }
        }
    }
}

@Composable
private fun Key(label: String, digit: Boolean, modifier: Modifier, onClick: () -> Unit) {
    // A 130 px hit box with its face 4 px in on each side.
    Box(modifier.height(px(130f)).clickable(onClick = onClick).padding(px(4f))) {
        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(px(32f))).background(if (digit) V2.RAISED else V2.SURFACE),
            contentAlignment = Alignment.Center,
        ) { Text(label, color = V2.PAPER, fontSize = pxSp(44f), fontWeight = FontWeight.Bold) }
    }
}
