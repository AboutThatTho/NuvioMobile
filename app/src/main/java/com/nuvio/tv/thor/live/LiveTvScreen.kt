package com.nuvio.tv.thor.live

import android.content.Context
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.thor.ui.redesign.Thor
import com.nuvio.tv.thor.ui.redesign.ThorArt
import com.nuvio.tv.thor.ui.redesign.ThorButton
import com.nuvio.tv.thor.ui.redesign.ThorTab
import com.nuvio.tv.thor.ui.redesign.ThorText
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

internal val Gold = Color(0xFFF5C451)
internal val Ink = Color(0xFF0E1014)
internal val Card = Color(0xFF1A1D24)
internal val Muted = Color(0xFFB4BAC4)

/** Live TV's own palette, from the design: deep navy, ivory focus, amber progress, coral for live. */
internal object LiveLook {
    val Bg = Color(0xFF080E17)
    val Ivory = Color(0xFFFFF0D5)
    val Amber = Color(0xFFFFAB55)
    val Coral = Color(0xFFFF7359)
    val Cell = Color(0xFF1B2637)
    val CellNow = Color(0xFF26364B)
    val CellPast = Color(0xFF131D2B)
    val Line = Color(0xFF344054)
    val Soft = Color(0xFFBFCADD)
    val Dim = Color(0xFF9EAFC5)
}

internal fun clockText(ms: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))

/** Plays a Live TV channel in Nuvio's player. */
fun playChannel(nav: NavHostController, c: LiveChannel, list: List<LiveChannel> = emptyList()) {
    LiveZap.started(c, list)
    nav.navigate(channelRoute(c))
}

/** The player route for a channel. */
fun channelRoute(c: LiveChannel): String {
    LiveRepository.played(c)
    return Screen.Player.createRoute(
            streamUrl = c.url,
            title = c.name,
            streamName = c.playlist,
            headers = c.headers.takeIf { it.isNotEmpty() },
            logo = c.logo,
            poster = c.logo,
            addonName = "Live TV",
        )
}

@Composable
internal fun rememberNow(step: Long = 30_000L): Long {
    var now by remember { mutableLongStateOf(LiveClock.now()) }
    LaunchedEffect(step) { while (true) { delay(step); now = LiveClock.now() } }
    return now
}

