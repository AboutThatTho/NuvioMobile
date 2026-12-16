package com.nuvio.app.features.player.dualscreen.avatar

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

/** Make or change your Nuvitar on the Thor. It's saved here and sent to Nuvio TV Thor when they're linked. */
object NuvitarStudio {
    val open = MutableStateFlow(false)

    fun save(look: Avatar3DLook) {
        val base = com.nuvio.app.features.thor.Nuvitars.meJson.value?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: JSONObject().put("level", 1).put("title", "Rookie").put("nextLevelXp", 100)
        base.put("body", look.toJson())
        base.remove("face") // the TV draws a new head shot and sends it back
        ThorAvatar.onMe(base)
        if (com.nuvio.app.features.player.dualscreen.ThorLink.isOpen()) {
            com.nuvio.app.features.player.dualscreen.ThorLink.send(JSONObject().put("t", "nuvitarSave").put("body", look.toJson()))
        } else {
            NuvitarLink.savePending(look.toJson())
        }
    }
}

private val Gold = Color(0xFFF5C451)
private val Card = Color(0xFF1A1D24)
private val Muted = Color(0xFFB4BAC4)

private enum class Part(val label: String, val slot: String? = null, val zoom: Boolean = false) {
    Start("Start"), Build("Body type"), Skin("Skin"),
    Head("Face & hair", "head", true), HairColor("Hair colour", zoom = true), EyeColor("Eyes", zoom = true), Brows("Eyebrows", zoom = true),
    Top("Top", "body"), TopColors("Top colours", "body"), Bottoms("Bottoms", "legs"), BottomColors("Bottom colours", "legs"),
    Shoes("Shoes", "feet"), ShoeColors("Shoe colours", "feet"), Moves("Moves"),
}

private val MOVES = listOf("Wave" to "Wave", "Interact" to "Thumbs up", "Run" to "Run", "Walk" to "Walk", "Roll" to "Roll", "Punch_Right" to "Jab", "HitRecieve" to "Oof", "Idle" to "Bounce")

/** Shows the studio over [content]'s screen while it's open. */
@Composable
fun NuvitarStudioHost() {
    val open by NuvitarStudio.open.collectAsState()
    if (open) NuvitarStudioScreen(onClose = { NuvitarStudio.open.value = false })
}

@Composable
fun NuvitarStudioScreen(onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val has3d = remember { AvatarEngine.ensure(context) }
    val me by ThorAvatar.me.collectAsState()
    val starts = remember { Avatar3DLook.startingPoints() }
    var look by remember { mutableStateOf(me?.body ?: starts.first()) }
    var part by remember { mutableStateOf(if (me?.body == null) Part.Start else Part.Head) }
    var yaw by remember { mutableFloatStateOf(0.25f) }
    var stage by remember { mutableStateOf<AvatarStage?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(part) { hint = null }
    BackHandler { onClose() }
    LaunchedEffect(stage) { delay(400); stage?.play("Wave") }

    fun change(next: Avatar3DLook) {
        if (next == look) return
        val shape = listOf("head", "body", "legs", "feet").any { next.slot(it) != look.slot(it) }
        look = next
        if (shape) stage?.play("Interact")
    }

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF2A3350), Color(0xFF12141C), Color(0xFF0B0C10))))
            .clickable(enabled = false) {},
    ) {
        if (!has3d) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Nuvitars need 3D, which isn't available here.", color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Chip("Close", primary = true) { onClose() }
            }
            return@Box
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip("Cancel") { onClose() }
                Text("Nuvitar studio", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                Chip("Save", primary = true) {
                    if (!NuvitarRewards.lookAllowed(look, me?.unlocked.orEmpty())) {
                        hint = "Some of this is still locked. Unlock it on your TV (Nuvitar → Cred Store)."
                        return@Chip
                    }
                    NuvitarStudio.save(look)
                    onClose()
                }
            }
            Box(Modifier.weight(0.46f).fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(18.dp))) {
                StageBackdrop(NuvitarStages.DEFAULT, Modifier.matchParentSize())
                Avatar3DView(
                    looks = listOf(look),
                    modifier = Modifier.fillMaxSize(),
                    yaw = yaw,
                    framing = if (part.zoom) Framing.Bust else Framing.Full,
                    onStage = { stage = it },
                )
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("◀") { yaw -= 0.6f }
                    Chip("Surprise me") { change(Avatar3DLook.random(pack = AvatarCatalog.outfits[look.body]?.pack)) }
                    Chip("▶") { yaw += 0.6f }
                }
            }
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(Part.entries) { p ->
                    val selected = p == part
                    Text(
                        p.label,
                        color = if (selected) Color.Black else Color.White,
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) Gold else Card).clickable { part = p }.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
            Text(hint ?: " ", color = Gold, fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
            Box(Modifier.weight(0.54f).fillMaxWidth()) {
                PartOptions(part, look, starts, me?.unlocked.orEmpty(), onTry = { change(it) }, onMove = { stage?.play(it) }, onHint = { hint = it })
            }
        }
    }
}

