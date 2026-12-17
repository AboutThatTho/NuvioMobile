package com.nuvio.tv.thor.media

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.thor.ui.Badge
import com.nuvio.tv.thor.ui.Blurb
import com.nuvio.tv.thor.ui.HeroTitle
import com.nuvio.tv.thor.ui.LogoArt
import com.nuvio.tv.thor.ui.Look
import com.nuvio.tv.thor.ui.MetaLine
import com.nuvio.tv.thor.ui.Pill
import com.nuvio.tv.thor.ui.ShelfRow
import com.nuvio.tv.thor.ui.Showcase
import com.nuvio.tv.thor.ui.Tile
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The Radio screen's rows: an id RadioTv.row understands, and the name shown. */
private val RadioRows = listOf(
    "local" to "Popular near you",
    "top" to "Most played worldwide",
    "hip hop" to "Hip-hop",
    "rnb" to "R&B and soul",
    "trending" to "Listeners' favourites",
    "jazz" to "Jazz",
    "pop" to "Pop hits",
    "oldies" to "Oldies and classic hits",
    "rock" to "Rock",
    "latin" to "Latin",
    "reggae" to "Reggae",
    "dance" to "Dance and electronic",
    "chillout" to "Chill and lounge",
    "gospel" to "Gospel",
    "country" to "Country",
    "classical" to "Classical",
    "news" to "News",
    "talk" to "Talk",
)

/**
 * Radio: the focused (or playing) station fills the top with a light show that moves to the music; rows of station
 * art underneath, by genre. It keeps playing while you browse the rest of the app, and stops when a video starts.
 */
@Composable
fun RadioScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { RadioTv.init(context) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        RadioTv.onScreen.value = true
        onDispose { RadioTv.onScreen.value = false }
    }
    val favourites by RadioTv.favourites.collectAsState()
    val recent by RadioTv.recent.collectAsState()
    val now by RadioTv.now.collectAsState()
    var focused by remember { mutableStateOf<Station?>(null) }
    var searching by remember { mutableStateOf(false) }
    var searchFor by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<Station>?>(null) }
    LaunchedEffect(searchFor) {
        val q = searchFor ?: return@LaunchedEffect
        results = null
        results = runCatching { RadioTv.find(q) }.getOrDefault(emptyList())
    }

    val hero = focused ?: now?.station
    val heroPlaying = hero != null && now?.station?.id == hero.id
    val tint = hero?.let { Look.colorFor(it.title) } ?: Color(0xFF3867D6)

    Box(Modifier.fillMaxSize()) {
        Showcase(
            backdrop = null,
            tint = tint,
            header = {
                Text("Radio", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.width(14.dp))
                Text("Live stations from everywhere. Keeps playing while you browse.", color = Look.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Pill("Search stations") { searching = true }
                now?.let { n ->
                    Spacer(Modifier.width(10.dp))
                    Pill(if (n.playing) "Pause" else "Play", on = true) { RadioTv.toggle() }
                    Spacer(Modifier.width(10.dp))
                    Pill("Stop") { RadioTv.stop() }
                }
            },
            hero = {
                if (hero == null) {
                    HeroTitle("Pick a station")
                    Blurb("Press OK on any station to listen. Hold OK to save it to your favourites.")
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                        when {
                            heroPlaying && now?.error != null -> Badge("OFF AIR", Color(0xFFFF8A80))
                            heroPlaying && now?.buffering == true -> Badge("TUNING IN", Look.Gold)
                            heroPlaying && now?.playing == true -> Badge("● ON AIR", Look.Live, textColor = Color.White)
                            heroPlaying -> Badge("PAUSED", Color.White)
                            else -> Badge("LIVE RADIO", Color.White.copy(alpha = 0.85f))
                        }
                        if (RadioTv.isFavourite(hero)) { Spacer(Modifier.width(8.dp)); Badge("★ SAVED", Look.Gold) }
                    }
                    HeroTitle(hero.title)
                    MetaLine(
                        parts = listOfNotNull(
                            hero.tags.take(3).joinToString(", ") { it.replaceFirstChar(Char::uppercase) }.ifBlank { null },
                            hero.country.ifBlank { null },
                            hero.bitrate.takeIf { it > 0 }?.let { "$it kbps" },
                        ),
                    )
                    val song = if (heroPlaying) now?.error ?: now?.song else null
                    if (song != null) {
                        Text("♪  $song", color = if (now?.error != null) Color(0xFFFF8A80) else Look.Gold, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp))
                    }
                    Text(
                        if (heroPlaying) "OK to pause · hold OK to save" else "OK to listen · hold OK to save",
                        color = Look.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp),
                    )
                }
            },
            heroSide = {
                Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
                    LightShow(active = heroPlaying && now?.playing == true, color = tint, modifier = Modifier.fillMaxSize())
                    Box(Modifier.size(118.dp).clip(RoundedCornerShape(26.dp))) { LogoArt(hero?.favicon, hero?.title ?: "Radio", padding = 10.dp) }
                }
            },
        ) {
            searchFor?.let { q ->
                item(key = "results") {
                    val list = results
                    StationRow("Results for \"$q\"", when { list == null -> "Searching…"; list.isEmpty() -> "Nothing found"; else -> null }, list.orEmpty(), now, favourites) { focused = it }
                }
            }
            if (favourites.isNotEmpty()) item(key = "fav") { StationRow("Your favourites", null, favourites, now, favourites) { focused = it } }
            if (recent.isNotEmpty()) item(key = "recent") { StationRow("Recently played", null, recent, now, favourites) { focused = it } }
            for ((id, title) in RadioRows) {
                item(key = "row-$id") {
                    var list by remember { mutableStateOf<List<Station>?>(null) }
                    LaunchedEffect(id) { list = runCatching { RadioTv.row(id) }.getOrDefault(emptyList()) }
                    val l = list
                    when {
                        l == null -> StationRow(title, "Tuning in…", emptyList(), now, favourites) {}
                        l.isNotEmpty() -> StationRow(title, if (id == "local") Locale.getDefault().displayCountry else null, l, now, favourites) { focused = it }
                    }
                }
            }
        }
        AnimatedVisibility(visible = searching, enter = fadeIn(), exit = fadeOut()) {
            SearchBox(onClose = { searching = false }) { q ->
                searching = false
                searchFor = q
            }
        }
    }
}