@Composable
internal fun FocusBox(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(14.dp),
    selected: Boolean = false,
    onFocus: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable (focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    @OptIn(ExperimentalFoundationApi::class)
    Box(
        modifier
            .clip(shape)
            .background(if (focused) Color.White.copy(alpha = 0.16f) else if (selected) Card else Color.Transparent)
            .border(2.dp, if (focused) Gold else Color.Transparent, shape)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) { content(focused) }
}

@Composable
internal fun Tabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            FocusBox(shape = RoundedCornerShape(50), selected = i == selected, onFocus = { onSelect(i) }, onClick = { onSelect(i) }) { focused ->
                Text(
                    label,
                    color = if (i == selected || focused) Color.White else Muted,
                    fontSize = 16.sp,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** The landing tab, per profile. */
private object LiveTabPref {
    private fun prefs(context: Context) = context.getSharedPreferences("thor_live_p${ActiveProfile.id}", Context.MODE_PRIVATE)
    fun get(context: Context): Int = prefs(context).getInt("tab", 0)
    fun set(context: Context, tab: Int) = prefs(context).edit().putInt("tab", tab).apply()
}

internal const val LIVE_ON_NOW = 0
internal const val LIVE_GUIDE = 1
internal const val LIVE_MY_CHANNELS = 2
internal const val LIVE_SETUP = 3

/** Live TV: what's on now, the guide, your channels and the setup. Built for the remote. */
@Composable
fun LiveTvScreen(nav: NavHostController, startTab: Int? = null) {
    val context = LocalContext.current
    val channels by LiveRepository.channels.collectAsState()
    val setup by LiveRepository.setup.collectAsState()
    var tab by rememberSaveable {
        mutableIntStateOf(startTab ?: if (LiveRepository.setup.value.playlists.isEmpty()) LIVE_SETUP else runCatching { LiveTabPref.get(context) }.getOrDefault(LIVE_ON_NOW))
    }
    val select = { t: Int -> if (t != tab) { tab = t; runCatching { LiveTabPref.set(context, t) } } }
    val header: @Composable () -> Unit = { LiveHeader(tab, select) }
    Box(Modifier.fillMaxSize().background(LiveLook.Bg)) {
        when {
            tab == LIVE_SETUP -> Column(Modifier.fillMaxSize()) { header(); Box(Modifier.padding(horizontal = Thor.PageX).padding(top = 14.dp)) { LiveSetupPane() } }
            channels.isEmpty() -> Column(Modifier.fillMaxSize()) { header(); NoLineup(setup.playlists.isNotEmpty()) { select(LIVE_SETUP) } }
            tab == LIVE_ON_NOW -> OnNowPane(nav, channels, header) { select(LIVE_GUIDE) }
            tab == LIVE_GUIDE -> Column(Modifier.fillMaxSize()) { header(); GuidePane(nav, channels) }
            else -> Column(Modifier.fillMaxSize()) { header(); Box(Modifier.padding(horizontal = Thor.PageX).padding(top = 14.dp)) { ChannelsPane(nav, channels) } }
        }
    }
}

@Composable
private fun LiveHeader(tab: Int, onSelect: (Int) -> Unit) {
    val now = rememberNow(15_000L)
    val loading by LiveRepository.loading.collectAsState()
    val failed by LiveRepository.guideFailed.collectAsState()
    val updated by LiveRepository.guideUpdatedAt.collectAsState()
    Row(Modifier.fillMaxWidth().padding(start = Thor.PageX, end = Thor.PageX, top = Thor.PageTop), verticalAlignment = Alignment.CenterVertically) {
        ThorText("Live TV", 34.sp, Color.White, FontWeight.Black)
        Spacer(Modifier.width(28.dp))
        listOf("On now", "Guide", "My channels", "Setup").forEachIndexed { i, label ->
            ThorTab(label, selected = i == tab, accent = LiveLook.Amber, onFocus = { onSelect(i) }) { onSelect(i) }
            Spacer(Modifier.width(10.dp))
        }
        Spacer(Modifier.weight(1f))
        val note = when {
            loading -> "Updating…"
            failed && updated > 0 -> "Guide from ${clockText(updated)}"
            else -> null
        }
        if (note != null) { ThorText(note, 13.sp, LiveLook.Soft); Spacer(Modifier.width(16.dp)) }
        ThorText(clockText(now), 19.sp, Color.White, FontWeight.SemiBold, tabular = true)
    }
}

@Composable
private fun NoLineup(hasPlaylists: Boolean, onSetup: () -> Unit) {
    val loading by LiveRepository.loading.collectAsState()
    val thor by com.nuvio.tv.thor.ThorLinkTv.thorConnected.collectAsState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(120); runCatching { first.requestFocus() } }
    Column(Modifier.fillMaxSize().padding(horizontal = Thor.PageX, vertical = 40.dp)) {
        ThorText(if (loading) "Loading your channels…" else if (hasPlaylists) "Your channels didn't load" else "Add a playlist to start watching", 38.sp, Color.White, FontWeight.Black, lines = 2)
        Spacer(Modifier.height(10.dp))
        ThorText(
            if (hasPlaylists) "The playlist couldn't be reached. Check the TV's connection, then try again." else "Bring an M3U or Xtream playlist from your phone, or copy your whole setup from your AYN Thor.",
            17.sp, LiveLook.Soft, lines = 3, modifier = Modifier.widthIn(max = 560.dp),
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (hasPlaylists) ThorButton("Retry", primary = true, modifier = Modifier.focusRequester(first)) { LiveRepository.refresh() }
            ThorButton("Add playlist", primary = !hasPlaylists, modifier = if (hasPlaylists) Modifier else Modifier.focusRequester(first), onClick = onSetup)
            if (thor) ThorButton("Copy from Thor") { com.nuvio.tv.thor.ThorLinkTv.requestLiveSetup() }
        }
    }
}

// ====================================================================== on now

/** The channel to open on: the last one watched if it's still there, else a favourite, else one with something on. */
private fun startChannel(channels: List<LiveChannel>, now: Long): LiveChannel? =
    LiveRepository.lastChannelKey()?.let { k -> channels.firstOrNull { it.key == k } }
        ?: channels.firstOrNull { LiveRepository.isFavorite(it) }
        ?: channels.firstOrNull { LiveRepository.nowNext(it, now).first != null }
        ?: channels.firstOrNull()

@Composable
private fun OnNowPane(nav: NavHostController, channels: List<LiveChannel>, header: @Composable () -> Unit, onGuide: () -> Unit) {
    val now = rememberNow(15_000L)
    val programs by LiveRepository.programs.collectAsState()
    val setup by LiveRepository.setup.collectAsState()
    val recent by LiveRepository.recent.collectAsState()
    val start = remember(channels) { startChannel(channels, now) }
    var featuredKey by rememberSaveable { mutableStateOf(start?.key) }
    val featured = channels.firstOrNull { it.key == featuredKey } ?: start ?: return
    // What's on now across your channels: favourites, then recent, then the rest. Stable while you browse.
    val minute = now / 60_000L
    val shelf = remember(channels, programs, setup, recent, minute) {
        val score = { c: LiveChannel -> if (LiveRepository.isFavorite(c)) 0 else if (c.key in recent) 1 else 2 }
        channels.filter { LiveRepository.nowNext(it, now).first != null }.sortedBy(score).take(30)
    }
    // Metadata follows focus at once; the art waits 200 ms so racing across cards doesn't load every image.
    var artKey by remember { mutableStateOf(featured.key) }
    LaunchedEffect(featured.key) { delay(200); artKey = featured.key }
    val artChannel = channels.firstOrNull { it.key == artKey } ?: featured
    val watch = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(120); runCatching { watch.requestFocus() } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heroH = maxHeight * 0.56f
        Box(Modifier.fillMaxWidth().height(heroH)) {
            StationArt(artChannel, Modifier.fillMaxSize(), big = true)
            // Keep the subject right: fade the left into the page, and the bottom into the shelf.
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to LiveLook.Bg, 0.36f to LiveLook.Bg.copy(alpha = 0.92f), 0.6f to LiveLook.Bg.copy(alpha = 0.25f), 0.85f to Color.Transparent)))
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to LiveLook.Bg)))
            Column(Modifier.fillMaxSize()) {
                header()
                Hero(nav, featured, shelf, now, watch, onGuide)
            }
        }
        Column(Modifier.fillMaxSize().padding(top = heroH + 4.dp)) {
            ThorText("More on now", 24.sp, Color.White, FontWeight.Bold, modifier = Modifier.padding(horizontal = Thor.PageX))
            Spacer(Modifier.height(10.dp))
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val gap = 14.dp
                val avail = maxWidth - Thor.PageX * 2
                val captions = 48.dp
                // Four whole cards; three if four would be too small to read.
                var columns = 4
                var w = (avail - gap * (columns - 1)) / columns
                if (w < 150.dp) { columns = 3; w = (avail - gap * (columns - 1)) / columns }
                val imgH = minOf(w * 0.56f, (maxHeight - captions - 14.dp).coerceAtLeast(56.dp))
                if (shelf.isEmpty()) {
                    ThorText("Nothing listed on now. Open My channels to pick one.", 16.sp, LiveLook.Soft, modifier = Modifier.padding(horizontal = Thor.PageX))
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(gap), contentPadding = PaddingValues(horizontal = Thor.PageX)) {
                        items(shelf, key = { it.key }) { c ->
                            OnNowCard(c, now, w, imgH, onFocus = { featuredKey = c.key }, onLongClick = { LiveRepository.toggleFavorite(c) }) { playChannel(nav, c, shelf) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hero(nav: NavHostController, c: LiveChannel, shelf: List<LiveChannel>, now: Long, watch: FocusRequester, onGuide: () -> Unit) {
    val (on, next) = LiveRepository.nowNext(c, now)
    val setup by LiveRepository.setup.collectAsState()
    val fav = remember(setup, c.key) { LiveRepository.isFavorite(c) }
    Column(Modifier.padding(start = Thor.PageX, top = 16.dp).widthIn(max = 560.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (on != null) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(LiveLook.Coral))
                Spacer(Modifier.width(8.dp))
                ThorText("ON NOW", 15.sp, LiveLook.Coral, FontWeight.Bold, tracking = 0.6.sp)
                ThorText("   /   ", 15.sp, LiveLook.Soft)
            }
            ThorText("${c.number}", 15.sp, Color.White, FontWeight.Medium, tabular = true)
            Spacer(Modifier.width(10.dp))
            ThorText(c.name, 15.sp, Color.White, FontWeight.Medium)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            on?.title ?: c.name,
            color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, lineHeight = 48.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, letterSpacing = (-0.5).sp,
        )
        if (on != null) {
            on.subtitle?.takeIf { it.isNotBlank() }?.let { ThorText(it, 19.sp, Color.White, FontWeight.Bold) }
            Spacer(Modifier.height(2.dp))
            ThorText(listOfNotNull(LiveTimes.range(on.startMs, on.endMs, now), on.category?.takeIf { it.isNotBlank() }).joinToString("   ·   "), 16.sp, LiveLook.Soft)
            Spacer(Modifier.height(10.dp))
            val progress = LiveGuidePolicy.progress(LiveGuidePolicy.Listing(on.startMs, on.endMs), now)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (progress != null) {
                    Box(Modifier.width(240.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.2f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(LiveLook.Amber))
                    }
                    Spacer(Modifier.width(14.dp))
                }
                ThorText("${LiveTimes.minutesLeft(on.endMs, now)} min left", 15.sp, Color.White, FontWeight.Medium, tabular = true)
                if (next != null) ThorText("   ·   Next ${LiveTimes.label(next.startMs, now)}  ${next.title}", 15.sp, LiveLook.Soft, modifier = Modifier.weight(1f, fill = false))
            }
        } else {
            // No schedule for this channel: say so, and invent no times.
            ThorText("Guide unavailable for this channel", 16.sp, LiveLook.Soft)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ThorButton("Watch live", icon = Icons.Default.PlayArrow, primary = true, modifier = Modifier.focusRequester(watch)) { playChannel(nav, c, shelf) }
            if (on != null) ThorButton("Guide", onClick = onGuide)
            ThorButton(
                "Favourite", icon = if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, quiet = true,
                state = if (fav) "In your favourites" else "Not in your favourites",
            ) { LiveRepository.toggleFavorite(c) }
        }
    }
}

/** A channel's picture: its logo over a tint of its own colour, or its name set as a station wordmark. */
@Composable
private fun StationArt(c: LiveChannel, modifier: Modifier, big: Boolean = false) {
    val tint = Thor.colorFor(c.name)
    var logoOk by remember(c.logo) { mutableStateOf(c.logo != null) }
    Box(
        modifier.background(Brush.radialGradient(listOf(tint.copy(alpha = if (big) 0.55f else 0.75f), Color(0xFF151A29)), radius = if (big) 1400f else 520f)),
        contentAlignment = if (big) Alignment.CenterEnd else Alignment.Center,
    ) {
        Box(
            if (big) Modifier.fillMaxHeight().fillMaxWidth(0.5f).padding(vertical = 52.dp, horizontal = 60.dp) else Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (c.logo != null && logoOk) ThorArt(c.logo, Modifier.fillMaxSize(), fit = true, onState = { logoOk = it })
            else Wordmark(c.name, if (big) 52.sp else 22.sp)
        }
    }
}

/** The station's name, set big and slanted: what shows when there's no logo. */
@Composable
private fun Wordmark(name: String, size: TextUnit) {
    val words = name.uppercase().split(' ').filter { it.isNotBlank() }
    val split = maxOf(1, (words.size + 1) / 2)
    val top = words.take(split).joinToString(" ")
    val bottom = words.drop(split).joinToString(" ")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(top, color = Color.White, fontSize = size, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = size)
        if (bottom.isNotBlank()) Text(bottom, color = LiveLook.Amber, fontSize = size * 0.34f, fontWeight = FontWeight.Bold, letterSpacing = (size.value * 0.08f).sp, maxLines = 1)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OnNowCard(c: LiveChannel, now: Long, width: Dp, imgH: Dp, onFocus: () -> Unit, onLongClick: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val (on, _) = LiveRepository.nowNext(c, now)
    Column(Modifier.width(width)) {
        Box(
            Modifier.fillMaxWidth().height(imgH)
                .scale(if (focused) 1.03f else 1f)
                .clip(Thor.Cut)
                .border(if (focused) 3.dp else 0.dp, if (focused) LiveLook.Ivory else Color.Transparent, Thor.Cut)
                .onFocusChanged { if (focused != it.isFocused) { focused = it.isFocused; if (it.isFocused) onFocus() } }
                .semantics { role = Role.Button; contentDescription = "${c.number} ${c.name}, ${on?.title ?: "no guide"}" }
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        ) {
            StationArt(c, Modifier.fillMaxSize())
            ThorText(
                "${c.number}", 14.sp, Color.White, FontWeight.Bold, tabular = true,
                modifier = Modifier.padding(8.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
            val f = on?.let { LiveGuidePolicy.progress(LiveGuidePolicy.Listing(it.startMs, it.endMs), now) }
            if (f != null) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.4f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(LiveLook.Amber))
            }
        }
        Spacer(Modifier.height(6.dp))
        ThorText(on?.title ?: c.name, 17.sp, if (focused) LiveLook.Ivory else Color.White, FontWeight.Bold)
        ThorText(c.name, 14.sp, LiveLook.Soft)
    }
}

// ====================================================================== guide

private const val DP_PER_MIN = 6f
private val ROW_H = 50.dp
private val CHANNEL_W = 232.dp

/** What OK opened in the guide: a listing's details (later, or over). */
private data class GuideDetails(val channel: LiveChannel, val program: LiveProgram)

@Composable
private fun GuidePane(nav: NavHostController, channels: List<LiveChannel>) {
    val programs by LiveRepository.programs.collectAsState()
    val reminders by LiveReminders.book.collectAsState()
    val playing by LiveZap.current.collectAsState()
    val now = rememberNow(30_000L)
    val scope = rememberCoroutineScope()
    val window = remember(programs, now / 1_800_000L) { LiveGuideLayout.window(now, LiveRepository.guideHorizon()) }
    val from = window.first
    val to = window.second
    val totalWidth = ((to - from) / 60_000f * DP_PER_MIN).dp
    val hScroll = rememberScrollState()
    val list = rememberLazyListState()
    val cellsFor = remember(programs, from, to) {
        val cache = HashMap<String, List<GuideCell>>()
        val fn: (LiveChannel) -> List<GuideCell> = { c ->
            cache.getOrPut(c.key) { LiveGuideLayout.row(programs[c.key].orEmpty().map { LiveGuidePolicy.Listing(it.startMs, it.endMs) }, from, to) }
        }
        fn
    }
    // The focused channel, the focused cell (by start) and the time cursor are kept apart, and saved for Back.
    var focusKey by rememberSaveable { mutableStateOf<String?>(null) }
    var focusStart by rememberSaveable { mutableLongStateOf(-1L) }
    var anchor by rememberSaveable { mutableLongStateOf(now) }
    var vertical by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf<GuideDetails?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val requesters = remember { HashMap<String, FocusRequester>() }
    val req: (String) -> FocusRequester = { id -> requesters.getOrPut(id) { FocusRequester() } }

    /** Focus the cell holding [at] in row [row], scrolling it into view first if it isn't laid out. */
    val focusAt: (Int, Long, Boolean) -> Unit = focusAt@{ row, at, keep ->
        val c = channels.getOrNull(row) ?: return@focusAt
        val cells = cellsFor(c)
        val cell = LiveGuideLayout.landing(cells, at)?.let { cells[it] } ?: return@focusAt
        vertical = keep
        val id = "${c.key}@${cell.startMs}"
        val visible = list.layoutInfo.visibleItemsInfo.any { it.index == row }
        if (!(visible && runCatching { req(id).requestFocus() }.isSuccess)) {
            scope.launch { list.scrollToItem((row - 2).coerceAtLeast(0)); pending = id }
        }
    }
    LaunchedEffect(pending) {
        val id = pending ?: return@LaunchedEffect
        repeat(8) { delay(24); if (runCatching { req(id).requestFocus() }.isSuccess) { pending = null; return@LaunchedEffect } }
        pending = null
    }
    // First focus: where you were, else the channel playing (or last watched) at now.
    LaunchedEffect(Unit) {
        val k = focusKey ?: playing?.key ?: LiveRepository.lastChannelKey()
        val row = channels.indexOfFirst { it.key == k }.coerceAtLeast(0)
        list.scrollToItem((row - 2).coerceAtLeast(0))
        delay(60)
        focusAt(row, if (focusStart >= from) focusStart else LiveClock.now(), true)
    }
    val jumpToNow = {
        anchor = LiveClock.now()
        scope.launch { hScroll.animateScrollTo(0) }
        focusAt(channels.indexOfFirst { it.key == focusKey }.coerceAtLeast(0), anchor, true)
    }
    val focusedChannel = channels.firstOrNull { it.key == focusKey }
    val focusedCell = focusedChannel?.let { c -> cellsFor(c).firstOrNull { it.startMs == focusStart } }
    val focusedProgram = if (focusedChannel != null && focusedCell != null) programs[focusedChannel.key]?.getOrNull(focusedCell.index) else null
    // Back goes to now first, then out of the guide.
    BackHandler(enabled = details == null && focusedCell != null && !focusedCell.contains(LiveClock.now())) { jumpToNow() }

    val activate: (LiveChannel, GuideCell) -> Unit = activate@{ c, cell ->
        val t = LiveClock.now()
        val alreadyPlaying = LiveZap.current.value?.key == c.key
        if (cell.gap) {
            // Nothing listed: the channel itself when the gap is now; otherwise just say so.
            if (cell.contains(t)) watchOrReturn(nav, c, channels, LiveGuidePolicy.channel(alreadyPlaying)) else note = "Nothing listed for ${c.name} then."
            return@activate
        }
        // Re-read the listing by identity at the moment of OK: the guide may have changed under the focus.
        val shown = programs[c.key]?.getOrNull(cell.index)
        val fresh = shown?.let { s -> LiveRepository.programs.value[c.key]?.firstOrNull { it.startMs == s.startMs && it.title == s.title } }
        when (LiveGuidePolicy.program(fresh?.let { LiveGuidePolicy.Listing(it.startMs, it.endMs) }, t, alreadyPlaying)) {
            LiveGuidePolicy.Action.WATCH_LIVE -> watchOrReturn(nav, c, channels, LiveGuidePolicy.Action.WATCH_LIVE)
            LiveGuidePolicy.Action.RETURN_TO_PLAYER -> watchOrReturn(nav, c, channels, LiveGuidePolicy.Action.RETURN_TO_PLAYER)
            LiveGuidePolicy.Action.FUTURE_DETAILS, LiveGuidePolicy.Action.PAST_DETAILS -> details = GuideDetails(c, fresh!!)
            LiveGuidePolicy.Action.REFRESH_SELECTION -> {
                note = "The guide changed: that listing is gone."
                focusAt(channels.indexOf(c), anchor, true) // the nearest cell; nothing tunes
            }
        }
        Unit
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = Thor.PageX)) {
            // Before anything has focus: what's on the channel playing (or last watched).
            val infoChannel = focusedChannel ?: channels.firstOrNull { it.key == (playing?.key ?: LiveRepository.lastChannelKey()) } ?: channels.firstOrNull()
            val infoCell = focusedCell ?: infoChannel?.let { c -> cellsFor(c).firstOrNull { it.contains(now) } }
            val infoProgram = focusedProgram ?: if (infoChannel != null && infoCell != null) programs[infoChannel.key]?.getOrNull(infoCell.index) else null
            GuideInfo(infoChannel, infoProgram, infoCell, playing?.key, now)
            // The time scale: fixed while rows scroll vertically, moved with them sideways.
            Row(Modifier.height(38.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(CHANNEL_W)) { NowChip { jumpToNow() } }
                Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(hScroll, enabled = false)) {
                    Box(Modifier.width(totalWidth).fillMaxHeight()) {
                        var t = from
                        while (t < to) {
                            ThorText(LiveTimes.label(t, now), 13.sp, LiveLook.Soft, FontWeight.Bold, modifier = Modifier.align(Alignment.CenterStart).offset(x = ((t - from) / 60_000f * DP_PER_MIN).dp + 6.dp))
                            t += 1_800_000L
                        }
                        Box(Modifier.align(Alignment.BottomStart).offset(x = ((now - from) / 60_000f * DP_PER_MIN).dp - 4.dp).size(9.dp).clip(CircleShape).background(LiveLook.Amber))
                    }
                }
            }
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).onPreviewKeyEvent { e ->
                    val k = e.nativeKeyEvent
                    if (k.action != KeyEvent.ACTION_DOWN || details != null) return@onPreviewKeyEvent false
                    val row = channels.indexOfFirst { it.key == focusKey }
                    if (row < 0) return@onPreviewKeyEvent false
                    when (k.keyCode) {
                        // Up and Down keep the same instant, even across a long game.
                        KeyEvent.KEYCODE_DPAD_UP -> if (row == 0) false else { focusAt(row - 1, anchor, true); true }
                        KeyEvent.KEYCODE_DPAD_DOWN -> { if (row < channels.lastIndex) focusAt(row + 1, anchor, true); true }
                        else -> false
                    }
                },
            ) {
                itemsIndexed(channels, key = { _, c -> c.key }) { _, c ->
                    Row(Modifier.height(ROW_H), verticalAlignment = Alignment.CenterVertically) {
                        ChannelCell(c, playing?.key == c.key)
                        GuideRow(
                            c, programs[c.key].orEmpty(), cellsFor(c), from, totalWidth, hScroll, now, reminders, req,
                            onFocus = { cell ->
                                focusKey = c.key
                                focusStart = cell.startMs
                                val t = LiveClock.now()
                                anchor = if (vertical) LiveGuideLayout.keepAnchor(anchor, cell, t) else LiveGuideLayout.anchorFor(cell, t)
                                vertical = false
                                note = null
                            },
                            onClick = { cell -> activate(c, cell) },
                        )
                    }
                }
            }
            GuideFooter(focusedChannel, focusedProgram, focusedCell, playing?.key, now, note)
        }
        details?.let { d ->
            GuideDetailsDialog(nav, d, channels, onClose = {
                details = null
                pending = "${d.channel.key}@$focusStart" // back to the listing you were on
            })
        }
    }
}

