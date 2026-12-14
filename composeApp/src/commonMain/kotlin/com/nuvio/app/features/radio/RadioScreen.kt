package com.nuvio.app.features.radio

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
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
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.LocalNuvioBottomNavigationOverlayPadding
import com.nuvio.app.features.player.dualscreen.DualScreenSearchBridge
import kotlinx.coroutines.delay

private val RadioBackground = Color(0xFF07090C)
private val RadioCard = Color(0xFF12161B)
private val RadioMuted = Color(0xFF8E979F)

/** The Radio tab: a station browser on the left, and what's playing with its animation on the right. */
@Composable
fun RadioScreen(modifier: Modifier = Modifier) {
    val now by Radio.now.collectAsState()
    val spectrum by Radio.spectrum.collectAsState()
    val visual by Radio.visual.collectAsState()
    val favourites by Radio.favourites.collectAsState()
    val recent by Radio.recent.collectAsState()
    val accent = MaterialTheme.colorScheme.primary
    val palette = RadioLook.palette(now)
    val tint by animateColorAsState(
        if (now != null) Color(palette[0]) else accent,
        animationSpec = tween(900),
    )

    var shelf by rememberSaveable { mutableStateOf(if (favourites.isNotEmpty()) RadioShelf.Favourites else RadioShelf.Top) }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var stations by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var genres by remember { mutableStateOf<List<RadioTag>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { genres = Radio.genres().take(24) }
    LaunchedEffect(shelf, genre, query, favourites, recent) {
        if (shelf == RadioShelf.Search) {
            if (query.isBlank()) { stations = emptyList(); return@LaunchedEffect }
            delay(350) // wait for typing to pause
        }
        loading = shelf != RadioShelf.Favourites && shelf != RadioShelf.Recent
        failed = false
        stations = runCatching { Radio.stations(shelf, genre, query) }.onFailure { failed = true }.getOrDefault(emptyList())
        loading = false
    }

    // On the Thor, typing goes through the bottom screen's keyboard while the search box is in use.
    var searching by remember { mutableStateOf(false) }
    val owner = remember { Any() }
    DisposableEffect(searching) {
        if (searching) DualScreenSearchBridge.publish(owner, query) { text -> query = text; shelf = RadioShelf.Search }
        onDispose { DualScreenSearchBridge.clear(owner) }
    }
    LaunchedEffect(query, searching) { if (searching) DualScreenSearchBridge.publish(owner, query) { text -> query = text; shelf = RadioShelf.Search } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(RadioBackground)
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.22f), Color.Transparent), endY = 900f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(bottom = LocalNuvioBottomNavigationOverlayPadding.current),
        ) {
            Header(
                query = query,
                onQuery = { query = it; shelf = RadioShelf.Search },
                onClear = { query = ""; if (shelf == RadioShelf.Search) shelf = RadioShelf.Top },
                onFocus = { searching = it },
                accent = accent,
            )
            ShelfRow(
                shelf = shelf,
                genre = genre,
                genres = genres,
                hasFavourites = favourites.isNotEmpty(),
                hasRecent = recent.isNotEmpty(),
                accent = accent,
                onShelf = { shelf = it; genre = null },
                onGenre = { shelf = RadioShelf.Genre; genre = it },
            )
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val wide = maxWidth >= 700.dp
                val list: @Composable (Modifier) -> Unit = { mod ->
                    StationGrid(
                        stations = stations,
                        loading = loading,
                        failed = failed,
                        shelf = shelf,
                        playingId = now?.station?.id,
                        accent = accent,
                        spectrum = spectrum,
                        modifier = mod,
                    )
                }
                if (wide) {
                    Row(modifier = Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
                        list(Modifier.weight(0.58f).fillMaxHeight())
                        Spacer(Modifier.width(18.dp))
                        NowPlayingPanel(now, spectrum, visual, palette, accent, Modifier.weight(0.42f).fillMaxHeight())
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        list(Modifier.weight(1f).fillMaxWidth())
                        if (now != null) MiniPlayer(now!!, spectrum, visual, palette, accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(
    query: String,
    onQuery: (String) -> Unit,
    onClear: () -> Unit,
    onFocus: (Boolean) -> Unit,
    accent: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
    ) {
        Icon(Icons.Rounded.Radio, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(10.dp))
        Text("Radio", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        LiveDot()
        Spacer(Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .widthIn(max = 260.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 12.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = RadioMuted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text("Stations, genres…", color = RadioMuted, fontSize = 14.sp)
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onFocus(false) }),
                    modifier = Modifier.fillMaxWidth().onFocusChanged { onFocus(it.isFocused) },
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Clear",
                    tint = RadioMuted,
                    modifier = Modifier.size(18.dp).clip(CircleShape).clickable(onClick = onClear),
                )
            }
        }
    }
}

@Composable
private fun LiveDot() {
    val clock = rememberRadioClock()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x33FF3B30)).padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(7.dp)) {
            val pulse = 0.55f + 0.45f * kotlin.math.sin(clock() / 300.0).toFloat()
            drawCircle(Color(0xFFFF3B30).copy(alpha = pulse))
        }
        Spacer(Modifier.width(5.dp))
        Text("LIVE", color = Color(0xFFFF6B60), fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ShelfRow(
    shelf: RadioShelf,
    genre: String?,
    genres: List<RadioTag>,
    hasFavourites: Boolean,
    hasRecent: Boolean,
    accent: Color,
    onShelf: (RadioShelf) -> Unit,
    onGenre: (String) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        listOfNotNull(
            RadioShelf.Favourites.takeIf { hasFavourites },
            RadioShelf.Top,
            RadioShelf.Trending,
            RadioShelf.Local,
            RadioShelf.Recent.takeIf { hasRecent },
        ).forEach { item ->
            ShelfChip(item.label, selected = shelf == item, accent = accent) { onShelf(item) }
        }
        if (genres.isNotEmpty()) {
            Box(Modifier.width(1.dp).height(22.dp).background(Color.White.copy(alpha = 0.15f)))
        }
        genres.forEach { tag ->
            ShelfChip(
                tag.name.replaceFirstChar(Char::uppercase),
                selected = shelf == RadioShelf.Genre && genre == tag.name,
                accent = accent,
            ) { onGenre(tag.name) }
        }
    }
}