@Composable
private fun StationRow(title: String, note: String?, list: List<Station>, now: RadioNow?, favourites: List<Station>, onFocus: (Station) -> Unit) {
    ShelfRow(title, note) {
        items(list, key = { it.id + it.url }) { s ->
            StationTile(s, playing = now != null && now.station.id == s.id && now.playing, favourite = favourites.any { it.id == s.id }, onFocus = { onFocus(s) })
        }
    }
}

@Composable
private fun StationTile(s: Station, playing: Boolean, favourite: Boolean, onFocus: () -> Unit, size: Dp = 138.dp) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(size)) {
        Tile(
            size, size, glow = Look.colorFor(s.title), shape = RoundedCornerShape(18.dp),
            onFocus = onFocus, onFocusChange = { focused = it },
            onLongClick = { RadioTv.toggleFavourite(s) },
            onClick = { if (RadioTv.now.value?.station?.id == s.id) RadioTv.toggle() else RadioTv.play(s) },
        ) {
            LogoArt(s.favicon, s.title)
            if (playing) Equalizer(Modifier.align(Alignment.BottomStart).padding(10.dp))
            if (favourite) Text("★", color = Look.Gold, fontSize = 18.sp, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(s.title, color = if (focused) Color.White else Color.White.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(s.subtitle.ifBlank { " " }, color = Look.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Three little bars bouncing on the station that's playing. */
@Composable
private fun Equalizer(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "eq")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "eqPhase")
    Canvas(modifier.size(26.dp, 18.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.55f))) {
        val w = size.width / 7
        for (i in 0 until 3) {
            val h = (0.35f + 0.65f * ((sin((phase * 2 * PI) + i * 2.1).toFloat() + 1f) / 2f)) * (size.height - 6f)
            drawRect(Look.Gold, topLeft = Offset(w * (1 + i * 2), size.height - 3f - h), size = androidx.compose.ui.geometry.Size(w, h))
        }
    }
}

/** Soft rings and bars that move while the station plays. */
@Composable
private fun LightShow(active: Boolean, color: Color, modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "radio")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4_000, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val base = size.minDimension / 2
        val amp = if (active) 1f else 0.2f
        for (i in 0 until 4) {
            val p = (phase + i / 4f) % 1f
            drawCircle(color.copy(alpha = (1f - p) * 0.5f * amp), radius = base * (0.5f + p * 0.5f), center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 5f))
        }
        val bars = 36
        for (i in 0 until bars) {
            val a = 2 * PI * i / bars
            val h = (0.5f + 0.5f * sin(phase * 2 * PI * 3 + i * 0.7).toFloat()) * base * 0.22f * amp + 4f
            val r0 = base * 0.6f
            val start = Offset(c.x + (r0 * cos(a)).toFloat(), c.y + (r0 * sin(a)).toFloat())
            val end = Offset(c.x + ((r0 + h) * cos(a)).toFloat(), c.y + ((r0 + h) * sin(a)).toFloat())
            drawLine(Color.White.copy(alpha = 0.75f), start, end, strokeWidth = 5f)
        }
    }
}

@Composable
private fun SearchBox(onClose: () -> Unit, onSearch: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.activity.compose.BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(560.dp).clip(RoundedCornerShape(22.dp)).background(Look.Card).padding(28.dp)) {
            Text("Search stations", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 18.dp, vertical = 12.dp)) {
                if (query.isEmpty()) Text("Station name, like Hot 97 or BBC", color = Look.Muted, fontSize = 15.sp)
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Look.Gold),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) onSearch(query.trim()) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Search", on = true) { if (query.isNotBlank()) onSearch(query.trim()) }
                Pill("Cancel", onClick = onClose)
            }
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
