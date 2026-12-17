package com.nuvio.tv.thor.media

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.tv.material3.Text
import com.nuvio.tv.thor.live.clockText
import com.nuvio.tv.thor.live.rememberNow
import com.nuvio.tv.thor.ui.Badge
import com.nuvio.tv.thor.ui.Blurb
import com.nuvio.tv.thor.ui.HeroTitle
import com.nuvio.tv.thor.ui.Look
import com.nuvio.tv.thor.ui.MetaLine
import com.nuvio.tv.thor.ui.Pill
import com.nuvio.tv.thor.ui.PosterTile
import com.nuvio.tv.thor.ui.Showcase
import com.nuvio.tv.thor.ui.shelf
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private val DubBlue = Color(0xFF4DA3FF)
private val SubPink = Color(0xFFFF6FAE)
private val AnimeViolet = Color(0xFF8B5CF6)

/** What the hero is showing: a show, and the episode if it came from the schedule. */
private data class Focus(val anime: Anime, val episode: AiringEpisode? = null)

/**
 * Anime: rows of shows you can open and watch: new episodes today in English dub and in Japanese, what's coming
 * this week, trending, this season, top rated and movies. The focused show fills the top with its banner and story.
 */
@Composable
fun AnimeScreen(nav: NavHostController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { AnimeData.init(context) }
    val now = rememberNow(60_000L)
    val scope = rememberCoroutineScope()
    var dubToday by remember { mutableStateOf<List<AiringEpisode>?>(null) }
    var subToday by remember { mutableStateOf<List<AiringEpisode>?>(null) }
    var coming by remember { mutableStateOf<List<AiringEpisode>>(emptyList()) }
    val shelves = remember { mutableStateMapOf<AnimeData.Shelf, List<Anime>>() }
    var focus by remember { mutableStateOf<Focus?>(null) }
    var shown by remember { mutableStateOf<Anime?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var help by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        coroutineScope {
            launch { dubToday = runCatching { AnimeData.airing(LocalDate.now(), dub = true) }.getOrDefault(emptyList()) }
            launch { subToday = runCatching { AnimeData.airing(LocalDate.now(), dub = false) }.getOrDefault(emptyList()) }
            launch { coming = runCatching { AnimeData.comingUp() }.getOrDefault(emptyList()) }
            AnimeData.Shelf.entries.map { s -> async { s to runCatching { AnimeData.shelf(s) }.getOrDefault(emptyList()) } }
                .awaitAll().forEach { (s, list) -> shelves[s] = list }
        }
    }
    // Something in the hero from the start: the first new dub, else the top trending show.
    LaunchedEffect(dubToday, shelves[AnimeData.Shelf.Trending]) {
        if (focus == null) {
            val first = dubToday?.firstOrNull()
            focus = if (first != null) Focus(first.anime, first) else shelves[AnimeData.Shelf.Trending]?.firstOrNull()?.let { Focus(it) }
        }
    }
    // The schedule only knows a title and poster: fetch the banner and story for the focused show.
    LaunchedEffect(focus) {
        val f = focus ?: return@LaunchedEffect
        shown = f.anime
        delay(250)
        shown = runCatching { AnimeData.enrich(f.anime) }.getOrDefault(f.anime)
    }

    fun open(a: Anime) {
        note = "Opening ${a.title}…"
        scope.launch {
            val found = AnimeData.imdbIdFor(a)
            if (found != null) {
                note = null
                nav.navigate(Screen.Detail.createRoute(found.first, found.second))
            } else {
                note = "Couldn't find \"${a.title}\" in Nuvio's catalog. Try Search."
            }
        }
    }

    val hero = shown
    val heroEpisode = focus?.episode
    Box(Modifier.fillMaxSize()) {
        Showcase(
            backdrop = hero?.banner ?: hero?.poster,
            tint = Look.parse(hero?.color) ?: AnimeViolet,
            header = {
                Text("Anime", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.width(14.dp))
                Text(note ?: "New episodes in English dub and Japanese, every day", color = if (note != null) Look.Gold else Look.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                if (AnimeData.dubProblem != null) Pill("Fix the dub schedule") { help = true }
            },
            hero = {
                if (hero == null) {
                    HeroTitle("Anime")
                    Blurb("Loading today's episodes…")
                } else {
                    AnimeHero(hero, heroEpisode, now)
                }
            },
        ) {
            episodeShelf(
                "dub", "New today · English dub", dubToday, now,
                empty = if (AnimeData.dubProblem != null) "The dub schedule didn't load. Use \"Fix the dub schedule\" above." else "No new dub episodes today.",
                onFocus = { focus = it }, onOpen = ::open,
            )
            episodeShelf("sub", "New today · Japanese with subtitles", subToday, now, empty = "No new episodes today.", onFocus = { focus = it }, onOpen = ::open)
            if (coming.isNotEmpty()) episodeShelf("coming", "Coming this week · English dub", coming, now, empty = "", onFocus = { focus = it }, onOpen = ::open, showDay = true)
            for (s in AnimeData.Shelf.entries) {
                val list = shelves[s] ?: continue
                if (list.isEmpty()) continue
                shelf("shelf-${s.name}", shelfTitle(s)) {
                    items(list, key = { it.romaji + it.year }) { a ->
                        PosterTile(
                            image = a.poster, title = a.title,
                            caption = a.nextAt?.let { at -> "Ep ${a.nextEpisode} " + inText(at, now) }
                                ?: listOfNotNull(a.year?.toString(), a.genres.firstOrNull()).joinToString(" · "),
                            glow = Look.parse(a.color) ?: AnimeViolet,
                            badge = { a.score?.let { Badge("$it%", Look.Gold, Modifier.align(Alignment.TopEnd).padding(6.dp)) } },
                            onFocus = { focus = Focus(a) },
                            onClick = { open(a) },
                        )
                    }
                }
            }
        }
        AnimatedVisibility(visible = help, enter = fadeIn(), exit = fadeOut()) { DubHelp { help = false } }
    }
}

@Composable
private fun AnimeHero(hero: Anime, focusEpisode: AiringEpisode?, now: Long) {
    val ep = focusEpisode?.takeIf { it.anime.title == hero.title || it.anime.romaji == hero.romaji }
    if (ep != null) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            val (label, color) = kindBadge(ep.kind)
            Badge(label, color)
            Spacer(Modifier.width(10.dp))
            Text(whenText(ep, now), color = if (ep.atMs <= now) Look.Gold else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
    HeroTitle(hero.title)
    MetaLine(
        parts = listOfNotNull(
            if (ep != null) "Episode ${ep.episode}" + (hero.episodes?.let { n -> " of $n" } ?: "")
            else hero.episodes?.takeIf { !hero.isMovie }?.let { "$it episodes" },
            hero.year?.toString(),
            hero.genres.take(2).joinToString(", ").ifBlank { null },
            hero.studio,
            ep?.streams?.take(2)?.joinToString(", ")?.ifBlank { null },
        ),
        lead = hero.score?.let { "$it% liked" },
        leadColor = if ((hero.score ?: 0) >= 75) Color(0xFF3DDC84) else Look.Gold,
    )
    Blurb(hero.description)
    ep?.delayed?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
    Text("Press OK to open and watch", color = Look.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
}

private fun LazyListScope.episodeShelf(
    key: String, title: String, list: List<AiringEpisode>?, now: Long, empty: String,
    onFocus: (Focus) -> Unit, onOpen: (Anime) -> Unit, showDay: Boolean = false,
) {
    when {
        list == null -> shelf(key, title, "Loading…") {}
        list.isEmpty() -> if (empty.isNotBlank()) shelf(key, title, empty) {}
        else -> shelf(key, title, "${list.size} episodes") {
            items(list, key = { it.anime.title + it.episode + it.atMs }) { e ->
                val (label, color) = kindBadge(e.kind)
                val out = e.atMs <= now
                PosterTile(
                    image = e.anime.poster, title = e.anime.title,
                    caption = "Ep ${e.episode} · " + when {
                        showDay -> dayText(e.atMs) + " " + clockText(e.atMs)
                        out -> "Out now"
                        else -> clockText(e.atMs)
                    },
                    glow = color,
                    badge = {
                        Badge(label, color, Modifier.align(Alignment.TopStart).padding(6.dp))
                        if (!showDay && out) Badge("NEW", Color.White, Modifier.align(Alignment.BottomStart).padding(6.dp))
                    },
                    onFocus = { onFocus(Focus(e.anime, e)) },
                    onClick = { onOpen(e.anime) },
                )
            }
        }
    }
}

private fun kindBadge(kind: String): Pair<String, Color> = when (kind) {
    "dub" -> "DUB" to DubBlue
    "sub" -> "SUB" to SubPink
    else -> "JPN" to Look.Gold
}

private fun shelfTitle(s: AnimeData.Shelf) = when (s) {
    AnimeData.Shelf.Trending -> "Trending now"
    AnimeData.Shelf.Season -> "Popular this season"
    AnimeData.Shelf.Popular -> "Most popular of all time"
    AnimeData.Shelf.Top -> "Top rated"
    AnimeData.Shelf.Movies -> "Anime movies"
}

private fun dayText(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    return if (d == LocalDate.now().plusDays(1)) "Tomorrow" else d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
}

private fun whenText(e: AiringEpisode, now: Long): String = when {
    e.atMs <= now -> "Out now"
    Instant.ofEpochMilli(e.atMs).atZone(ZoneId.systemDefault()).toLocalDate() == LocalDate.now() -> "Today at ${clockText(e.atMs)}"
    else -> dayText(e.atMs) + " at " + clockText(e.atMs)
}

private fun inText(at: Long, now: Long): String {
    val hours = ((at - now) / 3_600_000L).coerceAtLeast(0)
    return "in " + if (hours >= 24) "${hours / 24}d" else "${hours}h"
}

/** The dub schedule needs AnimeSchedule.net; if it refuses, a free token (pasted from a phone) fixes it. */
@Composable
private fun DubHelp(onClose: () -> Unit) {
    val url = remember { com.nuvio.tv.thor.chat.PhoneChatServer.url()?.replace("/?k=", "/anime?k=") }
    val qr = remember(url) { url?.let { runCatching { com.nuvio.tv.core.qr.QrCodeGenerator.generate(it, 300, 1).asImageBitmap() }.getOrNull() } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(RoundedCornerShape(22.dp)).background(Look.Card).padding(28.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(520.dp)) {
                Text("The English dub schedule didn't load", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "It comes from AnimeSchedule.net. If they're asking for a key: make a free account there, open Settings → API, " +
                        "create an app, and paste its token on your phone (scan the code). The Japanese rows work without it.",
                    color = Look.Muted, fontSize = 15.sp,
                )
                Spacer(Modifier.height(18.dp))
                Pill("Done", onClick = onClose)
            }
            Spacer(Modifier.width(24.dp))
            qr?.let { Image(it, null, Modifier.size(170.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(6.dp)) }
        }
    }
}