private fun watchOrReturn(nav: NavHostController, c: LiveChannel, list: List<LiveChannel>, action: LiveGuidePolicy.Action) {
    if (action == LiveGuidePolicy.Action.RETURN_TO_PLAYER && nav.previousBackStackEntry?.destination?.route == Screen.Player.route) nav.popBackStack()
    else playChannel(nav, c, list)
}

@Composable
private fun GuideInfo(c: LiveChannel?, p: LiveProgram?, cell: GuideCell?, playingKey: String?, now: Long) {
    Row(Modifier.fillMaxWidth().height(112.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (c != null) {
                val state = when {
                    p == null -> if (cell?.contains(now) == true) "No listing" else "Nothing listed"
                    p.endMs <= now -> "Ended"
                    p.startMs > now -> "In ${LiveTimes.minutesLeft(p.startMs, now)} min"
                    playingKey == c.key -> "Playing"
                    else -> "On now"
                }
                ThorText("${state.uppercase()}   /   ${c.number}   ${c.name}", 13.sp, LiveLook.Amber, FontWeight.Bold, tracking = 0.8.sp)
                Spacer(Modifier.height(4.dp))
                ThorText(p?.title ?: c.name, 32.sp, Color.White, FontWeight.Black)
                val meta = if (p != null) listOfNotNull(
                    LiveTimes.range(p.startMs, p.endMs, now),
                    p.subtitle?.takeIf { it.isNotBlank() } ?: p.category?.takeIf { it.isNotBlank() },
                    if (p.startMs <= now && now < p.endMs) "${LiveTimes.minutesLeft(p.endMs, now)} min left" else null,
                ).joinToString("   ·   ") else "No guide for this time. OK watches the channel when it's now."
                ThorText(meta, 15.sp, LiveLook.Soft)
                p?.description?.takeIf { it.isNotBlank() }?.let { ThorText(it, 13.sp, LiveLook.Dim) }
            }
        }
        if (c != null) Box(Modifier.width(210.dp).height(92.dp).clip(Thor.Cut)) { StationArt(c, Modifier.fillMaxSize()) }
    }
}

