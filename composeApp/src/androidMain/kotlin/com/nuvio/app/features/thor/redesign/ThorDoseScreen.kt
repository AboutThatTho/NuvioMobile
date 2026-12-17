package com.nuvio.app.features.thor.redesign

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.nuvio.dailydose.DailyPicks
import com.nuvio.dailydose.DosePick
import com.nuvio.dailydose.Found
import com.nuvio.dailydose.RowRecipe
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Gold = Thor.DoseAccent

/**
 * Your Daily Dose as a daily film page: tonight's pick large on the left, a change of pace and one from the vault
 * on the right, each with the reason it's here; feedback and Shuffle for the selected pick; then the day's rows.
 */
@Composable
fun DoseScreen(onOpen: (type: String, id: String, title: String) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { DoseData.init(context) }
    val scope = rememberCoroutineScope()
    val memory = rememberFocusMemory("dose")
    var version by rememberSaveable { mutableIntStateOf(0) }
    var keyPanel by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var hidden by remember { mutableStateOf(setOf<String>()) }
    val profile = com.nuvio.app.features.profiles.ProfileRepository.activeProfileId

    val rows by produceState<List<DoseRow>?>(null, version, profile) {
        value = null
        value = runCatching { DoseData.today() }.getOrDefault(emptyList())
    }
    val picks = remember(rows) { rows?.let { r -> DailyPicks.choose(r.map { it.recipe to it.items }, DoseData.lastTaste, LocalDate.now().year) }.orEmpty() }
    var targetKey by rememberSaveable { mutableStateOf<String?>(null) }
    // What feedback acts on: the selected pick, or the row of the last title you moved onto.
    var targetRecipe by remember { mutableStateOf<RowRecipe?>(null) }
    val target = picks.firstOrNull { it.key == targetKey } ?: picks.firstOrNull()
    val feedbackRecipe = targetRecipe ?: target?.recipe

    fun open(f: Found) {
        note = "Opening %1\$s…".format(f.title)
        scope.launch {
            val found = DoseData.imdbFor(f)
            if (found != null) {
                note = null
                onOpen(found.second, found.first, f.title)
            } else note = "Couldn't find \"%1\$s\" in Nuvio's catalog. Try Search.".format(f.title)
        }
    }

    val today = remember { LocalDate.now() }
    val dateLine = remember(today) {
        today.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())).uppercase() + "   /   " +
            today.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())).uppercase()
    }

    Box(Modifier.fillMaxSize().background(Thor.Ink)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            item(key = "header") {
                ThorHeader("Daily Dose", subtitle = dateLine)
                Spacer(Modifier.height(14.dp))
            }
            item(key = "spread") {
                val r = rows
                Box(Modifier.padding(horizontal = Thor.PageX)) {
                    when {
                        r == null -> Spread(null, memory, {}, {}, { _, _ -> }, {})
                        picks.isEmpty() -> NoticeCard(troubleNotice { version++ })
                        else -> Spread(picks, memory, onTarget = { targetKey = it.key; targetRecipe = null }, onOpen = { open(it.found) }, onSaved = { saved, title ->
                            note = (if (saved) "\"%1\$s\" is in your Library." else "\"%1\$s\" is out of your Library.").format(title)
                        }, onError = { note = it })
                    }
                }
            }
            item(key = "actions") {
                Column(Modifier.padding(horizontal = Thor.PageX).padding(top = 14.dp)) {
                    Rule()
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                        FeedbackButton(
                            "More like this",
                            feedbackRecipe?.title,
                            Icons.Default.LibraryAdd,
                            memory.track("act:more"),
                            enabled = feedbackRecipe != null,
                        ) {
                            feedbackRecipe?.let { rec -> DoseData.moreLikeThis(rec); note = "More like \"%1\$s\" from tomorrow.".format(rec.title) }
                        }
                        Divider()
                        FeedbackButton("Not for me", feedbackRecipe?.title, Icons.Default.ThumbDown, memory.track("act:less"), enabled = feedbackRecipe != null) {
                            feedbackRecipe?.let { rec ->
                                DoseData.notForMe(rec)
                                hidden = hidden + rec.id
                                note = "\"%1\$s\" won't come back for a month.".format(rec.title)
                            }
                        }
                        Divider()
                        FeedbackButton("Shuffle today", null, Icons.Default.Shuffle, memory.track("act:shuffle")) {
                            DoseData.reroll()
                            targetKey = null
                            targetRecipe = null
                            version++
                        }
                    }
                    note?.let { ThorText(it, 14.sp, Thor.Paper, lines = 2, modifier = Modifier.padding(bottom = 6.dp)) }
                    TroubleLine()
                }
            }
            rows.orEmpty().filter { it.recipe.id !in hidden }.forEach { row ->
                item(key = "row:${row.recipe.id}") {
                    DoseRowView(row, memory, onFocus = { targetRecipe = row.recipe }, onOpen = ::open)
                }
            }
            item(key = "ai") {
                Row(Modifier.padding(horizontal = Thor.PageX, vertical = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    ThorButton(
                        stringResource(if (DoseData.aiKey != null) "AI rows: on" else "Add AI rows"),
                        icon = Icons.Default.AutoAwesome,
                        modifier = memory.track("ai"),
                    ) { keyPanel = true }
                    Spacer(Modifier.width(14.dp))
                    ThorText(DoseData.aiProblem ?: "Optional: a free Gemini key adds a few rows each day invented from a short summary of your taste.", 14.sp, if (DoseData.aiProblem != null) Thor.Paper else Thor.Muted, lines = 2)
                }
            }
        }
        AnimatedVisibility(keyPanel, enter = fadeIn(), exit = fadeOut()) { KeyPanel { keyPanel = false; version++ } }
    }
    RestoreFocus(memory, fallback = "pick:details", ready = rows != null && !keyPanel)
}

