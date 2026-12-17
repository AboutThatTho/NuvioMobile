package com.nuvio.tv.thor.avatar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.thor.ui.redesign.Thor
import com.nuvio.tv.thor.ui.redesign.ThorButton
import com.nuvio.tv.thor.ui.redesign.ThorTab
import com.nuvio.tv.thor.ui.redesign.ThorText
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The Studio's categories, across the top. Each opens its own picker and frames the part of the body it's about. */
internal enum class StudioCategory(val label: Int, val subs: List<Int>) {
    Build(R.string.thor_studio_build, listOf(R.string.thor_studio_start, R.string.thor_studio_body, R.string.thor_studio_skin)),
    Face(R.string.thor_studio_face, listOf(R.string.thor_studio_face_shape, R.string.thor_studio_eyes, R.string.thor_studio_brows)),
    Hair(R.string.thor_studio_hair, listOf(R.string.thor_studio_hair_colour)),
    Wardrobe(R.string.thor_studio_wardrobe, listOf(R.string.thor_studio_tops, R.string.thor_studio_bottoms, R.string.thor_studio_shoes)),
    Moves(R.string.thor_studio_moves, emptyList()),
    Titles(R.string.thor_studio_titles, emptyList()),
    Store(R.string.thor_studio_store, emptyList()),
}

/** Which way the camera looks at the Nuvitar for a category: the head for faces, the torso for tops, the feet for shoes. */
internal fun framingFor(category: StudioCategory, sub: Int): Framing = when (category) {
    StudioCategory.Face, StudioCategory.Hair -> Framing.Head
    StudioCategory.Wardrobe -> when (sub) { 0 -> Framing.Bust; 2 -> Framing.Feet; else -> Framing.Full }
    else -> Framing.Full
}

/** Saves are one at a time, per app (and so per profile). */
private val studioSaves = Mutex()

/** The live 3D stage: [look] at [framing], turned by [yaw]; [onStage] hands back the stage for moves. */
typealias StudioStage = @Composable BoxScope.(look: Avatar3DLook, framing: Framing, yaw: Float, onStage: (AvatarStage) -> Unit) -> Unit

private val LiveStage: StudioStage = { look, framing, yaw, onStage ->
    Avatar3DView(looks = listOf(look), modifier = Modifier.fillMaxSize(), yaw = yaw, framing = framing, onStage = onStage)
}

/**
 * Nuvitar Studio: the character takes half the screen on the studio backdrop; the other half is a fitting room for
 * the category chosen across the top. Moving onto an option tries it on; OK puts it in the draft; Undo/Redo step
 * through the draft; Save look keeps it (and updates your portrait and your Thor once); Back steps out of a close-up,
 * then asks before throwing away unsaved changes.
 */
