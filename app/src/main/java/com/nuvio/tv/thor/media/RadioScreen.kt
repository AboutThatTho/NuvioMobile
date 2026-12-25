package com.nuvio.tv.thor.media

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.thor.ui.redesign.FocusMemory
import com.nuvio.tv.thor.ui.redesign.Notice
import com.nuvio.tv.thor.ui.redesign.NoticeCard
import com.nuvio.tv.thor.ui.redesign.RestoreFocus
import com.nuvio.tv.thor.ui.redesign.Thor
import com.nuvio.tv.thor.ui.redesign.ThorArt
import com.nuvio.tv.thor.ui.redesign.ThorButton
import com.nuvio.tv.thor.ui.redesign.ThorText
import com.nuvio.tv.thor.ui.redesign.initialsOf
import com.nuvio.tv.thor.ui.redesign.rememberFocusMemory
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** What the player is really doing, in the order that matters: a failure, tuning, playing, paused. */
enum class RadioPhase { Tuning, Playing, Paused, Failed }

fun RadioNow.phase(): RadioPhase = when {
    error != null -> RadioPhase.Failed
    buffering -> RadioPhase.Tuning
    playing -> RadioPhase.Playing
    else -> RadioPhase.Paused
}

/** The Radio screen's discovery rows: an id RadioTv.row understands, and the name shown. */
private val RadioRows = listOf(
    "local" to R.string.thor_music_row_local,
    "top" to R.string.thor_music_row_top,
    "hip hop" to R.string.thor_music_row_hiphop,
    "rnb" to R.string.thor_music_row_rnb,
    "trending" to R.string.thor_music_row_trending,
    "jazz" to R.string.thor_music_row_jazz,
    "pop" to R.string.thor_music_row_pop,
    "oldies" to R.string.thor_music_row_oldies,
    "rock" to R.string.thor_music_row_rock,
    "latin" to R.string.thor_music_row_latin,
    "reggae" to R.string.thor_music_row_reggae,
    "dance" to R.string.thor_music_row_dance,
    "chillout" to R.string.thor_music_row_chill,
    "gospel" to R.string.thor_music_row_gospel,
    "country" to R.string.thor_music_row_country,
    "classical" to R.string.thor_music_row_classical,
    "news" to R.string.thor_music_row_news,
    "talk" to R.string.thor_music_row_talk,
)

private val Amber = Thor.MusicAccent
private val Walnut = Color(0xFF2A160A)

/** Whether decorative motion is allowed: the screen is in front and the system hasn't turned animations off. */
@Composable
private fun rememberMotionAllowed(): Boolean {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val systemScale = remember { runCatching { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) }
    return lifecycle.isAtLeast(Lifecycle.State.RESUMED) && systemScale > 0f
}

/**
 * Music (the Radio route): the station on air is pinned at the top over a turntable, with its own controls that
 * always act on what's playing; your presets underneath; then recents and discovery by place and genre.
 */
