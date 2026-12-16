package com.nuvio.tv.thor.media

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.thor.live.Button
import com.nuvio.tv.thor.live.Card
import com.nuvio.tv.thor.live.FocusBox
import com.nuvio.tv.thor.live.Gold
import com.nuvio.tv.thor.live.Ink
import com.nuvio.tv.thor.live.Muted
import com.nuvio.tv.thor.live.Tabs
import kotlin.math.PI
import kotlin.math.sin

/** Radio: shelves of stations on the left, what's playing on the right with a moving light show. */
@Composable
fun RadioScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { RadioTv.init(context) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        RadioTv.onScreen.value = true
        onDispose { RadioTv.onScreen.value = false }
    }
    var shelf by remember { mutableStateOf(RadioShelf.Top) }
    var genre by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var stations by remember { mutableStateOf<List<Station>>(emptyList()) }
    var genres by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val favourites by RadioTv.favourites.collectAsState()
    val recent by RadioTv.recent.collectAsState()
    val now by RadioTv.now.collectAsState()

    LaunchedEffect(shelf, genre, submitted, favourites, recent) {
        if (shelf == RadioShelf.Genres && genre == null) {
            if (genres.isEmpty()) genres = RadioTv.genres()
            stations = emptyList()
            return@LaunchedEffect
        }
        loading = true
        error = null
        stations = runCatching { RadioTv.stations(shelf, genre, submitted) }.onFailure { error = "Couldn't reach the radio directory." }.getOrDefault(emptyList())
        loading = false
    }

    Row(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF151A2E), Ink))).padding(start = 32.dp, top = 24.dp, end = 32.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Text("Radio", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Thousands of live stations. Keep listening while you browse; it stops when a video starts.", color = Muted, fontSize = 14.sp)
            Spacer(Modifier.height(14.dp))
            Tabs(RadioShelf.entries.map { it.label }, shelf.ordinal) { i ->
                val next = RadioShelf.entries[i]
                if (next != shelf) { shelf = next; genre = null }
            }
            Spacer(Modifier.height(12.dp))
            if (shelf == RadioShelf.Search) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(420.dp).clip(RoundedCornerShape(50)).background(Card).padding(horizontal = 18.dp, vertical = 12.dp)) {
                        if (query.isEmpty()) Text("Station name", color = Muted, fontSize = 15.sp)
                        BasicTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Gold),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submitted = query }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Button("Search", primary = true) { submitted = query }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (shelf == RadioShelf.Genres && genre != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button("‹ Genres") { genre = null }
                    Spacer(Modifier.width(12.dp))
                    Text(genre!!.replaceFirstChar(Char::uppercase), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
            }
            when {
                shelf == RadioShelf.Genres && genre == null -> LazyVerticalGrid(GridCells.Fixed(4), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(genres) { (name, count) ->
                        FocusBox(onClick = { genre = name }) { f ->
                            Column(Modifier.background(if (f) Color.Transparent else Card).padding(14.dp).fillMaxWidth()) {
                                Text(name.replaceFirstChar(Char::uppercase), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text("$count stations", color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
                loading -> Text("Tuning in…", color = Muted, fontSize = 15.sp)
                error != null -> Text(error!!, color = Muted, fontSize = 15.sp)
                stations.isEmpty() -> Text(
                    when (shelf) {
                        RadioShelf.Favourites -> "No favourites yet. Hold OK on a station to add it."
                        RadioShelf.Recent -> "Stations you play show up here."
                        RadioShelf.Search -> if (submitted.isBlank()) "Type a station name and press Search." else "Nothing found for \"$submitted\"."
                        else -> "No stations here right now."
                    },
                    color = Muted, fontSize = 15.sp,
                )
                else -> LazyVerticalGrid(GridCells.Fixed(4), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(stations, key = { it.id + it.url }) { s ->
                        StationTile(s, playing = now?.station?.id == s.id, favourite = favourites.any { it.id == s.id })
                    }
                }
            }
        }
        Spacer(Modifier.width(24.dp))
        NowPlaying(now, Modifier.width(380.dp).fillMaxHeight().padding(bottom = 24.dp))
    }
}

@Composable
private fun StationTile(s: Station, playing: Boolean, favourite: Boolean) {
    FocusBox(selected = playing, onLongClick = { RadioTv.toggleFavourite(s) }, onClick = { RadioTv.play(s) }) { f ->
        Column(Modifier.background(if (f || playing) Color.Transparent else Card).padding(10.dp).fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF232838)), contentAlignment = Alignment.Center) {
                Text(s.title.take(2).uppercase(), color = Color.White.copy(alpha = 0.35f), fontSize = 28.sp, fontWeight = FontWeight.Black)
                if (s.favicon.isNotBlank()) AsyncImage(model = s.favicon, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(12.dp))
                if (playing) Text("▶ ON AIR", color = Ink, fontSize = 10.sp, fontWeight = FontWeight.Black, modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(50)).background(Gold).padding(horizontal = 6.dp, vertical = 2.dp))
                if (favourite) Text("★", color = Gold, fontSize = 16.sp, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(s.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.subtitle.ifBlank { " " }, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NowPlaying(now: RadioNow?, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(Card).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (now == null) {
            Spacer(Modifier.weight(1f))
            Text("📻", fontSize = 48.sp)
            Text("Pick a station", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("It keeps playing while you look around Nuvio.", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            return@Column
        }
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            LightShow(active = now.playing, modifier = Modifier.fillMaxSize())
            Box(Modifier.size(150.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF232838)), contentAlignment = Alignment.Center) {
                Text(now.station.title.take(2).uppercase(), color = Color.White.copy(alpha = 0.4f), fontSize = 40.sp, fontWeight = FontWeight.Black)
                if (now.station.favicon.isNotBlank()) AsyncImage(model = now.station.favicon, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(14.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(now.station.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            now.error ?: now.song ?: if (now.buffering) "Tuning in…" else now.station.subtitle.ifBlank { "Live" },
            color = if (now.error != null) Color(0xFFFF8A80) else Gold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(if (now.playing) "Pause" else "Play", primary = true) { RadioTv.toggle() }
            Button(if (RadioTv.isFavourite(now.station)) "★ Saved" else "☆ Favourite") { RadioTv.toggleFavourite(now.station) }
            Button("Stop") { RadioTv.stop() }
        }
    }
}

/** Soft rings and bars that move while the station plays. */
@Composable
private fun LightShow(active: Boolean, modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "radio")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4_000, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val base = size.minDimension / 2
        val amp = if (active) 1f else 0.25f
        for (i in 0 until 4) {
            val p = (phase + i / 4f) % 1f
            drawCircle(Gold.copy(alpha = (1f - p) * 0.35f * amp), radius = base * (0.45f + p * 0.55f), center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 6f))
        }
        val bars = 28
        for (i in 0 until bars) {
            val a = 2 * PI * i / bars
            val h = (0.5f + 0.5f * sin(phase * 2 * PI * 3 + i * 0.7).toFloat()) * base * 0.18f * amp + 4f
            val r0 = base * 0.62f
            val start = Offset(c.x + (r0 * kotlin.math.cos(a)).toFloat(), c.y + (r0 * sin(a)).toFloat())
            val end = Offset(c.x + ((r0 + h) * kotlin.math.cos(a)).toFloat(), c.y + ((r0 + h) * sin(a)).toFloat())
            drawLine(Color(0xFF7FB2FF).copy(alpha = 0.7f), start, end, strokeWidth = 6f)
        }
    }
}

/** A small "on air" pill over the rest of the app while the radio plays. */
@Composable
fun RadioMiniPlayer() {
    val now by RadioTv.now.collectAsState()
    val onRadioScreen by RadioTv.onScreen.collectAsState()
    val n = now ?: return
    if (onRadioScreen) return
    Box(Modifier.fillMaxSize().padding(top = 20.dp, end = 28.dp), contentAlignment = Alignment.TopEnd) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xE6151824)).padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(if (n.playing) "📻 " else "⏸ ", fontSize = 14.sp)
            Text(n.station.title + (n.song?.let { " · $it" } ?: ""), color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(260.dp))
        }
    }
}