@Composable
private fun ShelfChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Text(
        text = label,
        color = if (selected) Color.Black else Color.White,
        fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) accent else Color.White.copy(alpha = 0.07f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

@Composable
private fun StationGrid(
    stations: List<RadioStation>,
    loading: Boolean,
    failed: Boolean,
    shelf: RadioShelf,
    playingId: String?,
    accent: Color,
    spectrum: RadioSpectrum,
    modifier: Modifier,
) {
    Box(modifier = modifier) {
        when {
            loading && stations.isEmpty() -> CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp).align(Alignment.Center))
            stations.isEmpty() -> Text(
                text = when {
                    failed -> "Couldn't reach the radio directory. Check your connection."
                    shelf == RadioShelf.Search -> "Type a station, city or genre."
                    shelf == RadioShelf.Favourites -> "Tap the heart on a station to keep it here."
                    else -> "No stations here yet."
                },
                color = RadioMuted,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(240.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(stations, key = { it.id }) { station ->
                    StationCard(
                        station = station,
                        playing = station.id == playingId,
                        accent = accent,
                        spectrum = spectrum,
                        onPlay = { Radio.play(station, stations) },
                    )
                }
            }
        }
    }
}

@Composable
private fun StationCard(
    station: RadioStation,
    playing: Boolean,
    accent: Color,
    spectrum: RadioSpectrum,
    onPlay: () -> Unit,
) {
    val favourites by Radio.favourites.collectAsState()
    val favourite = favourites.any { it.id == station.id }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (playing) accent.copy(alpha = 0.14f) else RadioCard)
            .border(1.dp, if (playing) accent.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.05f), RoundedCornerShape(18.dp))
            .clickable(onClick = onPlay)
            .padding(10.dp),
    ) {
        StationLogo(station, Modifier.size(52.dp), corner = 14.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(station.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(station.subtitle, color = RadioMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (playing) {
            MiniBars(spectrum, accent, Modifier.size(width = 20.dp, height = 18.dp))
            Spacer(Modifier.width(8.dp))
        } else {
            station.quality?.let {
                Text(
                    it,
                    color = RadioMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.06f)).padding(horizontal = 5.dp, vertical = 2.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
        }
        Icon(
            if (favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = if (favourite) "Remove from favourites" else "Add to favourites",
            tint = if (favourite) accent else RadioMuted,
            modifier = Modifier.size(34.dp).clip(CircleShape).clickable { Radio.toggleFavourite(station) }.padding(7.dp),
        )
    }
}

/** The station's logo, over its initial on a colour of its own (many logos are missing or tiny). */
@Composable
internal fun StationLogo(station: RadioStation, modifier: Modifier, corner: androidx.compose.ui.unit.Dp) {
    val base = Color(RadioLook.palette(RadioNowPlaying(station)).first())
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(base.copy(alpha = 0.85f), base.copy(alpha = 0.35f)))),
    ) {
        Text(station.title.take(1).uppercase(), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (station.favicon.startsWith("http")) {
            AsyncImage(
                model = station.favicon,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.001f)),
            )
        }
    }
}

@Composable
private fun MiniBars(spectrum: RadioSpectrum, color: Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val bars = 4
        val w = size.width / (bars * 2 - 1)
        for (i in 0 until bars) {
            val v = spectrum.bands.subList(i * 8, i * 8 + 8).average().toFloat().coerceIn(0.08f, 1f)
            val h = size.height * v
            drawRoundRect(
                color = color,
                topLeft = androidx.compose.ui.geometry.Offset(i * 2 * w, size.height - h),
                size = androidx.compose.ui.geometry.Size(w, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2, w / 2),
            )
        }
    }
}