@Composable
private fun troubleNotice(retry: () -> Unit): Notice = when (DoseData.trouble) {
    DoseData.Trouble.NoKey -> Notice(DoseData.problem?.takeIf { DoseData.keyRefused } ?: "This build has no TMDB key, so Daily Dose has nothing to fill its rows with. Add TMDB_API_KEY to the GitHub repository's Actions secrets and update the app.")
    DoseData.Trouble.Offline -> Notice("Can't reach TMDB right now, and there's no earlier day saved to show.", "Retry", retry, retry = true)
    else -> Notice("No rows came through today.", "Shuffle today", { DoseData.reroll(); retry() })
}

/** Separate lines for separate troubles: configuration, connection, a new profile, and the optional AI. */
@Composable
private fun TroubleLine() {
    val text = when {
        DoseData.stale && DoseData.trouble == DoseData.Trouble.Offline -> "Can't reach TMDB: these are your last picks."
        DoseData.stale && DoseData.trouble == DoseData.Trouble.NoKey -> "No TMDB key in this build: these are the last picks it made."
        DoseData.trouble == DoseData.Trouble.NoHistory -> "Watch a few things on this profile and these picks get personal."
        else -> null
    }
    text?.let { ThorText(it, 13.sp, Thor.Muted, lines = 2, modifier = Modifier.padding(bottom = 4.dp)) }
}

// ------------------------------------------------------------------------------------------------ the spread

@Composable
private fun Spread(
    picks: List<DosePick>?,
    memory: FocusMemory,
    onTarget: (DosePick) -> Unit,
    onOpen: (DosePick) -> Unit,
    onSaved: (Boolean, String) -> Unit,
    onError: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(346.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val lead = picks?.firstOrNull()
        Box(Modifier.weight(0.62f).fillMaxHeight().clip(Thor.Soft).background(Thor.Card)) {
            if (lead == null) {
                ThorText("Picking tonight's film…", 20.sp, Thor.Muted, FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterStart).padding(26.dp))
            } else LeadPick(lead, memory, onTarget, onOpen, onSaved, onError)
        }
        Column(Modifier.weight(0.38f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val alternates = picks?.drop(1).orEmpty()
            if (picks == null) repeat(2) { Box(Modifier.weight(1f).fillMaxWidth().clip(Thor.Soft).background(Thor.Card)) }
            alternates.forEachIndexed { i, p ->
                key(p.key) { AlternatePick(p, i + 2, memory, Modifier.weight(1f), onTarget, onOpen) }
            }
            // One pick only: keep the right side honest rather than repeating a title.
            if (picks != null && alternates.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().clip(Thor.Soft).background(Thor.Card), contentAlignment = Alignment.Center) {
                ThorText("Only one pick came through today. Shuffle for a different set.", 15.sp, Thor.Muted, lines = 3, modifier = Modifier.padding(18.dp))
            }
        }
    }
}