@Composable
fun RadioScreen() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { RadioTv.init(context) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        RadioTv.onScreen.value = true
        onDispose { RadioTv.onScreen.value = false }
    }
    val favourites by RadioTv.favourites.collectAsState()
    val recent by RadioTv.recent.collectAsState()
    val now by RadioTv.now.collectAsState()
    val memory = rememberFocusMemory("music")
    var focusedStation by remember { mutableStateOf<Station?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchFor by rememberSaveable { mutableStateOf<String?>(null) }
    var searchTry by remember { mutableIntStateOf(0) }
    var lastResults by remember { mutableStateOf<List<Station>>(emptyList()) }
    val search by produceState<Result<List<Station>>?>(null, searchFor, searchTry) {
        val q = searchFor ?: return@produceState
        value = null
        val r = RadioTv.find(q)
        r.getOrNull()?.let { lastResults = it }
        value = r
    }
    val motion = rememberMotionAllowed()

    fun tap(s: Station) {
        val n = RadioTv.now.value
        if (n != null && n.station.id == s.id) {
            when (n.phase()) {
                RadioPhase.Playing -> RadioTv.pause()
                RadioPhase.Paused, RadioPhase.Failed -> RadioTv.resume()
                RadioPhase.Tuning -> Unit
            }
        } else RadioTv.play(s)
    }

    Box(Modifier.fillMaxSize().background(Thor.Ink)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            item(key = "hero") {
                MusicHero(
                    now = now,
                    preview = focusedStation,
                    saved = now?.let { n -> favourites.any { it.id == n.station.id } } == true,
                    motion = motion,
                    memory = memory,
                    onSearch = { searching = true },
                )
            }
            item(key = "presets") {
                Presets(favourites.take(6), now, memory, onFocus = { focusedStation = it }, onTap = ::tap, onAdd = { searching = true })
            }
            searchFor?.let { q ->
                item(key = "results") {
                    val r = search
                    when {
                        r == null -> StationRow(stringResource(R.string.thor_music_results, q), stringResource(R.string.thor_music_searching), lastResults, now, favourites, memory, "res", { focusedStation = it }, ::tap)
                        r.isFailure -> Column(Modifier.padding(top = 18.dp)) {
                            ThorText(stringResource(R.string.thor_music_results, q), 22.sp, Color.White, FontWeight.Black, modifier = Modifier.padding(start = Thor.PageX, bottom = 10.dp))
                            Box(Modifier.padding(horizontal = Thor.PageX)) {
                                NoticeCard(Notice(stringResource(R.string.thor_music_search_failed), stringResource(R.string.thor_retry), { searchTry++ }, retry = true))
                            }
                            if (lastResults.isNotEmpty()) StationRow(stringResource(R.string.thor_music_last_results), null, lastResults, now, favourites, memory, "res", { focusedStation = it }, ::tap)
                        }
                        r.getOrDefault(emptyList()).isEmpty() -> Column(Modifier.padding(top = 18.dp, start = Thor.PageX, end = Thor.PageX)) {
                            NoticeCard(Notice(stringResource(R.string.thor_music_no_matches, q), stringResource(R.string.thor_music_search_again), { searching = true }))
                        }
                        else -> StationRow(stringResource(R.string.thor_music_results, q), null, r.getOrDefault(emptyList()), now, favourites, memory, "res", { focusedStation = it }, ::tap)
                    }
                }
            }
            if (recent.isNotEmpty()) item(key = "recent") {
                StationRow(stringResource(R.string.thor_music_recent), null, recent, now, favourites, memory, "recent", { focusedStation = it }, ::tap)
            }
            for ((id, title) in RadioRows) {
                item(key = "row:$id") {
                    var attempt by remember { mutableIntStateOf(0) }
                    val load by produceState<Result<List<Station>>?>(null, id, attempt) { value = RadioTv.rowResult(id) }
                    val name = stringResource(title)
                    val l = load
                    when {
                        l == null -> StationRow(name, stringResource(R.string.thor_music_tuning_list), emptyList(), now, favourites, memory, id, {}, {})
                        l.isFailure -> Column(Modifier.padding(top = 18.dp)) {
                            ThorText(name, 22.sp, Color.White, FontWeight.Black, modifier = Modifier.padding(start = Thor.PageX, bottom = 10.dp))
                            Box(Modifier.padding(horizontal = Thor.PageX)) {
                                NoticeCard(Notice(stringResource(R.string.thor_music_row_failed), stringResource(R.string.thor_retry), { attempt++ }, retry = true))
                            }
                        }
                        l.getOrDefault(emptyList()).isNotEmpty() -> StationRow(
                            name, if (id == "local") Locale.getDefault().displayCountry else null, l.getOrDefault(emptyList()), now, favourites, memory, id, { focusedStation = it }, ::tap,
                        )
                    }
                }
            }
        }
        AnimatedVisibility(searching, enter = fadeIn(), exit = fadeOut()) {
            SearchBox(initial = searchFor.orEmpty(), onClose = { searching = false }) { q ->
                searching = false
                searchFor = q
                searchTry++
            }
        }
    }
    RestoreFocus(memory, fallback = "hero:transport", ready = !searching)
}

// ------------------------------------------------------------------------------------------------ the hero