@Composable
fun NuvitarStudio(onClose: () -> Unit, stage: StudioStage = LiveStage) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AvatarCatalog.load(context) }
    val scope = rememberCoroutineScope()
    val profile by AvatarStore.profile.collectAsState()
    val starts = remember { Avatar3DLook.startingPoints() }
    val profileId = com.nuvio.tv.core.profile.ActiveProfile.id
    var draft by remember(profileId) { mutableStateOf(StudioDraft(profile.body ?: starts.first())) }
    var category by remember {
        mutableStateOf(
            AvatarStore.studioStart.value?.let { start -> StudioCategory.entries.firstOrNull { it.name == start } }
                ?: if (profile.body == null) StudioCategory.Build else StudioCategory.Wardrobe,
        )
    }
    LaunchedEffect(Unit) { AvatarStore.studioStart.value = null } // a one-off: the next opening starts as usual
    var sub by remember { mutableIntStateOf(0) }
    var yaw by remember { mutableFloatStateOf(0.25f) }
    var zoom by remember { mutableIntStateOf(0) } // 0 the category's framing, then closer
    var liveStage by remember { mutableStateOf<AvatarStage?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    val firstTab = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstTab.requestFocus() } }
    LaunchedEffect(liveStage) { kotlinx.coroutines.delay(400); liveStage?.play("Wave") }
    LaunchedEffect(category, sub) { hint = null; draft = draft.clearPreview(); zoom = 0 }

    val baseFraming = framingFor(category, sub)
    val framing = when (zoom) { 0 -> baseFraming; 1 -> if (baseFraming == Framing.Full) Framing.Bust else Framing.Head; else -> Framing.Head }
    val inspecting = zoom != 0 || kotlin.math.abs(yaw - 0.25f) > 0.01f
    val allowed = { l: Avatar3DLook -> NuvitarRewards.lookAllowed(l, AvatarStore.profile.value) }

    fun save() {
        if (saving) return
        val look = draft.equipped
        if (!allowed(look)) { message = context.getString(R.string.thor_studio_locked_save); return }
        saving = true
        message = context.getString(R.string.thor_studio_saving)
        scope.launch {
            studioSaves.withLock {
                val ok = runCatching {
                    val face = AvatarPortraits.get(context, look, Framing.Head, 192)?.let { faceOf(it) }
                    AvatarStore.saveBody(look, face)
                }.isSuccess
                if (ok) {
                    draft = draft.persisted(look)
                    message = context.getString(R.string.thor_studio_saved)
                } else {
                    message = context.getString(R.string.thor_studio_save_failed)
                }
            }
            saving = false
        }
    }

    BackHandler {
        when {
            confirmLeave -> confirmLeave = false
            draft.preview != null -> draft = draft.clearPreview()
            inspecting -> { zoom = 0; yaw = 0.25f }
            draft.dirty -> confirmLeave = true
            else -> onClose()
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF090E17))) {
        // The studio backdrop under the live model: the spotlight falls on the stage half.
        Image(painterResource(R.drawable.nuvitar_studio), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 14.dp)) {
            // Title, categories and Save look.
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                ThorText(stringResource(R.string.thor_studio_title), 24.sp, Color.White, FontWeight.Black)
                Spacer(Modifier.width(18.dp))
                LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(StudioCategory.entries) { c ->
                        ThorTab(
                            stringResource(c.label), c == category, Thor.MusicAccent,
                            modifier = if (c == StudioCategory.entries.first()) Modifier.focusRequester(firstTab) else Modifier,
                            onFocus = { if (category != c) { category = c; sub = 0 } },
                        ) { category = c; sub = 0 }
                    }
                }
                ThorButton(
                    stringResource(if (saving) R.string.thor_studio_saving else R.string.thor_studio_save),
                    primary = draft.dirty, enabled = draft.dirty && !saving,
                    state = stringResource(if (draft.dirty) R.string.thor_studio_unsaved else R.string.thor_studio_no_changes),
                ) { save() }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val compact = maxWidth < 800.dp || maxHeight < 355.dp
                val stageH = maxHeight
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    // The character: half the screen.
                    Box(Modifier.weight(if (compact) 0.44f else 0.51f).fillMaxHeight().clipToBounds()) {
                        // Floor contact: a soft shadow where the feet meet the studio floor (full view only).
                        if (framing == Framing.Full) Box(
                            Modifier.align(Alignment.BottomCenter).padding(bottom = stageH * 0.1f).fillMaxWidth(0.42f).height(26.dp)
                                .background(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent))),
                        )
                        stage(draft.shown, framing, yaw) { liveStage = it }
                        Row(Modifier.align(Alignment.BottomStart).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ThorButton(stringResource(R.string.thor_studio_rotate), icon = Icons.Default.ScreenRotation, quiet = true) { yaw += 0.8f }
                            ThorButton(
                                stringResource(R.string.thor_studio_zoom), icon = Icons.Default.ZoomIn, quiet = true,
                                state = stringResource(if (zoom == 0) R.string.thor_studio_zoom_out else R.string.thor_studio_zoom_in),
                            ) { zoom = (zoom + 1) % 3 }
                        }
                    }
                    Column(Modifier.weight(if (compact) 0.56f else 0.49f).fillMaxHeight()) {
                        Picker(
                            category = category, sub = sub, onSub = { sub = it }, draft = draft, starts = starts, profile = profile,
                            columns = if (compact) 2 else 3,
                            onTry = { draft = draft.tryOn(it) },
                            onEquip = { l, lock ->
                                if (lock != null) hint = lock else { hint = null; draft = draft.equip(l, allowed); liveStage?.play("Interact") }
                            },
                            onHint = { hint = it },
                            onMove = { liveStage?.play(it) },
                        )
                    }
                }
            }
            // Undo / Redo / Discard, what's going on, and Back.
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThorButton(stringResource(R.string.thor_studio_undo), icon = Icons.AutoMirrored.Filled.Undo, quiet = true, enabled = draft.canUndo) { draft = draft.stepBack() }
                ThorButton(stringResource(R.string.thor_studio_redo), icon = Icons.AutoMirrored.Filled.Redo, quiet = true, enabled = draft.canRedo) { draft = draft.stepForward() }
                if (draft.dirty) ThorButton(stringResource(R.string.thor_studio_discard), quiet = true) { draft = draft.discard(); message = context.getString(R.string.thor_studio_discarded) }
                Spacer(Modifier.width(8.dp))
                ThorText(hint ?: message ?: "", 14.sp, if (hint != null) Thor.MusicAccent else Thor.Muted, lines = 2, modifier = Modifier.weight(1f))
                ThorButton(stringResource(R.string.thor_studio_back), quiet = true) { if (draft.dirty) confirmLeave = true else onClose() }
            }
        }
        if (confirmLeave) LeaveDialog(
            onSave = { confirmLeave = false; save() },
            onDiscard = { confirmLeave = false; draft = draft.discard(); onClose() },
            onKeep = { confirmLeave = false },
        )
    }
}