private fun slotLabel(slot: DosePick.Slot): String = when (slot) {
    DosePick.Slot.Tonight -> "Tonight's pick"
    DosePick.Slot.ChangeOfPace -> "A change of pace"
    DosePick.Slot.FromTheVault -> "From the vault"
}

@Composable
private fun LeadPick(p: DosePick, memory: FocusMemory, onTarget: (DosePick) -> Unit, onOpen: (DosePick) -> Unit, onSaved: (Boolean, String) -> Unit, onError: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val detail by produceState<DoseDetail?>(null, p.key) { value = runCatching { DoseData.detail(p.found) }.getOrNull() }
    val ids by produceState<Pair<String, String>?>(null, p.key) { value = runCatching { DoseData.imdbFor(p.found) }.getOrNull() }
    val savedFlow = remember(ids) { ids?.let { (id, type) -> DoseData.savedFlow(id, type) } ?: kotlinx.coroutines.flow.flowOf(false) }
    val saved by savedFlow.collectAsState(false)
    val failedSave = "Couldn't change your Library just now."
    Box(Modifier.fillMaxSize()) {
        Crossfade(p.found.backdrop ?: p.found.poster, animationSpec = tween(400), label = "leadArt") { url ->
            Box(Modifier.fillMaxSize()) { ThorArt(url, Modifier.matchParentSize(), bias = 0.65f) }
        }
        HeroScrim(left = 0.92f, mid = 0.55f, bottom = 0.95f)
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 24.dp, vertical = 20.dp).widthIn(max = 470.dp)) {
            ThorText("01   /   " + stringResource(slotLabel(p.slot)).uppercase(), 13.sp, Gold, FontWeight.Bold, tracking = 2.2.sp)
            Spacer(Modifier.height(6.dp))
            Text(p.found.title, color = Color.White, fontSize = 54.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, lineHeight = 56.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            ThorText(
                listOfNotNull(
                    p.found.year?.toString(),
                    detail?.genreNames?.firstOrNull(),
                    detail?.runtime?.let { m -> if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m" },
                    if (p.found.type == "tv") "Series" else null,
                ).joinToString("   ·   "),
                16.sp, Color.White, FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            Reason(p.reason, 18)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ThorButton("View details", primary = true, modifier = memory.track("pick:details"), onFocus = { onTarget(p) }) { onOpen(p) }
                ThorButton(
                    stringResource(if (saved) "Saved" else "Save"),
                    icon = if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    state = stringResource(if (saved) "In your Library" else "Not in your Library"),
                    enabled = ids != null,
                    modifier = memory.track("pick:save"),
                    onFocus = { onTarget(p) },
                ) {
                    val (id, type) = ids ?: return@ThorButton
                    scope.launch {
                        runCatching { DoseData.toggleSave(p.found, id, type) }
                            .onSuccess { onSaved(!saved, p.found.title) }
                            .onFailure { onError(failedSave) }
                    }
                }
            }
        }
    }
}