@Composable
private fun NowPlayingPanel(
    now: RadioNowPlaying?,
    spectrum: RadioSpectrum,
    visual: RadioVisual,
    palette: List<Int>,
    accent: Color,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(RadioCard)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(28.dp)),
    ) {
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            val art = minOf(maxWidth, maxHeight) * 0.42f
            RadioVisualizer(
                visual = if (now == null) RadioVisual.Still else visual,
                spectrum = spectrum,
                palette = palette,
                playing = now?.playing == true,
                hole = 0.23f,
                modifier = Modifier.fillMaxSize(),
            )
            if (now != null) {
                StationLogo(now.station, Modifier.size(art).aspectRatio(1f), corner = art / 2)
                if (now.buffering) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(art * 0.3f))
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Radio, contentDescription = null, tint = accent, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Pick a station", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("Live radio from around the world", color = RadioMuted, fontSize = 13.sp)
                }
            }
        }
        if (now != null) {
            NowPlayingInfo(now, accent)
            Controls(now, accent, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }
        VisualPicker(visual, accent, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NowPlayingInfo(now: RadioNowPlaying, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Text(
            now.station.title,
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val line = now.error ?: now.song ?: now.station.subtitle.ifBlank { "Live" }
        Text(
            line,
            color = if (now.error != null) Color(0xFFFF8A80) else if (now.song != null) accent else RadioMuted,
            fontSize = 13.sp,
            maxLines = 1,
            modifier = Modifier.basicMarquee(),
        )
    }
}

@Composable
private fun Controls(now: RadioNowPlaying, accent: Color, modifier: Modifier) {
    val favourites by Radio.favourites.collectAsState()
    val favourite = favourites.any { it.id == now.station.id }
    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(top = 8.dp),
    ) {
        RoundButton(if (favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite", 42.dp, if (favourite) accent else Color.White) { Radio.toggleFavourite(now.station) }
        RoundButton(Icons.Rounded.SkipPrevious, "Previous station", 46.dp, Color.White) { Radio.previous() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(62.dp).clip(CircleShape).background(Color.White).clickable { Radio.togglePause() },
        ) {
            Icon(
                if (now.playing || now.buffering) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (now.playing) "Pause" else "Play",
                tint = Color.Black,
                modifier = Modifier.size(32.dp),
            )
        }
        RoundButton(Icons.Rounded.SkipNext, "Next station", 46.dp, Color.White) { Radio.next() }
        RoundButton(Icons.Rounded.Close, "Stop", 42.dp, Color.White) { Radio.stop() }
    }
}

@Composable
private fun RoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    size: androidx.compose.ui.unit.Dp,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).clickable(onClick = onClick),
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/** Pick the animation; the lights follow it when Ambilight is on. */
@Composable
internal fun VisualPicker(visual: RadioVisual, accent: Color, modifier: Modifier) {
    val linked by Radio.lightsLinked.collectAsState()
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.horizontalScroll(rememberScrollState()),
    ) {
        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = RadioMuted, modifier = Modifier.size(16.dp))
        RadioVisual.entries.forEach { item ->
            ShelfChip(item.label, selected = item == visual, accent = accent) { Radio.setVisual(item) }
        }
        Spacer(Modifier.width(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (linked) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.07f))
                .clickable { Radio.setLightsLinked(!linked) }
                .padding(horizontal = 11.dp, vertical = 7.dp),
        ) {
            Icon(Icons.Rounded.LightMode, contentDescription = null, tint = if (linked) accent else RadioMuted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (linked) "Lights follow" else "Lights off", color = Color.White, fontSize = 12.sp)
        }
    }
}

@Composable
private fun MiniPlayer(
    now: RadioNowPlaying,
    spectrum: RadioSpectrum,
    visual: RadioVisual,
    palette: List<Int>,
    accent: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .height(76.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(RadioCard)
            .border(1.dp, Color(palette[0]).copy(alpha = 0.5f), RoundedCornerShape(22.dp))
            .padding(10.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(56.dp)) {
            RadioVisualizer(visual, spectrum, palette, now.playing, Modifier.fillMaxSize(), hole = 0.32f)
            StationLogo(now.station, Modifier.size(36.dp), corner = 18.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(now.station.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(now.error ?: now.song ?: "Live", color = if (now.song != null) accent else RadioMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        RoundButton(if (now.playing || now.buffering) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", 44.dp, Color.White) { Radio.togglePause() }
        Spacer(Modifier.width(6.dp))
        RoundButton(Icons.Rounded.Close, "Stop", 40.dp, Color.White) { Radio.stop() }
    }
}