@Composable
private fun PartOptions(part: Part, look: Avatar3DLook, starts: List<Avatar3DLook>, unlocked: Set<String>, onTry: (Avatar3DLook) -> Unit, onMove: (String) -> Unit, onHint: (String?) -> Unit) {
    val pack = AvatarCatalog.outfits[look.body]?.pack ?: "Male"
    fun lockedHint(r: NuvitarRewards.Reward?): String? =
        r?.takeIf { !NuvitarRewards.unlocked(it, unlocked) }?.let { "\uD83D\uDD12 ${it.name}: ${NuvitarRewards.howToGet(it)}" }
    when (part) {
        Part.Start -> Grid(4) { items(starts) { s -> Tile(s, Framing.Full, "", s == look) { onTry(s) } } }
        Part.Build -> Grid(3) {
            items(listOf("Male", "Female")) { p ->
                val sample = remember(p, look.skin, look.hair, look.eyes) {
                    if (p == pack) look else Avatar3DLook.random(seed = p.hashCode().toLong(), pack = p).copy(skin = look.skin, hair = look.hair, eyes = look.eyes, brows = look.brows)
                }
                Tile(sample, Framing.Full, if (p == "Female") "Style B" else "Style A", p == pack) { if (p != pack) onTry(sample) }
            }
        }
        Part.Skin -> Swatches(AvatarColors.SKIN, look.skin) { onTry(look.copy(skin = it)) }
        Part.HairColor -> {
            val wildHint = lockedHint(NuvitarRewards.forColours("wildhair"))
            Swatches(AvatarColors.HAIR, look.hair) {
                if (wildHint != null && it.lowercase() in AvatarColors.WILD_HAIR) onHint(wildHint) else { onHint(null); onTry(look.copy(hair = it)) }
            }
        }
        Part.EyeColor -> Swatches(AvatarColors.EYES, look.eyes) { onTry(look.copy(eyes = it)) }
        Part.Brows -> Swatches(AvatarColors.HAIR, look.brows) { onTry(look.copy(brows = it)) }
        Part.Head, Part.Top, Part.Bottoms, Part.Shoes -> {
            val slot = part.slot!!
            val outfits = AvatarCatalog.byPack(pack).filter { it.parts.containsKey(slot) }
            Grid(if (slot == "head") 4 else 3) {
                items(outfits, key = { it.id }) { o ->
                    val tried = look.withSlot(slot, o.id)
                    val h = lockedHint(NuvitarRewards.forOutfit(o.id))
                    Tile(tried, if (slot == "head") Framing.Head else Framing.Full, (if (h != null) "\uD83D\uDD12 " else "") + o.label, look.slot(slot) == o.id) {
                        onHint(h)
                        if (h == null) onTry(tried)
                    }
                }
            }
        }
        Part.TopColors, Part.BottomColors, Part.ShoeColors -> {
            val slot = part.slot!!
            val materials = AvatarCatalog.clothingMaterials(look, slot)
            if (materials.isEmpty()) {
                Text("Nothing to colour on this piece.", color = Muted, fontSize = 13.sp)
            } else {
                LazyVerticalGrid(GridCells.Fixed(9), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    materials.forEachIndexed { n, material ->
                        val key = "$slot:$material"
                        val original = AvatarCatalog.defaultColor(look, slot, material)
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text("Colour ${n + 1}", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                        }
                        val neonHint = lockedHint(NuvitarRewards.forColours("neon"))
                        items((listOf(original) + AvatarColors.CLOTHES + NuvitarRewards.NEON).distinctBy { it.lowercase() }) { hex ->
                            Swatch(hex, (look.colors[key] ?: original).equals(hex, true)) {
                                if (neonHint != null && hex.lowercase() in NuvitarRewards.NEON) { onHint(neonHint); return@Swatch }
                                onHint(null)
                                onTry(look.copy(colors = if (hex == original) look.colors - key else look.colors + (key to hex)))
                            }
                        }
                    }
                }
            }
        }
        Part.Moves -> Grid(4) {
            items(MOVES) { (anim, label) ->
                val h = lockedHint(NuvitarRewards.forMove(anim))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Card).clickable { onHint(h); if (h == null) onMove(anim) }.padding(vertical = 18.dp),
                ) { Text((if (h != null) "\uD83D\uDD12 " else "") + label, color = if (h != null) Muted else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun Grid(columns: Int, content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(GridCells.Fixed(columns), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun Tile(look: Avatar3DLook, framing: Framing, label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Card)
            .border(2.dp, if (selected) Gold else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(5.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(if (framing == Framing.Full) 0.62f else 1f).clip(RoundedCornerShape(9.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF2C3550), Color(0xFF181B26)))),
        ) { AvatarPicture(look, Modifier.fillMaxSize(), framing = framing, size = if (framing == Framing.Full) 200 else 140) }
        if (label.isNotEmpty()) Text(label, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun Swatches(colors: List<String>, current: String, onPick: (String) -> Unit) {
    LazyVerticalGrid(GridCells.Fixed(6), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(colors) { hex -> Swatch(hex, hex.equals(current, true)) { onPick(hex) } }
    }
}

@Composable
private fun Swatch(hex: String, selected: Boolean, onClick: () -> Unit) {
    val color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Gray)
    Box(
        Modifier.aspectRatio(1f).clip(CircleShape)
            .border(if (selected) 4.dp else 2.dp, if (selected) Gold else Color.White.copy(alpha = 0.18f), CircleShape)
            .padding(5.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
    )
}

@Composable
private fun Chip(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Text(
        label,
        color = if (primary) Color.Black else Color.White,
        fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (primary) Gold else Color.White.copy(alpha = 0.12f)).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    )
}
