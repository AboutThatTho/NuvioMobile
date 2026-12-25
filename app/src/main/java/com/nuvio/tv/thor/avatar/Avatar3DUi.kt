package com.nuvio.tv.thor.avatar

import android.graphics.Bitmap
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.core.party.ActiveParty
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

private val Gold = Color(0xFFF5C451)
private val Ink = Color(0xFF0E1014)
private val Card = Color(0xFF1A1D24)
private val Muted = Color(0xFFB4BAC4)

private enum class Section(val group: String, val label: String, val slot: String? = null, val zoom: Boolean = false) {
    Start("Start", "Starting point"),
    Build("Body", "Body type"),
    Skin("Body", "Skin tone"),
    Head("Head", "Face & hair", slot = "head", zoom = true),
    HairColor("Head", "Hair colour", zoom = true),
    EyeColor("Head", "Eye colour", zoom = true),
    Brows("Head", "Eyebrows", zoom = true),
    Top("Clothes", "Top", slot = "body"),
    TopColors("Clothes", "Top colours", slot = "body"),
    Bottoms("Clothes", "Bottoms", slot = "legs"),
    BottomColors("Clothes", "Bottom colours", slot = "legs"),
    Shoes("Clothes", "Shoes", slot = "feet"),
    ShoeColors("Clothes", "Shoe colours", slot = "feet"),
    Moves("Fun", "Moves"),
    Title("Fun", "Title"),
    Store("Fun", "Cred Store"),
}

private val MOVES = listOf(
    "Wave" to "Wave", "Interact" to "Thumbs up", "Run" to "Run", "Walk" to "Walk",
    "Roll" to "Roll", "Punch_Right" to "Jab", "HitRecieve" to "Oof", "Idle" to "Bounce",
)

private fun packName(pack: String) = if (pack == "Female") "Style B" else "Style A"

/** Head shot as a small JPEG, base64, for the Thor and for presence. */
internal fun faceOf(bitmap: Bitmap): String = bitmap.toFace()

private fun Bitmap.toFace(): String {
    val out = ByteArrayOutputStream()
    Bitmap.createScaledBitmap(this, 96, 96, true).compress(Bitmap.CompressFormat.JPEG, 82, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

// ====================================================================== the studio

/** The avatar studio, Xbox 360 style: your avatar full size in the middle, and everything about it changeable. */
@Composable
fun AvatarStudio3D(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = AvatarStore.profile.collectAsState().value
    val starts = remember { Avatar3DLook.startingPoints() }
    var look by remember { mutableStateOf(profile.body ?: starts.first()) }
    var section by remember { mutableStateOf(if (profile.body == null) Section.Start else Section.Head) }
    var yaw by remember { mutableFloatStateOf(0.25f) }
    var stage by remember { mutableStateOf<AvatarStage?>(null) }
    var saving by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(section) { hint = null }
    val firstFocus = remember { FocusRequester() }
    BackHandler { onClose() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
    LaunchedEffect(stage) {
        delay(400)
        stage?.play("Wave")
    }

    fun change(next: Avatar3DLook, cheer: Boolean = false) {
        if (next == look) return
        val shape = listOf("head", "body", "legs", "feet").any { next.slot(it) != look.slot(it) }
        look = next
        if (shape || cheer) stage?.play("Interact")
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF2A3350), Color(0xFF151824), Ink), radius = 1600f))
            .padding(horizontal = 40.dp, vertical = 28.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Nuvitar studio", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("Move onto an option to try it on. Your Nuvitar joins you in Watch Together and on your Thor.", color = Muted, fontSize = 14.sp)
                }
                Pill("◀ Turn") { yaw -= 0.6f }
                Spacer(Modifier.width(8.dp))
                Pill("Turn ▶") { yaw += 0.6f }
                Spacer(Modifier.width(20.dp))
                Pill("Surprise me") { change(Avatar3DLook.random(pack = AvatarCatalog.outfits[look.body]?.pack), cheer = true) }
                Spacer(Modifier.width(8.dp))
                Pill("Cancel") { onClose() }
                Spacer(Modifier.width(8.dp))
                Pill(if (saving) "Saving…" else "Save", primary = true) {
                    if (saving) return@Pill
                    if (!NuvitarRewards.lookAllowed(look, AvatarStore.profile.value)) {
                        hint = "Some of this is still locked: see the Cred Store."
                        return@Pill
                    }
                    saving = true
                    scope.launch {
                        val face = AvatarPortraits.get(context, look, Framing.Head, 192)?.toFace()
                        AvatarStore.saveBody(look, face)
                        saving = false
                        onClose()
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxSize()) {
                // Sections.
                LazyColumn(Modifier.width(210.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(Section.entries) { index, s ->
                        val showGroup = index == 0 || Section.entries[index - 1].group != s.group
                        Column {
                            if (showGroup) Text(s.group.uppercase(), color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 12.dp))
                            SectionRow(
                                label = s.label,
                                selected = s == section,
                                modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                onFocus = { section = s },
                            )
                        }
                    }
                }
                // The avatar.
                Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 16.dp).clip(RoundedCornerShape(24.dp)), contentAlignment = Alignment.BottomCenter) {
                    StageBackdrop(NuvitarStages.DEFAULT, Modifier.matchParentSize())
                    Avatar3DView(
                        looks = listOf(look),
                        modifier = Modifier.fillMaxSize(),
                        yaw = yaw,
                        framing = if (section.zoom) Framing.Bust else Framing.Full,
                        onStage = { stage = it },
                    )
                }
                // Options.
                Column(Modifier.width(500.dp).fillMaxHeight()) {
                    Text(section.label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(hint ?: " ", color = Gold, fontSize = 13.sp, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.height(8.dp))
                    Options(section, look, starts, onTry = { change(it) }, onMove = { stage?.play(it) }, onHint = { hint = it })
                }
            }
        }
    }
}