@Composable
private fun MusicHero(now: RadioNow?, preview: Station?, saved: Boolean, motion: Boolean, memory: FocusMemory, onSearch: () -> Unit) {
    val phase = now?.phase()
    val station = now?.station ?: preview
    val playing = phase == RadioPhase.Playing
    Box(Modifier.fillMaxWidth().height(322.dp)) {
        // Warm room light, then the fades, then the turntable whole on the right (nothing is drawn across it), then
        // a fade on the left only, for the text.
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Thor.Ink, Walnut, Color(0xFF4A2410)))))
        Box(Modifier.matchParentSize().background(Brush.radialGradient(listOf(Amber.copy(alpha = 0.32f), Color.Transparent), center = Offset(1400f, 120f), radius = 900f)))
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Thor.Ink)))
        BoxWithConstraints(Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.46f).fillMaxHeight().padding(top = 8.dp, bottom = 8.dp, end = 12.dp), contentAlignment = Alignment.Center) {
            val diameter = minOf(maxWidth, maxHeight)
            Turntable(station = station, spinning = playing && motion, modifier = Modifier.size(diameter))
        }
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to Thor.Ink, 0.34f to Thor.Ink.copy(alpha = 0.85f), 0.52f to Color.Transparent)))

        Column(Modifier.fillMaxSize()) {
            // Music | Live radio   Search stations ............ 8:14 PM
            Row(Modifier.fillMaxWidth().padding(start = Thor.PageX, end = Thor.PageX, top = Thor.PageTop), verticalAlignment = Alignment.CenterVertically) {
                ThorText(stringResource(R.string.thor_music_title), 34.sp, Color.White, FontWeight.Black)
                Spacer(Modifier.width(16.dp))
                Box(Modifier.width(1.dp).height(26.dp).background(Thor.Line))
                Spacer(Modifier.width(16.dp))
                ThorText(stringResource(R.string.thor_music_live_radio), 17.sp, Thor.Muted, FontWeight.SemiBold)
                Spacer(Modifier.width(20.dp))
                ThorButton(stringResource(R.string.thor_music_search), icon = Icons.Default.Search, quiet = true, modifier = memory.track("search"), onClick = onSearch)
                Spacer(Modifier.weight(1f))
                com.nuvio.tv.thor.avatar.NuvitarPresence()
                ThorText(com.nuvio.tv.thor.live.clockText(com.nuvio.tv.thor.live.rememberNow(15_000L)), 19.sp, Color.White, FontWeight.SemiBold, tabular = true)
            }
            Column(Modifier.padding(start = Thor.PageX, top = 12.dp).widthIn(max = 480.dp)) {
                // ((•)) ON AIR · NEW YORK
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (phase == RadioPhase.Playing) Broadcast(motion)
                    val status = when (phase) {
                        null -> stringResource(R.string.thor_music_live_radio)
                        RadioPhase.Playing -> stringResource(R.string.thor_music_on_air)
                        RadioPhase.Paused -> stringResource(R.string.thor_music_paused)
                        RadioPhase.Failed -> stringResource(R.string.thor_music_unavailable)
                        RadioPhase.Tuning -> stringResource(R.string.thor_music_tuning)
                    }
                    ThorText(
                        listOfNotNull(status, station?.place?.takeIf { it.isNotBlank() }).joinToString("  •  ").uppercase(),
                        14.sp, if (phase == RadioPhase.Failed) Color(0xFFFF8A80) else Amber, FontWeight.Bold, tracking = 1.6.sp,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    station?.title ?: stringResource(R.string.thor_music_pick),
                    color = Color.White, fontSize = 60.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 62.sp,
                )
                val detail = when {
                    now != null && now.error != null && station?.id == now.station.id -> now.error
                    station != null -> listOfNotNull(
                        station.genre,
                        station.bitrate.takeIf { it > 0 }?.let { "$it kbps" },
                    ).joinToString("  •  ")
                    else -> stringResource(R.string.thor_music_pick_hint)
                }
                ThorText(detail, 17.sp, Thor.Muted, lines = 2)
                // The song, only when the station sends it.
                val song = if (now != null && now.station.id == station?.id && phase != RadioPhase.Failed) now.song else null
                song?.let { ThorText("♪  $it", 16.sp, Thor.Paper, FontWeight.SemiBold, lines = 1, modifier = Modifier.padding(top = 4.dp)) }
                // The meter only while sound plays; otherwise it folds away.
                if (playing && motion) {
                    Spacer(Modifier.height(6.dp))
                    Meter(active = true, modifier = Modifier.width(440.dp).height(34.dp))
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (now != null) {
                        when (phase) {
                            RadioPhase.Playing -> ThorButton(stringResource(R.string.thor_music_pause), icon = Icons.Default.Pause, primary = true, modifier = memory.track("hero:transport")) { RadioTv.pause() }
                            RadioPhase.Paused -> ThorButton(stringResource(R.string.thor_music_resume), icon = Icons.Default.PlayArrow, primary = true, modifier = memory.track("hero:transport")) { RadioTv.resume() }
                            RadioPhase.Failed -> ThorButton(stringResource(R.string.thor_retry), icon = Icons.Default.Refresh, primary = true, modifier = memory.track("hero:transport")) { RadioTv.play(now.station) }
                            else -> ThorButton(stringResource(R.string.thor_music_tuning_short), primary = true, enabled = false, modifier = memory.track("hero:transport")) {}
                        }
                        ThorButton(stringResource(R.string.thor_music_stop), icon = Icons.Default.Stop, modifier = memory.track("hero:stop")) { RadioTv.stop() }
                        ThorButton(
                            stringResource(if (saved) R.string.thor_music_saved else R.string.thor_music_save),
                            icon = if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            state = stringResource(if (saved) R.string.thor_music_saved else R.string.thor_music_not_saved),
                            modifier = memory.track("hero:save"),
                        ) { RadioTv.toggleFavourite(now.station) }
                    } else if (preview != null) {
                        ThorButton(stringResource(R.string.thor_music_listen), icon = Icons.Default.PlayArrow, primary = true, modifier = memory.track("hero:transport")) { RadioTv.play(preview) }
                        val previewSaved = RadioTv.isFavourite(preview)
                        ThorButton(
                            stringResource(if (previewSaved) R.string.thor_music_saved else R.string.thor_music_save_station),
                            icon = if (previewSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            modifier = memory.track("hero:save"),
                        ) { RadioTv.toggleFavourite(preview) }
                    }
                }
            }
        }
    }
}

