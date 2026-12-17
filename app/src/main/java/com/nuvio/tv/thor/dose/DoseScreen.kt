package com.nuvio.tv.thor.dose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.dailydose.Found
import com.nuvio.tv.thor.live.Card
import com.nuvio.tv.thor.live.FocusBox
import com.nuvio.tv.thor.live.Gold
import com.nuvio.tv.thor.live.Ink
import com.nuvio.tv.thor.live.Muted
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Green = Color(0xFF3DDC84)

/** Your Daily Dose: new rows to discover every day, picked from what you watch. */
@Composable
fun DoseScreen(nav: NavHostController) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { DoseData.init(context) }
    var rows by remember { mutableStateOf<List<DoseRow>?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf<String?>(null) }
    var keyPanel by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())) }

    LaunchedEffect(version) {
        rows = null
        rows = runCatching { DoseData.today() }.getOrDefault(emptyList())
    }

    fun open(f: Found) {
        note = "Opening ${f.title}…"
        scope.launch {
            val found = DoseData.imdbFor(f)
            if (found != null) {
                note = null
                nav.navigate(Screen.Detail.createRoute(found.first, found.second))
            } else {
                note = "Couldn't find \"${f.title}\" in Nuvio's catalog. Try Search."
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF14202A), Ink)))) {
        LazyColumn(contentPadding = PaddingValues(start = 32.dp, top = 24.dp, end = 32.dp, bottom = 80.dp)) {
            item(key = "header") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 20.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Your Daily Dose", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        Text(
                            note ?: DoseData.aiProblem?.let { "$today · $it" } ?: "$today · picked from what you watch · new rows at midnight",
                            color = if (note != null) Gold else Muted,
                            fontSize = 14.sp,
                        )
                    }
                    Pill("Shuffle today") {
                        DoseData.reroll()
                        version++
                    }
                    Spacer(Modifier.width(10.dp))
                    Pill(if (DoseData.aiKey != null) "AI rows: on" else "Add AI rows") { keyPanel = true }
                }
            }
            val list = rows
            when {
                list == null -> item(key = "loading") { Text("Picking today's rows…", color = Muted, fontSize = 16.sp) }
                list.isEmpty() -> item(key = "empty") { Text("Couldn't load today's rows. Check the TV's connection and try Shuffle today.", color = Muted, fontSize = 16.sp) }
                else -> items(list, key = { it.recipe.id }) { row ->
                    DoseRowView(
                        row = row,
                        onOpen = ::open,
                        onMore = {
                            DoseData.moreLikeThis(row.recipe)
                            note = "More like \"${row.recipe.title}\" from tomorrow"
                        },
                        onLess = {
                            DoseData.notForMe(row.recipe)
                            note = "\"${row.recipe.title}\" won't come back for a month"
                            rows = rows?.filterNot { it.recipe.id == row.recipe.id }
                        },
                    )
                }
            }
        }
        AnimatedVisibility(visible = keyPanel, enter = fadeIn(), exit = fadeOut()) {
            KeyPanel(onClose = { keyPanel = false; version++ })
        }
    }
}

@Composable
private fun Pill(label: String, onClick: () -> Unit) {
    FocusBox(shape = RoundedCornerShape(50), selected = true, onClick = onClick) { focused ->
        Text(label, color = if (focused) Gold else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
    }
}

/** One row: its name and reason, the titles (the focused one opens out to its backdrop), and its details. */
@Composable
private fun DoseRowView(row: DoseRow, onOpen: (Found) -> Unit, onMore: () -> Unit, onLess: () -> Unit) {
    var current by remember(row.recipe.id) { mutableStateOf<Found?>(null) }
    var active by remember { mutableStateOf(false) }
    Column(Modifier.padding(bottom = 26.dp).onFocusChanged { active = it.hasFocus }) {
        Text(row.recipe.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (row.recipe.why.isNotBlank()) Text(row.recipe.why, color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            items(row.items, key = { it.type + it.tmdbId }) { f ->
                DoseCard(f, onFocus = { current = f }, onClick = { onOpen(f) })
            }
            item(key = "feedback") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(start = 6.dp)) {
                    Pill("More like this", onMore)
                    Pill("Not for me", onLess)
                }
            }
        }
        val shown = current
        if (active && shown != null) InfoLine(shown)
    }
}

/** A title: a poster, opening out to its backdrop and logo while focused. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DoseCard(f: Found, onFocus: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val width by animateDpAsState(
        if (focused && f.backdrop != null) 400.dp else 150.dp,
        spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "card",
    )
    val shape = RoundedCornerShape(12.dp)
    val detail by produceState<DoseDetail?>(null, f, focused) { if (focused) value = DoseData.detail(f) }
    Box(
        Modifier
            .width(width)
            .height(225.dp)
            .clip(shape)
            .background(Card)
            .border(3.dp, if (focused) Color.White else Color.Transparent, shape)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .combinedClickable(onClick = onClick),
    ) {
        AsyncImage(
            model = if (focused && f.backdrop != null) f.backdrop else f.poster,
            contentDescription = f.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (focused && f.backdrop != null) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)), startY = 120f)))
            Box(Modifier.align(Alignment.BottomStart).padding(14.dp).fillMaxWidth(0.62f).height(64.dp), contentAlignment = Alignment.BottomStart) {
                val logo = detail?.logo
                if (logo != null) {
                    AsyncImage(model = logo, contentDescription = f.title, contentScale = ContentScale.Fit, alignment = Alignment.BottomStart, modifier = Modifier.fillMaxSize())
                } else {
                    Text(f.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Under the row: rating, year, genre, running time and what it's about. */
@Composable
private fun InfoLine(f: Found) {
    val detail by produceState<DoseDetail?>(null, f) { value = DoseData.detail(f) }
    Column(Modifier.padding(top = 12.dp).widthIn(max = 900.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val pct = (f.rating * 10).toInt()
            if (pct > 0) {
                val tint = when { pct >= 70 -> Green; pct >= 55 -> Gold; else -> Muted }
                Icon(Icons.Default.ThumbUp, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("$pct%", color = tint, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(16.dp))
            }
            val parts = listOfNotNull(
                f.year?.toString(),
                detail?.genreNames?.firstOrNull(),
                detail?.runtime?.let { m -> if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m" },
                if (f.type == "tv") "Series" else null,
            )
            Text(parts.joinToString("   "), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        if (f.overview.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(f.overview, color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Optional AI rows: paste a free Gemini key on your phone. */
@Composable
private fun KeyPanel(onClose: () -> Unit) {
    val url = remember { com.nuvio.tv.thor.chat.PhoneChatServer.url()?.replace("/?k=", "/dose?k=") }
    val qr = remember(url) { url?.let { runCatching { com.nuvio.tv.core.qr.QrCodeGenerator.generate(it, 300, 1).asImageBitmap() }.getOrNull() } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(RoundedCornerShape(22.dp)).background(Card).padding(28.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(520.dp)) {
                Text(if (DoseData.aiKey != null) "AI rows are on" else "Add AI rows (optional)", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Your Daily Dose works without it. With a free Gemini key, a few rows each day are invented by AI from a short " +
                        "summary of your taste (never your full history). Get a key at aistudio.google.com/app/apikey, then scan " +
                        "this code with your phone and paste it there. You can remove it the same way.",
                    color = Muted, fontSize = 15.sp,
                )
                Spacer(Modifier.height(18.dp))
                Pill("Done", onClose)
            }
            Spacer(Modifier.width(24.dp))
            qr?.let { Image(it, null, Modifier.size(170.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(6.dp)) }
        }
    }
}