/** The reason, in serif, with a watched title set in italics ("Because you watched *Goodfellas*"). */
@Composable
private fun Reason(reason: String, size: Int) {
    val prefix = "Because you watched "
    val text = buildAnnotatedString {
        if (reason.startsWith(prefix)) {
            append(prefix)
            withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(reason.removePrefix(prefix)) }
        } else append(reason)
    }
    Text(text, color = Color.White.copy(alpha = 0.92f), fontSize = size.sp, fontFamily = FontFamily.Serif, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlternatePick(p: DosePick, number: Int, memory: FocusMemory, modifier: Modifier, onTarget: (DosePick) -> Unit, onOpen: (DosePick) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxWidth()
            .then(memory.track("pick:${p.key}"))
            .clip(Thor.Soft)
            .background(Thor.Card)
            .border(if (focused) 3.dp else 0.dp, if (focused) Thor.Paper else Color.Transparent, Thor.Soft)
            .onFocusChanged {
                if (focused != it.isFocused) {
                    focused = it.isFocused
                    if (it.isFocused) onTarget(p)
                }
            }
            .semantics { contentDescription = "${p.found.title}. ${p.reason}" }
            .combinedClickable { onOpen(p) },
    ) {
        ThorArt(p.found.backdrop ?: p.found.poster, Modifier.matchParentSize(), bias = 0.5f)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 1f to Thor.Ink.copy(alpha = 0.92f))))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp, vertical = 14.dp)) {
            ThorText("0$number   /   " + stringResource(slotLabel(p.slot)).uppercase(), 12.sp, Gold, FontWeight.Bold, tracking = 2.sp)
            Spacer(Modifier.height(4.dp))
            Text(p.found.title, color = Color.White, fontSize = 30.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (focused) Reason(p.reason, 14)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedbackButton(label: String, target: String?, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ThorButton(label, icon = icon, quiet = true, enabled = enabled, modifier = modifier, state = target, onClick = onClick)
        // The target is explicit: which row "More like this" and "Not for me" will change.
        ThorText(target?.let { "“${shortTarget(it)}”" } ?: " ", 12.sp, Thor.Dim, modifier = Modifier.widthIn(max = 300.dp))
    }
}

/** A row's name, short enough to sit under a button ("Because You Watched X" → "Films like X"). */
private fun shortTarget(title: String): String =
    if (title.startsWith("Because You Watched ")) "Films like " + title.removePrefix("Because You Watched ") else title

@Composable
private fun Divider() = Box(Modifier.width(1.dp).height(34.dp).background(Thor.Line))

// ------------------------------------------------------------------------------------------------ the rows

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DoseRowView(row: DoseRow, memory: FocusMemory, onFocus: () -> Unit, onOpen: (Found) -> Unit) {
    Column(Modifier.padding(top = 20.dp)) {
        Row(Modifier.padding(start = Thor.PageX, end = Thor.PageX, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            Text(row.recipe.title, color = Color.White, fontSize = 24.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, maxLines = 1)
            if (row.recipe.why.isNotBlank()) ThorText("   " + row.recipe.why, 14.sp, Thor.Muted)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = Thor.PageX), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(row.items, key = { it.type + it.tmdbId }) { f ->
                var focused by remember { mutableStateOf(false) }
                Column(Modifier.width(124.dp)) {
                    Box(
                        memory.track("row:${row.recipe.id}:${f.type}${f.tmdbId}")
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .clip(Thor.Cut)
                            .background(Thor.Card)
                            .border(if (focused) 3.dp else 0.dp, if (focused) Thor.Paper else Color.Transparent, Thor.Cut)
                            .onFocusChanged {
                                if (focused != it.isFocused) {
                                    focused = it.isFocused
                                    if (it.isFocused) onFocus()
                                }
                            }
                            .semantics { contentDescription = f.title }
                            .combinedClickable { onOpen(f) },
                    ) {
                        ThorText(f.title, 14.sp, Thor.Muted, FontWeight.Bold, lines = 4, modifier = Modifier.padding(10.dp))
                        ThorArt(f.poster, Modifier.matchParentSize())
                    }
                    Spacer(Modifier.height(6.dp))
                    ThorText(f.title, 14.sp, if (focused) Thor.Paper else Color.White, FontWeight.SemiBold)
                    ThorText(listOfNotNull(f.year?.toString(), (f.rating * 10).toInt().takeIf { it > 0 }?.let { "$it%" }).joinToString(" · "), 12.sp, Thor.Dim)
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ AI key

/** Optional AI rows: paste a free Gemini key. It stays on this Thor. */
@Composable
private fun KeyPanel(onClose: () -> Unit) {
    val qr: androidx.compose.ui.graphics.ImageBitmap? = null // the Thor has its own keyboard: no phone page needed
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Thor.Ink.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(Thor.Soft).background(Thor.Card).padding(28.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(520.dp)) {
                ThorText(stringResource(if (DoseData.aiKey != null) "AI rows are on" else "Add AI rows (optional)"), 24.sp, Color.White, FontWeight.Black)
                Spacer(Modifier.height(8.dp))
                ThorText("Your Daily Dose works without it. With a free Gemini key, a few rows each day are invented by AI from a short summary of your taste (never your full history). Get a key at aistudio.google.com/app/apikey and paste it below. It stays on this Thor.", 15.sp, Thor.Muted, lines = 7)
                Spacer(Modifier.height(14.dp))
                KeyField(
                    hint = "Paste the Gemini key here",
                    valid = { Regex("^[A-Za-z0-9._-]{20,200}$").matches(it) },
                    onSave = { DoseData.aiKey = it; onClose() },
                )
                Spacer(Modifier.height(12.dp))
                ThorButton("Close", quiet = true, onClick = onClose)
            }
            Spacer(Modifier.width(24.dp))
            qr?.let { Image(it, null, Modifier.size(170.dp).clip(Thor.Cut).background(Color.White).padding(6.dp)) }
        }
    }
}