/** The ((•)) broadcast mark, pulsing while on air. */
@Composable
private fun Broadcast(motion: Boolean) {
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(motion) {
        if (!motion) { pulse.snapTo(0.6f); return@LaunchedEffect }
        while (true) { pulse.animateTo(1f, tween(900)); pulse.animateTo(0.35f, tween(900)) }
    }
    Canvas(Modifier.size(26.dp, 18.dp)) {
        val c = Offset(size.width / 2, size.height / 2)
        drawCircle(Amber, radius = 3.dp.toPx(), center = c)
        for (i in 1..2) {
            val r = (4 + i * 4).dp.toPx()
            val a = pulse.value * (1f - (i - 1) * 0.35f)
            drawArc(Amber.copy(alpha = a), 150f, 60f, false, topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            drawArc(Amber.copy(alpha = a), -30f, 60f, false, topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
    }
    Spacer(Modifier.width(10.dp))
}

/**
 * A turntable, drawn: walnut plinth corner, platter, a black record with grooves catching the light, the station's
 * logo on the label, and the tonearm resting in the groove. The record turns only while the station plays.
 */
@Composable
private fun Turntable(station: Station?, spinning: Boolean, modifier: Modifier) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(spinning) {
        if (!spinning) return@LaunchedEffect
        while (true) {
            angle.animateTo(angle.value + 360f, tween(1_800, easing = LinearEasing)) // 33⅓ rpm
            angle.snapTo(angle.value % 360f)
        }
    }
    // An amber label, as on the turntable in the room light.
    val labelColor = Color(0xFFE8702A)
    Box(modifier) {
        Canvas(Modifier.matchParentSize()) {
            val c = Offset(size.width / 2 - size.minDimension * 0.04f, size.height / 2 + size.minDimension * 0.03f)
            // The record and its arm both fit inside the square (the pivot sits in the top-right corner).
            val r = size.minDimension / 2 * 0.8f
            // Plinth shadow and platter rim, lit from the top right.
            drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent), center = c + Offset(10f, 24f), radius = r * 1.08f), radius = r * 1.08f, center = c + Offset(10f, 24f))
            drawCircle(Brush.linearGradient(listOf(Color(0xFF8C6A3E), Color(0xFF2B2118), Color(0xFFB08850)), start = Offset(c.x + r, c.y - r), end = Offset(c.x - r, c.y + r)), radius = r, center = c)
            drawCircle(Color(0xFF101012), radius = r * 0.955f, center = c)
            rotate(angle.value, c) {
                // Grooves.
                var g = r * 0.36f
                while (g < r * 0.94f) {
                    drawCircle(Color.White.copy(alpha = if (((g / r) * 50).toInt() % 3 == 0) 0.06f else 0.025f), radius = g, center = c, style = Stroke(1f))
                    g += r * 0.012f
                }
                // Label, with a mark so the turning shows.
                drawCircle(labelColor, radius = r * 0.33f, center = c)
                drawCircle(Color.Black.copy(alpha = 0.18f), radius = r * 0.33f, center = c, style = Stroke(r * 0.02f))
                drawLine(Color.White.copy(alpha = 0.55f), c + Offset(0f, -r * 0.29f), c + Offset(0f, -r * 0.2f), strokeWidth = r * 0.018f, cap = StrokeCap.Round)
            }
            // The light's sheen on the vinyl (fixed: the light doesn't turn with the record).
            drawArc(
                Brush.sweepGradient(listOf(Color.Transparent, Amber.copy(alpha = 0.22f), Color.Transparent, Color.Transparent, Amber.copy(alpha = 0.12f), Color.Transparent), center = c),
                0f, 360f, true, topLeft = Offset(c.x - r * 0.94f, c.y - r * 0.94f), size = Size(r * 1.88f, r * 1.88f),
            )
            drawCircle(Color(0xFFD9D9D9), radius = r * 0.03f, center = c)
            // Tonearm: pivot at the top right, resting on the outer groove.
            val pivot = c + Offset(r * 1.08f, -r * 1.02f)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFE0E0E0), Color(0xFF6E6E6E)), center = pivot, radius = r * 0.12f), radius = r * 0.12f, center = pivot)
            val a = Math.toRadians(118.0)
            val tip = pivot + Offset((cos(a) * r * 1.22).toFloat(), (sin(a) * r * 1.22).toFloat())
            drawLine(Brush.linearGradient(listOf(Color(0xFFF2F2F2), Color(0xFF8A8A8A))), pivot, tip, strokeWidth = r * 0.03f, cap = StrokeCap.Round)
            drawRoundRect(Color(0xFFB9B9B9), topLeft = tip - Offset(r * 0.05f, r * 0.03f), size = Size(r * 0.12f, r * 0.09f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f))
        }
        // The station's logo on the label (turning with it would smear on a TV; it stays upright).
        station?.favicon?.takeIf { it.isNotBlank() }?.let { logo ->
            BoxWithConstraints(Modifier.matchParentSize()) {
                // On the label, which sits a little left of and below the middle.
                val label = minOf(maxWidth, maxHeight) * 0.26f
                Box(Modifier.align(Alignment.Center).offset(x = -minOf(maxWidth, maxHeight) * 0.04f, y = minOf(maxWidth, maxHeight) * 0.03f).size(label).clip(CircleShape)) {
                    ThorArt(logo, Modifier.matchParentSize(), fit = true)
                }
            }
        }
    }
}