@Composable
private fun Options(section: Section, look: Avatar3DLook, starts: List<Avatar3DLook>, onTry: (Avatar3DLook) -> Unit, onMove: (String) -> Unit, onHint: (String?) -> Unit = {}) {
    val pack = AvatarCatalog.outfits[look.body]?.pack ?: "Male"
    val profile = AvatarStore.profile.collectAsState().value
    fun lockedHint(r: NuvitarRewards.Reward?): String? =
        r?.takeIf { !NuvitarRewards.unlocked(it, profile) }?.let { "\uD83D\uDD12 ${it.name}: ${NuvitarRewards.howToGet(it)}" }
    when (section) {
        Section.Start -> Grid(4) {
            items(starts.size) { i -> PictureTile(starts[i], Framing.Full, "", selected = starts[i] == look) { onTry(starts[i]) } }
        }
        Section.Build -> Grid(3) {
            items(listOf("Male", "Female")) { p ->
                val sample = remember(p, look.skin, look.hair, look.eyes) {
                    if (p == pack) look
                    else Avatar3DLook.random(seed = p.hashCode().toLong(), pack = p).copy(skin = look.skin, hair = look.hair, eyes = look.eyes, brows = look.brows)
                }
                PictureTile(sample, Framing.Full, packName(p), selected = p == pack) { if (p != pack) onTry(sample) }
            }
        }
        Section.Skin -> Swatches(AvatarColors.SKIN, look.skin) { onTry(look.copy(skin = it)) }
        Section.HairColor -> {
            val wild = NuvitarRewards.coloursUnlocked("wildhair", profile)
            Swatches(AvatarColors.HAIR, look.hair, locked = { !wild && it.lowercase() in AvatarColors.WILD_HAIR }, onLocked = { onHint(lockedHint(NuvitarRewards.forColours("wildhair"))) }) { onHint(null); onTry(look.copy(hair = it)) }
        }
        Section.EyeColor -> Swatches(AvatarColors.EYES, look.eyes) { onTry(look.copy(eyes = it)) }
        Section.Brows -> Swatches(AvatarColors.HAIR, look.brows) { onTry(look.copy(brows = it)) }
        Section.Head, Section.Top, Section.Bottoms, Section.Shoes -> {
            val slot = section.slot!!
            val outfits = AvatarCatalog.byPack(pack).filter { it.parts.containsKey(slot) }
            Grid(if (slot == "head") 4 else 3) {
                items(outfits, key = { it.id }) { o ->
                    val tried = look.withSlot(slot, o.id)
                    val hint = lockedHint(NuvitarRewards.forOutfit(o.id))
                    PictureTile(tried, if (slot == "head") Framing.Head else Framing.Full, o.label, selected = look.slot(slot) == o.id, locked = hint != null) {
                        onHint(hint)
                        if (hint == null) onTry(tried)
                    }
                }
            }
        }
        Section.TopColors, Section.BottomColors, Section.ShoeColors -> {
            val slot = section.slot!!
            val materials = AvatarCatalog.clothingMaterials(look, slot)
            if (materials.isEmpty()) {
                Text("Nothing to colour on this piece.", color = Muted, fontSize = 14.sp)
            } else {
                LazyVerticalGrid(GridCells.Fixed(8), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    materials.forEachIndexed { n, material ->
                        val key = "$slot:$material"
                        val original = AvatarCatalog.defaultColor(look, slot, material)
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text("Colour ${n + 1}", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                        }
                        val neon = NuvitarRewards.coloursUnlocked("neon", profile)
                        items((listOf(original) + AvatarColors.CLOTHES + NuvitarRewards.NEON).distinctBy { it.lowercase() }) { hex ->
                            if (!neon && hex.lowercase() in NuvitarRewards.NEON) {
                                Swatch(hex, selected = false, locked = true) { onHint(lockedHint(NuvitarRewards.forColours("neon"))) }
                                return@items
                            }
                            Swatch(hex, selected = (look.colors[key] ?: original).equals(hex, true)) {
                                onHint(null)
                                onTry(look.copy(colors = if (hex == original) look.colors - key else look.colors + (key to hex)))
                            }
                        }
                    }
                }
            }
        }
        Section.Moves -> Grid(3) {
            items(MOVES) { (anim, label) ->
                val hint = lockedHint(NuvitarRewards.forMove(anim))
                var focused by remember { mutableStateOf(false) }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (focused) Color.White.copy(alpha = 0.16f) else Card)
                        .border(2.dp, if (focused) Gold else Color.Transparent, RoundedCornerShape(14.dp))
                        .onFocusChanged { focused = it.isFocused; if (it.isFocused) { onHint(hint); if (hint == null) onMove(anim) } }
                        .clickable { if (hint == null) onMove(anim) }
                        .padding(vertical = 22.dp),
                    contentAlignment = Alignment.Center,
                ) { Text((if (hint != null) "\uD83D\uDD12 " else "") + label, color = if (hint != null) Muted else Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        Section.Title -> Grid(2) {
            val earned = listOf<String?>(null) + AvatarStore.BADGES.map { it.id }.filter { it in profile.badges }
            items(earned) { id ->
                val label = id?.let { AvatarStore.badge(it)?.title } ?: AvatarStore.titleFor(profile.level) + " (your level)"
                TextTile(label, selected = profile.titleBadge == id, sub = id?.let { AvatarStore.badge(it)?.description }) { AvatarStore.setTitle(id) }
            }
            if (earned.size == 1) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Earn badges to show their titles under your name.", color = Muted, fontSize = 13.sp)
            }
        }
        Section.Store -> CredStore(profile)
    }
}

@Composable
private fun TextTile(label: String, selected: Boolean, sub: String? = null, dim: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Color.White.copy(alpha = 0.16f) else Card)
            .border(2.dp, if (focused) Gold else if (selected) Gold.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(label, color = if (dim) Muted else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sub != null) Text(sub, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The Cred Store: every reward, what it takes, and a button to buy it with Screen Cred. */
@Composable
internal fun CredStore(profile: AvatarProfile) {
    val context = LocalContext.current
    val balance = NuvitarRewards.balance(profile)
    var message by remember { mutableStateOf<String?>(null) }
    Column {
        Text("You have $balance Cred to spend · ${profile.screenCred} Screen Cred earned", color = Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text("Buying never lowers your Screen Cred score.", color = Muted, fontSize = 12.sp)
        message?.let { Text(it, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(NuvitarRewards.ALL, key = { it.id }) { r ->
                val have = NuvitarRewards.unlocked(r, profile)
                val canBuy = !have && r.cost != null && balance >= r.cost
                TextTile(
                    label = (if (have) "\u2713 " else "\uD83D\uDD12 ") + r.name + " · " + r.kind.label,
                    selected = have,
                    sub = if (have) (if (r.id in profile.owned) "Bought" else if (NuvitarRewards.inSeason(r)) r.seasonLabel ?: "Unlocked" else "Unlocked") else NuvitarRewards.howToGet(r),
                    dim = !have && !canBuy,
                ) {
                    message = when {
                        have -> "${r.name} is already yours."
                        AvatarStore.buy(r.id) -> "Unlocked ${r.name}!"
                        r.cost == null -> "${r.name} can't be bought: ${NuvitarRewards.howToGet(r)}."
                        else -> "You need ${r.cost - balance} more Cred for ${r.name}."
                    }
                }
            }
        }
    }
    @Suppress("UNUSED_VARIABLE") val unused = context
}

@Composable
private fun Grid(columns: Int, content: androidx.compose.foundation.lazy.grid.LazyGridScope.() -> Unit) {
    LazyVerticalGrid(GridCells.Fixed(columns), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun PictureTile(look: Avatar3DLook, framing: Framing, label: String, selected: Boolean, locked: Boolean = false, onFocus: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Color.White.copy(alpha = 0.16f) else Card)
            .border(2.dp, if (focused) Gold else if (selected) Gold.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .clickable { onFocus() }
            .padding(6.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(if (framing == Framing.Full) 0.62f else 1f).clip(RoundedCornerShape(10.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF2C3550), Color(0xFF181B26)))),
        ) {
            AvatarPicture(look, Modifier.fillMaxSize(), framing = framing, size = if (framing == Framing.Full) 220 else 160)
            if (locked) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    Text("\uD83D\uDD12", fontSize = 26.sp)
                }
            }
        }
        if (label.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(label, color = if (focused) Color.White else Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Swatches(colors: List<String>, current: String, locked: (String) -> Boolean = { false }, onLocked: () -> Unit = {}, onPick: (String) -> Unit) {
    LazyVerticalGrid(GridCells.Fixed(6), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(colors) { hex ->
            if (locked(hex)) Swatch(hex, selected = false, locked = true) { onLocked() }
            else Swatch(hex, selected = hex.equals(current, true)) { onPick(hex) }
        }
    }
}

@Composable
private fun Swatch(hex: String, selected: Boolean, locked: Boolean = false, onFocus: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Gray).let { if (locked) it.copy(alpha = 0.35f) else it }
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .border(if (focused) 4.dp else 2.dp, if (focused) Gold else if (selected) Color.White else Color.White.copy(alpha = 0.18f), CircleShape)
            .padding(5.dp)
            .clip(CircleShape)
            .background(color)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .clickable { onFocus() },
    )
}

@Composable
private fun SectionRow(label: String, selected: Boolean, modifier: Modifier, onFocus: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) Color.White.copy(alpha = 0.16f) else if (selected) Card else Color.Transparent)
            .border(2.dp, if (focused) Gold else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .clickable { onFocus() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(label, color = if (focused || selected) Color.White else Muted, fontSize = 16.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun Pill(label: String, primary: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (primary) Gold else if (focused) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
            .border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(50))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Text(label, color = if (primary) Ink else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

// ====================================================================== Avatar in the sidebar

/** Sidebar → Avatar: you, full size, next to your level, Screen Cred and badges. */
@Composable
fun AvatarHome() {
    val context = LocalContext.current
    val profile by AvatarStore.profile.collectAsState()
    val drawsIn3d = rememberNuvitar3D()
    val has3d = drawsIn3d == true
    var stage by remember { mutableStateOf<AvatarStage?>(null) }
    val editFocus = remember { FocusRequester() }
    LaunchedEffect(stage) {
        delay(500)
        stage?.play("Wave")
    }
    LaunchedEffect(Unit) { runCatching { delay(200); editFocus.requestFocus() } }
    Row(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xFF1A2036), Ink))).padding(start = 24.dp, end = 32.dp, top = 24.dp)) {
        Column(Modifier.width(340.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            val body = profile.body
            val homeStage = com.nuvio.tv.thor.chat.PartyChat.settings.collectAsState().value.stage
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                StageBackdrop(homeStage, Modifier.matchParentSize())
                when {
                    has3d && body != null -> Avatar3DView(listOf(body), Modifier.fillMaxSize(), yaw = 0.2f, onStage = { stage = it })
                    profile.look != null -> Avatar(profile.look!!, Modifier.fillMaxWidth(0.8f).aspectRatio(200f / 240f), mood = AvatarMood.Happy)
                    else -> Text("Make your Nuvitar: it joins you in Watch Together and on your Thor.", color = Muted, fontSize = 15.sp, textAlign = TextAlign.Center)
                }
            }
            Row(Modifier.padding(vertical = 16.dp)) {
                Pill(if (body == null && profile.look == null) "Create Nuvitar" else "Edit Nuvitar", primary = true, modifier = Modifier.focusRequester(editFocus)) {
                    AvatarStore.studioOpen.value = true
                }
                if (has3d && body != null) {
                    Spacer(Modifier.width(10.dp))
                    Pill("Wave") { stage?.play("Wave") }
                }
            }
        }
        Spacer(Modifier.width(24.dp))
        Column(Modifier.weight(1f)) {
            if (drawsIn3d == false) No3DNote()
            Box(Modifier.weight(1f)) { AvatarProfileContent(null, showAvatar = false) }
        }
    }
}

// ====================================================================== Watch Together

/** The party, standing together in 3D like an Xbox 360 party. People without an avatar show their picture. */
@Composable
fun PartyLineup3D(party: ActiveParty, seen: Map<String, PartyAvatars.Seen>, mine: AvatarProfile, fallback: @Composable (Int) -> Unit): Boolean {
    if (rememberNuvitar3D() != true) return false
    val members = party.members.take(6)
    val withBodies = members.mapNotNull { m -> (if (m.id == party.memberId) mine.body else seen[m.id]?.body)?.let { m to it } }
    if (withBodies.isEmpty()) return false
    var stage by remember { mutableStateOf<AvatarStage?>(null) }
    var lastCount by remember { mutableStateOf(0) }
    LaunchedEffect(withBodies.size, stage) {
        if (withBodies.size > lastCount && stage != null) {
            delay(300)
            stage?.play("Wave", index = withBodies.lastIndex)
        }
        lastCount = withBodies.size
    }
    val stageId = com.nuvio.tv.thor.chat.PartyChat.settings.collectAsState().value.stage
    val light = NuvitarStages.of(stageId).light
    Column(Modifier.padding(bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.clip(RoundedCornerShape(18.dp))) {
                StageBackdrop(stageId, Modifier.matchParentSize())
                Column {
                    Avatar3DView(
                        looks = withBodies.map { it.second },
                        modifier = Modifier.size(width = (140 * withBodies.size.coerceAtLeast(2)).dp, height = 250.dp),
                        onStage = { stage = it },
                    )
                    Row(Modifier.width((140 * withBodies.size.coerceAtLeast(2)).dp).padding(bottom = 8.dp)) {
                        withBodies.forEach { (m, _) ->
                            val level = if (m.id == party.memberId) mine.level else seen[m.id]?.level
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (m.id == party.memberId) "You" else m.displayName,
                                    color = if (light) Color(0xFF15181F) else Color.White,
                                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                val title = if (m.id == party.memberId) AvatarStore.displayTitle(mine) else seen[m.id]?.title
                                if (level != null) Text(listOfNotNull("Lv $level", title).joinToString(" · "), color = if (light) Color(0xFF8A6512) else Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            members.forEachIndexed { i, m ->
                if (withBodies.none { it.first.id == m.id }) {
                    Spacer(Modifier.width(12.dp))
                    fallback(i)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        StagePicker(stageId) { id -> com.nuvio.tv.thor.chat.PartyChat.update { it.copy(stage = id) } }
    }
    return true
}


// ====================================================================== stages

/** A stage picture filling its box, anchored to the floor (bottom centre), like a theatre backdrop. */
@Composable
fun StageBackdrop(stageId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap = remember(stageId) { NuvitarStages.bitmap(context, stageId)?.asImageBitmap() }
    if (bitmap != null) {
        androidx.compose.foundation.Image(bitmap, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.BottomCenter, modifier = modifier)
    } else {
        Box(modifier.background(Color(0xFFEEF2F6)))
    }
}

/** Stage thumbnails: move onto one to try it, the room changes as you go. */
@Composable
fun StagePicker(current: String, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val profile = AvatarStore.profile.collectAsState().value
    Column {
        Text("Stage · ${NuvitarStages.of(current).label}", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(NuvitarStages.ALL.size) { i ->
                val st = NuvitarStages.ALL[i]
                val reward = NuvitarRewards.forStage(st.id)
                val open = NuvitarRewards.unlocked(reward, profile)
                var focused by remember { mutableStateOf(false) }
                val thumb = remember(st.id) { NuvitarStages.bitmap(context, st.id, thumb = true)?.asImageBitmap() }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(104.dp)) {
                    Box(
                        Modifier
                            .size(width = 104.dp, height = 58.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(if (focused) 3.dp else 2.dp, if (focused) Color.White else if (st.id == current) Gold else Color.Transparent, RoundedCornerShape(10.dp))
                            .onFocusChanged { focused = it.isFocused; if (it.isFocused && open) onPick(st.id) }
                            .clickable { if (open) onPick(st.id) },
                    ) {
                        if (thumb != null) androidx.compose.foundation.Image(thumb, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        if (!open) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) { Text("\uD83D\uDD12", fontSize = 18.sp) }
                    }
                    Text(
                        if (!open && focused && reward != null) NuvitarRewards.howToGet(reward) else st.label,
                        color = if (focused || st.id == current) Color.White else Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}


/** Head shots drawn before the Option D look are drawn again once, so chat, toasts and the Thor match. */
@Composable
fun NuvitarFaceRefresh() {
    val context = LocalContext.current
    val body = AvatarStore.profile.collectAsState().value.body ?: return
    LaunchedEffect(body) {
        val prefs = context.getSharedPreferences("thor_nuvitar", android.content.Context.MODE_PRIVATE)
        if (prefs.getString("faceStyle", null) == "d") return@LaunchedEffect
        delay(4_000)
        val face = AvatarPortraits.get(context, body, Framing.Head, 192)?.toFace() ?: return@LaunchedEffect
        AvatarStore.saveBody(body, face)
        prefs.edit().putString("faceStyle", "d").apply()
    }
}


/** 3D didn't draw on this TV: say so, what the test saw (so it can be sent in a photo), and offer to test again. */
@Composable
private fun No3DNote() {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(RoundedCornerShape(16.dp)).background(Card).padding(16.dp)) {
        Text("3D Nuvitars don't draw on this TV yet, so you get the 2D Nuvitar here.", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(AvatarEngine.notes.joinToString("\n"), color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        Pill("Test 3D again") { AvatarEngine.recheck() }
    }
}
