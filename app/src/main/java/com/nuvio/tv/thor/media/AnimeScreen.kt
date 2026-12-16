package com.nuvio.tv.thor.media

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.thor.live.Card
import com.nuvio.tv.thor.live.FocusBox
import com.nuvio.tv.thor.live.Gold
import com.nuvio.tv.thor.live.Ink
import com.nuvio.tv.thor.live.Muted
import com.nuvio.tv.thor.live.Tabs
import com.nuvio.tv.thor.live.clockText
import com.nuvio.tv.thor.live.rememberNow
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val DubBlue = Color(0xFF4DA3FF)
private val SubPink = Color(0xFFFF6FAE)

/** Anime: what's out today (English dub or Japanese/sub), plus trending, this season, popular, top and movies. */
@Composable
fun AnimeScreen(nav: NavHostController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { AnimeData.init(context) }
    val tabs = listOf("Airing") + AnimeData.Shelf.entries.map { it.label }
    var tab by remember { mutableStateOf(0) }
    var dub by remember { mutableStateOf(true) }
    val days = remember { (0 until 7).map { LocalDate.now().plusDays(it.toLong()) } }
    var day by remember { mutableStateOf(days.first()) }
    var airing by remember { mutableStateOf<List<AiringEpisode>?>(null) }
    var shelf by remember { mutableStateOf<List<Anime>?>(null) }
    var opening by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val now = rememberNow(60_000L)

    LaunchedEffect(tab, dub, day) {
        if (tab == 0) {
            airing = null
            airing = AnimeData.airing(day, dub)
        } else {
            shelf = null
            shelf = runCatching { AnimeData.shelf(AnimeData.Shelf.entries[tab - 1]) }.getOrDefault(emptyList())
        }
    }

    fun open(a: Anime) {
        opening = "Finding ${a.title}…"
        scope.launch {
            val found = AnimeData.imdbIdFor(a)
            if (found != null) {
                opening = null
                nav.navigate(Screen.Detail.createRoute(found.first, found.second))
            } else {
                opening = "Couldn't find \"${a.title}\" in Nuvio's catalog. Try Search."
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF231530), Ink))).padding(start = 32.dp, top = 24.dp, end = 32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Anime", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text(opening ?: "What's out today in English dub or Japanese, and what everyone's watching.", color = if (opening != null) Gold else Muted, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Tabs(tabs, tab) { tab = it }
        Spacer(Modifier.height(12.dp))
        if (tab == 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tabs(listOf("English dub", "Japanese / sub"), if (dub) 0 else 1) { dub = it == 0 }
                Spacer(Modifier.width(24.dp))
                Tabs(days.mapIndexed { i, d -> if (i == 0) "Today" else if (i == 1) "Tomorrow" else d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }, days.indexOf(day)) { day = days[it] }
            }
            Spacer(Modifier.height(12.dp))
            val list = airing
            when {
                list == null -> Text("Loading the schedule…", color = Muted, fontSize = 15.sp)
                list.isEmpty() && dub && AnimeData.dubProblem != null -> DubHelp()
                list.isEmpty() -> Text(if (dub) "No English dub episodes on this day." else "No episodes on this day.", color = Muted, fontSize = 15.sp)
                else -> LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list, key = { it.anime.title + it.episode + it.atMs }) { e -> AiringCard(e, now) { open(e.anime) } }
                }
            }
        } else {
            val list = shelf
            when {
                list == null -> Text("Loading…", color = Muted, fontSize = 15.sp)
                list.isEmpty() -> Text("Couldn't load this list right now.", color = Muted, fontSize = 15.sp)
                else -> LazyVerticalGrid(GridCells.Fixed(6), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(list, key = { it.romaji + it.year }) { a -> PosterCard(a, now) { open(a) } }
                }
            }
        }
    }
}

@Composable
private fun AiringCard(e: AiringEpisode, now: Long, onClick: () -> Unit) {
    val out = e.atMs <= now
    FocusBox(onClick = onClick) { f ->
        Row(Modifier.background(if (f) Color.Transparent else Card).padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(78.dp).aspectRatio(0.7f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF2A2236))) {
                e.anime.poster?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (label, color) = when (e.kind) { "dub" -> "DUB" to DubBlue; "sub" -> "SUB" to SubPink; else -> "JPN" to Gold }
                    Text(label, color = Ink, fontSize = 10.sp, fontWeight = FontWeight.Black, modifier = Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 6.dp, vertical = 1.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(clockText(e.atMs), color = if (out) Muted else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    if (out) Text("  · Out now", color = Gold, fontSize = 12.sp)
                }
                Text(e.anime.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull("Episode ${e.episode}" + (e.anime.episodes?.let { " of $it" } ?: ""), e.streams.take(2).joinToString(", ").ifBlank { null }).joinToString(" · "),
                    color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                e.delayed?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 11.sp, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun PosterCard(a: Anime, now: Long, onClick: () -> Unit) {
    FocusBox(onClick = onClick) { f ->
        Column(Modifier.padding(6.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(0.7f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF2A2236))) {
                a.poster?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                a.score?.let { Text("★ ${it / 10.0}", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(50)).background(Gold).padding(horizontal = 6.dp, vertical = 2.dp)) }
            }
            Spacer(Modifier.height(6.dp))
            Text(a.title, color = if (f) Color.White else Color.White.copy(alpha = 0.9f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val next = a.nextAt?.let { at ->
                val hours = ((at - now) / 3_600_000L).coerceAtLeast(0)
                "Ep ${a.nextEpisode} in " + if (hours >= 24) "${hours / 24}d" else "${hours}h"
            }
            Text(
                next ?: listOfNotNull(a.format?.replace('_', ' ')?.lowercase()?.replaceFirstChar(Char::uppercase), a.episodes?.let { "$it eps" }, a.year?.toString()).joinToString(" · "),
                color = Muted, fontSize = 11.sp, maxLines = 1,
            )
        }
    }
}

/** The dub schedule needs AnimeSchedule.net; if it refuses, a free token (pasted from a phone) fixes it. */
@Composable
private fun DubHelp() {
    val url = remember { com.nuvio.tv.thor.chat.PhoneChatServer.url()?.replace("/?k=", "/anime?k=") }
    val qr = remember(url) { url?.let { runCatching { com.nuvio.tv.core.qr.QrCodeGenerator.generate(it, 300, 1).asImageBitmap() }.getOrNull() } }
    Row(Modifier.clip(RoundedCornerShape(18.dp)).background(Card).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(520.dp)) {
            Text("The English dub schedule didn't load", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "It comes from AnimeSchedule.net. If they're asking for a key: make a free account there, open Settings → API, " +
                    "create an app, and paste its token on your phone (scan the code). The Japanese / sub schedule works without it.",
                color = Muted, fontSize = 14.sp,
            )
        }
        Spacer(Modifier.width(20.dp))
        qr?.let { Image(it, null, Modifier.size(150.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(6.dp)) }
    }
}