/** A light level meter drawn from the beat of time, only while the station plays; a quiet line otherwise. */
@Composable
private fun Meter(active: Boolean, modifier: Modifier) {
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(active) { while (active) { delay(90); tick++ } }
    Canvas(modifier) {
        val bars = 56
        val w = size.width / bars
        val mid = size.height / 2
        for (i in 0 until bars) {
            val x = i * w + w / 2
            val envelope = 1f - abs(i - bars / 2f) / (bars / 2f) * 0.7f
            val h = if (!active) 1.5f else {
                val n = sin(i * 1.7 + tick * 0.9) * 0.5 + sin(i * 0.37 + tick * 1.3) * 0.35 + sin(tick * 0.21 + i) * 0.15
                ((abs(n).toFloat() * 0.85f + 0.08f) * envelope * mid).coerceAtLeast(1.5f)
            }
            drawLine(Amber.copy(alpha = if (active) 0.95f else 0.45f), Offset(x, mid - h), Offset(x, mid + h), strokeWidth = (w * 0.5f).coerceAtMost(3.dp.toPx()), cap = StrokeCap.Round)
        }
    }
}

// ------------------------------------------------------------------------------------------------ presets and rows

/**
 * Your presets (up to six) with one Add tile at most; with none saved yet, real stations to explore instead of empty
 * slots, so the first visit has something to play and save.
 */