@Composable
private fun LeaveDialog(onSave: () -> Unit, onDiscard: () -> Unit, onKeep: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(460.dp).clip(Thor.Soft).background(Thor.Card).padding(26.dp)) {
            ThorText(stringResource(R.string.thor_studio_leave_title), 22.sp, Color.White, FontWeight.Black)
            ThorText(stringResource(R.string.thor_studio_leave_text), 15.sp, Thor.Muted, lines = 3, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThorButton(stringResource(R.string.thor_studio_save), primary = true, modifier = Modifier.focusRequester(first), onClick = onSave)
                ThorButton(stringResource(R.string.thor_studio_discard), onClick = onDiscard)
                ThorButton(stringResource(R.string.thor_studio_keep), quiet = true, onClick = onKeep)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ the fitting room

/** One option in the picker: the look it gives, how to picture it, its name, and why it's locked (if it is). */
private data class Option(val key: String, val look: Avatar3DLook, val framing: Framing, val label: String, val lock: String?)

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Picker(
    category: StudioCategory,
    sub: Int,
    onSub: (Int) -> Unit,
    draft: StudioDraft<Avatar3DLook>,
    starts: List<Avatar3DLook>,
    profile: AvatarProfile,
    columns: Int,
    onTry: (Avatar3DLook) -> Unit,
    onEquip: (Avatar3DLook, String?) -> Unit,
    onHint: (String?) -> Unit,
    onMove: (String) -> Unit,
) {
    val look = draft.equipped
    val pack = AvatarCatalog.outfits[look.body]?.pack ?: "Male"
    fun lockOf(r: NuvitarRewards.Reward?): String? =
        r?.takeIf { !NuvitarRewards.unlocked(it, profile) }?.let { "${it.name}: ${NuvitarRewards.howToGet(it)}" }

    ThorText(stringResource(category.label), 30.sp, Color.White, FontWeight.Black)
    if (category.subs.size > 1) Row(Modifier.padding(top = 2.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        category.subs.forEachIndexed { i, res -> ThorTab(stringResource(res), i == sub, Thor.MusicAccent, onFocus = { onSub(i) }) { onSub(i) } }
    } else Spacer(Modifier.height(10.dp))

    when (category) {
        StudioCategory.Build -> when (sub) {
            0 -> OptionGrid(starts.mapIndexed { i, s -> Option("start$i", s, Framing.Full, "Look ${i + 1}", null) }, draft, columns, onTry, onEquip, onHint)
            1 -> OptionGrid(
                listOf("Male", "Female").map { p ->
                    val sample = if (p == pack) look else Avatar3DLook.random(seed = p.hashCode().toLong(), pack = p).copy(skin = look.skin, hair = look.hair, eyes = look.eyes, brows = look.brows)
                    Option("pack$p", sample, Framing.Full, if (p == "Female") "Style B" else "Style A", null)
                },
                draft, columns, onTry, onEquip, onHint,
            )
            else -> ColourRow(stringResource(R.string.thor_studio_skin), AvatarColors.SKIN.map { it to null }, look.skin, { onTry(look.copy(skin = it)) }) { hex, _ -> onEquip(look.copy(skin = hex), null) }
        }
        StudioCategory.Face -> when (sub) {
            0 -> SlotGrid("head", pack, look, draft, columns, ::lockOf, onTry, onEquip, onHint)
            1 -> ColourRow(stringResource(R.string.thor_studio_eyes), AvatarColors.EYES.map { it to null }, look.eyes, { onTry(look.copy(eyes = it)) }) { hex, _ -> onEquip(look.copy(eyes = hex), null) }
            else -> ColourRow(stringResource(R.string.thor_studio_brows), AvatarColors.HAIR.map { it to null }, look.brows, { onTry(look.copy(brows = it)) }) { hex, _ -> onEquip(look.copy(brows = hex), null) }
        }
        StudioCategory.Hair -> {
            val wild = NuvitarRewards.coloursUnlocked("wildhair", profile)
            val wildLock = lockOf(NuvitarRewards.forColours("wildhair"))
            ColourRow(
                stringResource(R.string.thor_studio_hair_colour),
                AvatarColors.HAIR.map { it to (if (!wild && it.lowercase() in AvatarColors.WILD_HAIR) wildLock else null) },
                look.hair, { onTry(look.copy(hair = it)) },
            ) { hex, lock -> onEquip(look.copy(hair = hex), lock) }
        }
        StudioCategory.Wardrobe -> {
            val slot = listOf("body", "legs", "feet")[sub.coerceIn(0, 2)]
            Box(Modifier.weight(1f)) { SlotGrid(slot, pack, look, draft, columns, ::lockOf, onTry, onEquip, onHint) }
            GarmentColours(slot, look, profile, onTry, onEquip, ::lockOf)
        }
        StudioCategory.Moves -> Moves(columns, ::lockOf, onHint, onMove)
        StudioCategory.Titles -> Titles(profile)
        StudioCategory.Store -> CredStore(profile)
    }
}

@Composable
private fun SlotGrid(
    slot: String, pack: String, look: Avatar3DLook, draft: StudioDraft<Avatar3DLook>, columns: Int,
    lockOf: (NuvitarRewards.Reward?) -> String?,
    onTry: (Avatar3DLook) -> Unit, onEquip: (Avatar3DLook, String?) -> Unit, onHint: (String?) -> Unit,
) {
    val outfits = AvatarCatalog.byPack(pack).filter { it.parts.containsKey(slot) }
    val framing = when (slot) { "head" -> Framing.Head; "body" -> Framing.Bust; "feet" -> Framing.Feet; else -> Framing.Full }
    OptionGrid(outfits.map { o -> Option(o.id, look.withSlot(slot, o.id), framing, o.label, lockOf(NuvitarRewards.forOutfit(o.id))) }, draft, columns, onTry, onEquip, onHint)
}

/** A 3 × 2 (or 2-wide) grid of small renders, scrolling for more. One stage draws them all, cached. */
@Composable
private fun OptionGrid(
    options: List<Option>, draft: StudioDraft<Avatar3DLook>, columns: Int,
    onTry: (Avatar3DLook) -> Unit, onEquip: (Avatar3DLook, String?) -> Unit, onHint: (String?) -> Unit,
) {
    if (options.isEmpty()) {
        ThorText(stringResource(R.string.thor_studio_nothing), 15.sp, Thor.Muted, lines = 2)
        return
    }
    // Two rows fit on the first screen whatever the TV's size; more scroll in.
    BoxWithConstraints {
        val tile = ((maxHeight - 10.dp - 8.dp - 22.dp * 2) / 2).coerceIn(84.dp, 240.dp)
        LazyVerticalGrid(GridCells.Fixed(columns), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(4.dp)) {
            items(options, key = { it.key }) { o ->
                OptionTile(o, equipped = o.look == draft.equipped, tileHeight = tile, onFocus = { onHint(o.lock); onTry(o.look) }) { onEquip(o.look, o.lock) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OptionTile(o: Option, equipped: Boolean, tileHeight: androidx.compose.ui.unit.Dp, onFocus: () -> Unit, onClick: () -> Unit) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val image by produceState<android.graphics.Bitmap?>(null, o.look, o.framing) {
        value = runCatching { AvatarPortraits.get(context, o.look, o.framing, if (o.framing == Framing.Full) 220 else 170) }.getOrNull()
    }
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(tileHeight)
                .clip(Thor.Cut)
                .background(Brush.verticalGradient(listOf(Color(0xFF242B3A), Color(0xFF151A24))))
                .border(if (focused) 3.dp else 0.dp, if (focused) Thor.Paper else Color.Transparent, Thor.Cut)
                .onFocusChanged {
                    if (focused != it.isFocused) {
                        focused = it.isFocused
                        if (it.isFocused) onFocus()
                    }
                }
                .semantics {
                    contentDescription = o.label.ifBlank { "Look" }
                    stateDescription = listOfNotNull(if (equipped) "Equipped" else null, o.lock?.let { "Locked" }).joinToString(", ")
                }
                .combinedClickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = image
            if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(6.dp))
            else Icon(Icons.Default.Person, contentDescription = null, tint = Thor.Dim.copy(alpha = 0.6f), modifier = Modifier.fillMaxSize(0.42f)) // until the render arrives
            if (equipped) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(Thor.MusicAccent), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Thor.Ink, modifier = Modifier.size(15.dp))
            }
            if (o.lock != null) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.42f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
        if (o.label.isNotBlank()) ThorText(o.label, 12.sp, if (focused) Thor.Paper else Thor.Muted, FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
    }
}

/** The colours of the garment in [slot]: a chip per part that takes colour, and a short row of swatches. */
@Composable
private fun GarmentColours(
    slot: String, look: Avatar3DLook, profile: AvatarProfile,
    onTry: (Avatar3DLook) -> Unit, onEquip: (Avatar3DLook, String?) -> Unit, lockOf: (NuvitarRewards.Reward?) -> String?,
) {
    val materials = AvatarCatalog.clothingMaterials(look, slot)
    var part by remember(slot, look.slot(slot)) { mutableIntStateOf(0) }
    val garment = AvatarCatalog.outfits[look.slot(slot)]?.label.orEmpty()
    if (materials.isEmpty()) {
        ThorText(garment, 16.sp, Color.White, FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        return
    }
    val material = materials[part.coerceIn(0, materials.lastIndex)]
    val key = "$slot:$material"
    val original = AvatarCatalog.defaultColor(look, slot, material)
    val neon = NuvitarRewards.coloursUnlocked("neon", profile)
    val neonLock = lockOf(NuvitarRewards.forColours("neon"))
    val swatches = (listOf(original) + AvatarColors.CLOTHES.take(9) + NuvitarRewards.NEON.take(3)).distinctBy { it.lowercase() }
        .map { it to (if (!neon && it.lowercase() in NuvitarRewards.NEON) neonLock else null) }
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        ThorText(garment, 16.sp, Color.White, FontWeight.Bold)
        if (materials.size > 1) {
            Spacer(Modifier.width(10.dp))
            materials.indices.forEach { i -> ThorTab("${i + 1}", i == part, Thor.MusicAccent) { part = i } }
        }
    }
    ColourRow(
        null, swatches, look.colors[key] ?: original,
        onFocus = { hex -> onTry(look.copy(colors = if (hex == original) look.colors - key else look.colors + (key to hex))) },
    ) { hex, lock -> onEquip(look.copy(colors = if (hex == original) look.colors - key else look.colors + (key to hex)), lock) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColourRow(title: String?, colours: List<Pair<String, String?>>, current: String, onFocus: (String) -> Unit, onPick: (String, String?) -> Unit) {
    title?.let { ThorText(it, 16.sp, Color.White, FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp)) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
        items(colours, key = { it.first }) { (hex, lock) ->
            var focused by remember { mutableStateOf(false) }
            val on = hex.equals(current, true)
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Thor.parse(hex) ?: Color.Gray)
                    .border(
                        if (focused) 4.dp else if (on) 3.dp else 1.dp,
                        if (focused) Thor.Paper else if (on) Thor.MusicAccent else Color.White.copy(alpha = 0.25f),
                        CircleShape,
                    )
                    .onFocusChanged {
                        if (focused != it.isFocused) {
                            focused = it.isFocused
                            if (it.isFocused) onFocus(hex)
                        }
                    }
                    .semantics { contentDescription = hex; stateDescription = listOfNotNull(if (on) "Equipped" else null, lock?.let { "Locked" }).joinToString(", ") }
                    .combinedClickable { onPick(hex, lock) },
                contentAlignment = Alignment.Center,
            ) {
                if (lock != null) Icon(Icons.Default.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                else if (on) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Moves(columns: Int, lockOf: (NuvitarRewards.Reward?) -> String?, onHint: (String?) -> Unit, onMove: (String) -> Unit) {
    val moves = listOf("Wave" to "Wave", "Interact" to "Thumbs up", "Run" to "Run", "Walk" to "Walk", "Roll" to "Roll", "Punch_Right" to "Jab", "HitRecieve" to "Oof", "Idle" to "Bounce")
    LazyVerticalGrid(GridCells.Fixed(columns), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(4.dp)) {
        items(moves) { (anim, label) ->
            val lock = lockOf(NuvitarRewards.forMove(anim))
            ThorButton(label, icon = if (lock != null) Icons.Default.Lock else null, onFocus = { onHint(lock); if (lock == null) onMove(anim) }) { if (lock == null) onMove(anim) else onHint(lock) }
        }
    }
}

@Composable
private fun Titles(profile: AvatarProfile) {
    val earned = listOf<String?>(null) + AvatarStore.BADGES.map { it.id }.filter { it in profile.badges }
    LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(4.dp)) {
        items(earned) { id ->
            val label = id?.let { AvatarStore.badge(it)?.title } ?: (AvatarStore.titleFor(profile.level) + " · level")
            ThorButton(label, icon = if (profile.titleBadge == id) Icons.Default.Check else null, primary = profile.titleBadge == id) { AvatarStore.setTitle(id) }
        }
    }
    if (earned.size == 1) ThorText(stringResource(R.string.thor_studio_titles_hint), 14.sp, Thor.Muted, lines = 2, modifier = Modifier.padding(top = 8.dp))
}