@Composable
private fun ChannelCell(c: LiveChannel, tuned: Boolean) {
    Row(Modifier.width(CHANNEL_W).fillMaxHeight().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ThorText("${c.number}", 14.sp, LiveLook.Dim, tabular = true, modifier = Modifier.width(40.dp))
        Box(Modifier.size(42.dp, 34.dp).clip(RoundedCornerShape(7.dp)).background(Brush.linearGradient(listOf(Thor.colorFor(c.name), Color(0xFF151A29)))), contentAlignment = Alignment.Center) {
            if (c.logo != null) AsyncImage(c.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
            else ThorText(com.nuvio.tv.thor.ui.redesign.initialsOf(c.name), 12.sp, Color.White, FontWeight.Black)
        }
        Spacer(Modifier.width(10.dp))
        ThorText(c.name, 15.sp, Color.White, FontWeight.Bold, modifier = Modifier.weight(1f))
        if (tuned) Box(Modifier.size(width = 12.dp, height = 14.dp).background(Brush.verticalGradient(listOf(LiveLook.Amber, LiveLook.Coral))).semantics { contentDescription = "Playing" })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GuideRow(
    c: LiveChannel,
    list: List<LiveProgram>,
    cells: List<GuideCell>,
    from: Long,
    totalWidth: Dp,
    scroll: ScrollState,
    now: Long,
    reminders: ReminderBook,
    req: (String) -> FocusRequester,
    onFocus: (GuideCell) -> Unit,
    onClick: (GuideCell) -> Unit,
) {
    val profile = ActiveProfile.id.toString()
    Box(Modifier.fillMaxHeight().horizontalScroll(scroll)) {
        Box(Modifier.width(totalWidth).fillMaxHeight()) {
            // The now line runs under the listings, showing between the rows.
            Box(Modifier.offset(x = ((now - from) / 60_000f * DP_PER_MIN).dp).width(2.dp).fillMaxHeight().background(LiveLook.Amber.copy(alpha = 0.9f)))
            cells.forEach { cell -> androidx.compose.runtime.key(cell.startMs) {
                val p = list.getOrNull(cell.index)
                val x = ((cell.startMs - from) / 60_000f * DP_PER_MIN).dp
                val w = ((cell.endMs - cell.startMs) / 60_000f * DP_PER_MIN).dp - 5.dp
                val live = cell.contains(now)
                val past = cell.endMs <= now
                val saved = p != null && reminders.has(profile, c.key, p.title, p.startMs)
                var focused by remember { mutableStateOf(false) }
                val bg = when {
                    focused -> Color(0xFFFFEBC6)
                    cell.gap -> Color.White.copy(alpha = 0.025f)
                    live -> LiveLook.CellNow
                    past -> LiveLook.CellPast
                    else -> LiveLook.Cell
                }
                Box(
                    Modifier.align(Alignment.CenterStart).offset(x = x).width(w.coerceAtLeast(10.dp)).height(ROW_H - 7.dp)
                        .focusRequester(req("${c.key}@${cell.startMs}"))
                        .clip(RoundedCornerShape(7.dp))
                        .background(bg)
                        .onFocusChanged { if (focused != it.isFocused) { focused = it.isFocused; if (it.isFocused) onFocus(cell) } }
                        .semantics {
                            role = Role.Button
                            contentDescription = "${c.name}, " + (p?.let { LiveTimes.label(it.startMs, now) + " " + it.title } ?: "no listing")
                            if (saved) stateDescription = "Reminder set"
                        }
                        .combinedClickable(onClick = { onClick(cell) })
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val text = p?.title ?: if (list.isEmpty()) "No guide  ·  OK to watch" else "No listing"
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ThorText(
                            text, 15.sp,
                            when { focused -> Color(0xFF111820); cell.gap || past -> LiveLook.Dim; else -> Color.White },
                            if (focused || live) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f, fill = false),
                        )
                        if (saved) ThorText(" ✓", 15.sp, if (focused) Color(0xFF80430F) else LiveLook.Amber, FontWeight.Bold)
                    }
                }
            } }
        }
    }
}

@Composable
private fun GuideFooter(c: LiveChannel?, p: LiveProgram?, cell: GuideCell?, playingKey: String?, now: Long, note: String?) {
    val profile = ActiveProfile.id.toString()
    val reminders by LiveReminders.book.collectAsState()
    val prompt = when {
        c == null || cell == null -> null
        p == null -> if (cell.contains(now)) "Watch channel" else null
        p.startMs > now -> if (reminders.has(profile, c.key, p.title, p.startMs)) "Details · Cancel reminder" else "Details · Remind me"
        p.endMs <= now -> "Find next airing"
        playingKey == c.key -> "Keep watching"
        else -> "Switch channel"
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        KeyCap("← ↑ ↓ →"); ThorText("Browse", 14.sp, LiveLook.Soft)
        Spacer(Modifier.weight(1f))
        if (note != null) ThorText(note, 14.sp, LiveLook.Ivory, FontWeight.Bold)
        else if (prompt != null) { KeyCap("OK"); ThorText(prompt, 14.sp, Color(0xFFFFDFAA)) }
        Spacer(Modifier.weight(1f))
        KeyCap("Back"); ThorText("Jump to now", 14.sp, LiveLook.Soft)
    }
}

/** A small "Jump to now" control that fits the time scale. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NowChip(onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    ThorText(
        "Jump to now", 14.sp, if (focused) Color(0xFF111820) else LiveLook.Amber, FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (focused) LiveLook.Ivory else Color.White.copy(alpha = 0.06f))
            .onFocusChanged { focused = it.isFocused }
            .semantics { role = Role.Button }
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
private fun KeyCap(label: String) {
    ThorText(
        label, 13.sp, Color(0xFFFFF4DF), FontWeight.Bold,
        modifier = Modifier.padding(end = 8.dp).border(1.dp, Color(0xFF657288), RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun GuideDetailsDialog(nav: NavHostController, d: GuideDetails, channels: List<LiveChannel>, onClose: () -> Unit) {
    val now = LiveClock.now()
    val c = d.channel
    val p = d.program
    val reminders by LiveReminders.book.collectAsState()
    val profile = ActiveProfile.id.toString()
    val future = p.startMs > now
    var next by remember { mutableStateOf<Pair<LiveChannel, LiveProgram>?>(null) }
    var searched by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.66f)), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 620.dp).clip(Thor.Soft).background(Color(0xFF101826)).border(1.dp, LiveLook.Line, Thor.Soft).padding(26.dp)) {
            ThorText(
                if (future) "STARTS ${LiveTimes.label(p.startMs, now).uppercase()}   ·   IN ${LiveTimes.minutesLeft(p.startMs, now)} MIN" else "ENDED ${LiveTimes.label(p.endMs, now).uppercase()}",
                13.sp, LiveLook.Amber, FontWeight.Bold, tracking = 0.8.sp,
            )
            Spacer(Modifier.height(6.dp))
            ThorText(p.title, 30.sp, Color.White, FontWeight.Black, lines = 2)
            p.subtitle?.takeIf { it.isNotBlank() }?.let { ThorText(it, 17.sp, Color.White, FontWeight.Bold) }
            ThorText("${LiveTimes.range(p.startMs, p.endMs, now)}   ·   ${c.number} ${c.name}", 15.sp, LiveLook.Soft)
            p.description?.takeIf { it.isNotBlank() }?.let { Spacer(Modifier.height(8.dp)); ThorText(it, 14.sp, LiveLook.Dim, lines = 4) }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (future) {
                    val set = reminders.has(profile, c.key, p.title, p.startMs)
                    ThorButton(if (set) "Cancel reminder" else "Remind me", primary = true, modifier = Modifier.focusRequester(first)) { LiveReminders.toggle(c, p) }
                } else {
                    ThorButton("Find next airing", primary = true, modifier = Modifier.focusRequester(first)) {
                        next = LiveRepository.nextAiring(p.title, p.subtitle, LiveClock.now())
                        searched = true
                    }
                }
                // Watching the channel now is its own, explicit choice: OK on a later listing never tunes early.
                ThorButton("Watch channel now") { onClose(); playChannel(nav, c, channels) }
                ThorButton("Close", quiet = true, onClick = onClose)
            }
            if (future) {
                Spacer(Modifier.height(12.dp))
                ThorText("Reminders appear on screen while Nuvio is open. They never switch the channel or interrupt what you're watching.", 13.sp, LiveLook.Dim, lines = 2)
            }
            if (searched) {
                Spacer(Modifier.height(14.dp))
                val n = next
                if (n != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ThorText("Next: ${LiveTimes.label(n.second.startMs, now)} on ${n.first.number} ${n.first.name}", 16.sp, Color.White, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        val set = reminders.has(profile, n.first.key, n.second.title, n.second.startMs)
                        ThorButton(if (set) "Cancel reminder" else "Remind me") { LiveReminders.toggle(n.first, n.second) }
                    }
                } else {
                    val horizon = LiveRepository.guideHorizon()
                    ThorText("No later airing in the guide" + (horizon?.let { " (it runs to ${LiveTimes.label(it, now)})" } ?: "") + ".", 16.sp, LiveLook.Soft, lines = 2)
                }
            }
        }
    }
}

// ====================================================================== my channels

@Composable
private fun ChannelsPane(nav: NavHostController, channels: List<LiveChannel>) {
    val recent by LiveRepository.recent.collectAsState()
    val setup by LiveRepository.setup.collectAsState()
    val now = rememberNow()
    val groups = remember(channels) { channels.map { it.group }.distinct() }
    val special = listOf("Favorites", "Recent", "All channels")
    var group by rememberSaveable { mutableStateOf(if (setup.favorites.isNotEmpty()) "Favorites" else "All channels") }
    var query by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf<LiveChannel?>(null) }
    val list = remember(channels, group, setup, recent, query) {
        val q = LiveRepository.norm(query)
        if (q.isNotBlank()) channels.filter { c -> LiveRepository.norm(c.name).contains(q) || LiveRepository.nowNext(c, now).first?.title?.let { LiveRepository.norm(it).contains(q) } == true }
        else when (group) {
            "Favorites" -> channels.filter { LiveRepository.isFavorite(it) }
            "Recent" -> recent.mapNotNull { k -> channels.firstOrNull { it.key == k } }
            "All channels" -> channels
            else -> channels.filter { it.group == group }
        }
    }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(230.dp).fillMaxHeight()) {
            SearchField(query) { query = it }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(special + groups) { g ->
                    FocusBox(Modifier.fillMaxWidth(), selected = g == group && query.isBlank(), onFocus = { group = g; query = "" }, onClick = { group = g; query = "" }) { f ->
                        Text(g, color = if (f || g == group) Color.White else Muted, fontSize = 15.sp, fontWeight = if (g == group) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                    }
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (list.isEmpty()) item {
                Text(
                    when {
                        query.isNotBlank() -> "No channel matches “$query”."
                        group == "Favorites" -> "No favourites yet: hold OK on a channel to add it."
                        else -> "Nothing here yet."
                    },
                    color = Muted, fontSize = 15.sp, modifier = Modifier.padding(16.dp),
                )
            }
            items(list, key = { it.key }) { c ->
                val current = LiveRepository.nowNext(c, now).first
                FocusBox(
                    Modifier.fillMaxWidth(),
                    onFocus = { focused = c },
                    onLongClick = { LiveRepository.toggleFavorite(c) },
                    onClick = { playChannel(nav, c, list) },
                ) { f ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                        Text("${c.number}", color = Muted, fontSize = 14.sp, modifier = Modifier.width(44.dp))
                        Logo(c, 64.dp, 40.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                if (LiveRepository.isFavorite(c)) Text("  ★", color = Gold, fontSize = 14.sp)
                            }
                            if (current != null) {
                                Text(current.title, color = if (f) Color.White else Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Progress(current, now)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        // What's on the focused channel.
        Column(Modifier.width(270.dp).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Card).padding(18.dp)) {
            val c = focused
            if (c == null) {
                Text("Pick a channel", color = Muted, fontSize = 15.sp)
                Text("OK watches it · hold OK to add it to your favourites", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            } else {
                val (current, next) = LiveRepository.nowNext(c, now)
                Logo(c, 120.dp, 68.dp)
                Spacer(Modifier.height(12.dp))
                Text(c.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(c.group + " · " + c.playlist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(14.dp))
                if (current != null) {
                    Text("NOW · ${clockText(current.startMs)} – ${clockText(current.endMs)}", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(current.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    current.subtitle?.let { Text(it, color = Muted, fontSize = 13.sp) }
                    Progress(current, now)
                    current.description?.let { Text(it, color = Muted, fontSize = 13.sp, maxLines = 7, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp)) }
                } else {
                    Text("No guide for this channel", color = Muted, fontSize = 13.sp)
                }
                if (next != null) {
                    Spacer(Modifier.height(12.dp))
                    Text("NEXT · ${clockText(next.startMs)}", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(next.title, color = Color.White, fontSize = 14.sp)
                }
            }
        }
    }
}

/** A search box for the channel list: OK opens the TV keyboard. */
@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (focused) Color.White.copy(alpha = 0.16f) else Card)
            .border(2.dp, if (focused) Gold else Color.Transparent, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        BasicTextField(
            value = query, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
            cursorBrush = SolidColor(Gold),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "Search channels" },
            decorationBox = { inner ->
                if (query.isEmpty()) Text("Search channels", color = Muted, fontSize = 15.sp)
                inner()
            },
        )
    }
}