@Composable
private fun Presets(presets: List<Station>, now: RadioNow?, memory: FocusMemory, onFocus: (Station) -> Unit, onTap: (Station) -> Unit, onAdd: () -> Unit) {
    val explore by produceState<List<Station>?>(null, presets.isEmpty()) {
        value = if (presets.isNotEmpty()) emptyList() else RadioTv.rowResult("local").getOrNull()?.takeIf { it.isNotEmpty() } ?: RadioTv.rowResult("top").getOrNull().orEmpty()
    }
    val shown = if (presets.isNotEmpty()) presets else explore.orEmpty().take(6)
    Column(Modifier.padding(top = 4.dp)) {
        Row(Modifier.padding(start = Thor.PageX, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            ThorText(stringResource(if (presets.isEmpty()) R.string.thor_music_explore else R.string.thor_music_presets), 24.sp, Color.White, FontWeight.Black)
            if (presets.isEmpty()) ThorText("   " + stringResource(R.string.thor_music_explore_hint), 14.sp, Thor.Muted)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Thor.PageX)) {
            val size = (maxWidth - 14.dp * 5) / 6
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                shown.forEach { s ->
                    Cover(
                        s, size, onAir = now != null && now.station.id == s.id && now.phase() == RadioPhase.Playing, saved = RadioTv.isFavourite(s),
                        modifier = memory.track("preset:${s.id}"), onFocus = { onFocus(s) },
                    ) { onTap(s) }
                }
                if (presets.isNotEmpty() && presets.size < 6) AddPreset(size, memory, onAdd)
                if (presets.isEmpty() && explore == null) repeat(6) { Box(Modifier.size(size).clip(Thor.Cut).background(Thor.Card)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AddPreset(size: Dp, memory: FocusMemory, onAdd: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(size)) {
        Box(
            memory.track("preset:add")
                .size(size)
                .clip(Thor.Cut)
                .background(if (focused) Thor.CardHi else Color.Transparent)
                .border(if (focused) 3.dp else 1.dp, if (focused) Thor.Paper else Color.White.copy(alpha = 0.22f), Thor.Cut)
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = "Add a preset" }
                .combinedClickable(onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Search, contentDescription = null, tint = if (focused) Thor.Paper else Color.White.copy(alpha = 0.6f), modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(6.dp))
        ThorText(stringResource(R.string.thor_music_add_preset), 15.sp, if (focused) Thor.Paper else Color.White, FontWeight.Bold)
        ThorText(stringResource(R.string.thor_music_add_preset_hint), 12.sp, Thor.Dim)
    }
}

@Composable
private fun StationRow(
    title: String, note: String?, list: List<Station>, now: RadioNow?, favourites: List<Station>, memory: FocusMemory, key: String,
    onFocus: (Station) -> Unit, onTap: (Station) -> Unit,
) {
    Column(Modifier.padding(top = 20.dp)) {
        Row(Modifier.padding(start = Thor.PageX, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            ThorText(title, 22.sp, Color.White, FontWeight.Black)
            note?.let { ThorText("   $it", 14.sp, Thor.Muted) }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = Thor.PageX), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(list, key = { it.id + it.url }) { s ->
                Cover(
                    s, 128.dp,
                    onAir = now != null && now.station.id == s.id && now.phase() == RadioPhase.Playing,
                    saved = favourites.any { it.id == s.id },
                    modifier = memory.track("$key:${s.id}"),
                    onFocus = { onFocus(s) },
                ) { onTap(s) }
            }
        }
    }
}

/**
 * A station cover: its logo when it has one, else a designed type cover in a colour of its own. OK tunes it (or
 * pauses it if it's the one playing); holding OK saves or unsaves it as a preset.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Cover(s: Station, size: Dp, onAir: Boolean, saved: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var logoOk by remember(s.favicon) { mutableStateOf(false) }
    val c = Thor.colorFor(s.title)
    Column(Modifier.width(size)) {
        Box(
            modifier
                .size(size)
                .clip(Thor.Cut)
                .background(Brush.linearGradient(listOf(c, c.copy(alpha = 0.55f), Color(0xFF14161C))))
                .border(if (focused) 3.dp else 0.dp, if (focused) Thor.Paper else Color.Transparent, Thor.Cut)
                .onFocusChanged {
                    if (focused != it.isFocused) {
                        focused = it.isFocused
                        if (it.isFocused) onFocus()
                    }
                }
                .semantics {
                    contentDescription = s.title
                    stateDescription = listOfNotNull(if (onAir) "On air" else null, if (saved) "Saved" else null).joinToString(", ")
                }
                .combinedClickable(onClick = onClick, onLongClick = { RadioTv.toggleFavourite(s) }),
        ) {
            if (!logoOk) TypeCover(s.title, size)
            if (s.favicon.isNotBlank()) {
                Box(Modifier.matchParentSize().background(if (logoOk) Color(0xFF0F1115) else Color.Transparent)) {
                    ThorArt(s.favicon, Modifier.matchParentSize().padding(size * 0.14f), fit = true, onState = { logoOk = it })
                }
            }
            if (onAir) Box(Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(4.dp)).background(Thor.Ink.copy(alpha = 0.7f)).padding(horizontal = 6.dp, vertical = 3.dp)) {
                ThorText(stringResource(R.string.thor_music_on_air_short), 11.sp, Amber, FontWeight.Black)
            }
            if (saved && !onAir) Icon(Icons.Default.Favorite, contentDescription = null, tint = Amber, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(16.dp))
        }
        Spacer(Modifier.height(6.dp))
        ThorText(s.title, 15.sp, if (focused) Thor.Paper else Color.White, FontWeight.Bold)
        ThorText(if (onAir) stringResource(R.string.thor_music_on_air_caption) else listOfNotNull(s.genre, s.place.ifBlank { null }).joinToString(" · "), 12.sp, if (onAir) Amber else Thor.Dim)
    }
}

/** A station's name set as a cover: big, tight, uppercase, two lines at most. */
@Composable
private fun TypeCover(name: String, size: Dp) {
    val words = name.uppercase().split(' ').filter { it.isNotBlank() }
    val text = if (words.size <= 2) words.joinToString("\n") else initialsOf(name) + "\n" + words.drop(2).take(1).joinToString(" ")
    Box(Modifier.size(size).padding(10.dp), contentAlignment = Alignment.BottomStart) {
        Text(text, color = Color.White, fontSize = (size.value * 0.2f).sp, fontWeight = FontWeight.Black, lineHeight = (size.value * 0.2f).sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

// ------------------------------------------------------------------------------------------------ search

@Composable
private fun SearchBox(initial: String, onClose: () -> Unit, onSearch: (String) -> Unit) {
    var query by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { focus.requestFocus() } }
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Thor.Ink.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(560.dp).clip(Thor.Soft).background(Thor.Card).padding(28.dp)) {
            ThorText(stringResource(R.string.thor_music_search), 24.sp, Color.White, FontWeight.Black)
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().clip(Thor.Cut).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 18.dp, vertical = 14.dp)) {
                if (query.isEmpty()) ThorText(stringResource(R.string.thor_music_search_hint), 16.sp, Thor.Dim)
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Amber),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) onSearch(query.trim()) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThorButton(stringResource(R.string.thor_music_search_go), icon = Icons.Default.Search, primary = true) { if (query.isNotBlank()) onSearch(query.trim()) }
                ThorButton(stringResource(R.string.thor_close), quiet = true, onClick = onClose)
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
            Text(if (n.phase() == RadioPhase.Playing) "📻 " else "⏸ ", fontSize = 14.sp)
            Text(n.station.title + (n.song?.let { " · $it" } ?: ""), color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(260.dp))
        }
    }
}