@Composable
internal fun Logo(c: LiveChannel, w: Dp, h: Dp) {
    Box(Modifier.size(w, h).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
        if (c.logo != null) AsyncImage(c.logo, contentDescription = c.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
        else Text(c.name.take(3).uppercase(), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Progress(p: LiveProgram, now: Long) {
    val f = LiveGuidePolicy.progress(LiveGuidePolicy.Listing(p.startMs, p.endMs), now) ?: return
    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))) {
        Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Gold))
    }
}

// ====================================================================== setup

/** Where a link points, without its path, query or login: playlist links often carry credentials. */
internal fun hostOnly(url: String): String =
    runCatching { java.net.URI(url.trim().let { if (it.contains("://")) it else "http://$it" }).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: "link saved"

@Composable
private fun LiveSetupPane() {
    val setup by LiveRepository.setup.collectAsState()
    val failed by LiveRepository.channelsFailed.collectAsState()
    val url = remember { com.nuvio.tv.thor.chat.PhoneChatServer.url()?.replace("/?k=", "/live?k=") }
    val qr = remember(url) { url?.let { runCatching { com.nuvio.tv.core.qr.QrCodeGenerator.generate(it, 360, 1).asImageBitmap() }.getOrNull() } }
    val thor by com.nuvio.tv.thor.ThorLinkTv.thorConnected.collectAsState()
    Row(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Playlists", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            if (failed) item { Text("Your playlists couldn't be loaded just now. The channels you had are kept.", color = LiveLook.Coral, fontSize = 14.sp) }
            if (setup.playlists.isEmpty()) item { Text("None yet. Add one from your phone or copy your setup from your AYN Thor.", color = Muted, fontSize = 14.sp) }
            items(setup.playlists, key = { it.id }) { p ->
                FocusBox(Modifier.fillMaxWidth(), onClick = {}, onLongClick = { LiveRepository.removePlaylist(p.id) }) {
                    Column(Modifier.padding(14.dp)) {
                        Text(p.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        // Only the host: links and logins stay private.
                        Text(if (p.isXtream) "Xtream · ${hostOnly(p.server)}" else "M3U · ${hostOnly(p.url)}", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Hold OK to remove", color = Muted.copy(alpha = 0.6f), fontSize = 11.sp)
                    }
                }
            }
            item { Text("Guides (XMLTV)", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp)) }
            item { Text("Xtream logins and playlists that name a guide bring theirs automatically.", color = Muted, fontSize = 13.sp) }
            items(setup.epgUrls) { u ->
                FocusBox(Modifier.fillMaxWidth(), onClick = {}, onLongClick = { LiveRepository.removeEpg(u) }) {
                    Text("Guide · ${hostOnly(u)}   (hold OK to remove)", color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(14.dp))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
                    Button("Refresh now") { LiveRepository.refresh() }
                    Button(if (thor) "Copy setup from my Thor" else "Copy from my Thor (connect it first)", enabled = thor) {
                        com.nuvio.tv.thor.ThorLinkTv.requestLiveSetup()
                    }
                }
            }
        }
        Spacer(Modifier.width(24.dp))
        Column(Modifier.width(320.dp).clip(RoundedCornerShape(18.dp)).background(Card).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Add from your phone", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            if (qr != null) Image(qr, contentDescription = null, modifier = Modifier.size(200.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(6.dp))
            Spacer(Modifier.height(10.dp))
            Text(
                if (qr != null) "Scan with your phone (same Wi-Fi) to type in an M3U link, an Xtream login or a guide link." else "Connect the TV to Wi-Fi to add from your phone.",
                color = Muted, fontSize = 13.sp,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "From your AYN Thor: open its cast list and pick this TV, then press Copy setup from my Thor here. It brings your playlists, guides and favourites.",
                color = Muted, fontSize = 12.sp,
            )
        }
    }
}

@Composable
internal fun Button(label: String, enabled: Boolean = true, primary: Boolean = false, onClick: () -> Unit) {
    FocusBox(shape = RoundedCornerShape(50), onClick = { if (enabled) onClick() }) { f ->
        Text(
            label,
            color = if (!enabled) Muted.copy(alpha = 0.5f) else if (primary && !f) Ink else Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.background(if (primary && !f) Gold else Color.White.copy(alpha = 0.08f)).padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}
