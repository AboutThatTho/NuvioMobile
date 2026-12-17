package com.nuvio.tv.thor.live.before

// The Live TV screen as it was before the redesign, kept only to take "before" screenshots.
import com.nuvio.tv.thor.live.LiveChannel
import com.nuvio.tv.thor.live.LiveProgram
import com.nuvio.tv.thor.live.LiveRepository
import com.nuvio.tv.thor.live.LiveZap
import com.nuvio.tv.thor.live.LiveClock

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private val Gold = Color(0xFFF5C451)
private val Ink = Color(0xFF0E1014)
private val Card = Color(0xFF1A1D24)
private val Muted = Color(0xFFB4BAC4)

private fun clockText(ms: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))

/** Plays a Live TV channel in Nuvio's player. */
private fun playChannel(nav: NavHostController, c: LiveChannel, list: List<LiveChannel> = emptyList()) {
    LiveZap.started(c, list)
    nav.navigate(channelRoute(c))
}

/** The player route for a channel. */
private fun channelRoute(c: LiveChannel): String {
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
private fun rememberNow(step: Long = 30_000L): Long {
    var now by remember { mutableLongStateOf(LiveClock.now()) }
    LaunchedEffect(step) { while (true) { delay(step); now = LiveClock.now() } }
    return now
}

@Composable
private fun FocusBox(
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
private fun Tabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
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

/** Live TV: channels with what's on now, a full guide, and the setup. Built for the remote. */
@Composable
fun LiveTvScreenBefore(nav: NavHostController, startTab: Int? = null) {
    val channels by LiveRepository.channels.collectAsState()
    val status by LiveRepository.status.collectAsState()
    val loading by LiveRepository.loading.collectAsState()
    var tab by rememberSaveable { mutableStateOf(startTab ?: if (LiveRepository.setup.value.playlists.isEmpty()) 2 else 0) }
    Column(Modifier.fillMaxSize().background(Ink).padding(start = 32.dp, end = 32.dp, top = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Live TV", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(28.dp))
            Tabs(listOf("Channels", "Guide", "Setup"), tab) { tab = it }
            Spacer(Modifier.weight(1f))
            Text((if (loading) "Updating · " else "") + status, color = Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(16.dp))
        when {
            tab == 2 -> LiveSetupPane()
            channels.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (loading) "Loading your channels…" else "No channels yet. Add a playlist in Setup.", color = Muted, fontSize = 18.sp)
            }
            tab == 0 -> ChannelsPane(nav, channels)
            else -> GuidePane(nav, channels)
        }
    }
}

// ====================================================================== channels

@Composable
private fun ChannelsPane(nav: NavHostController, channels: List<LiveChannel>) {
    val recent by LiveRepository.recent.collectAsState()
    val setup by LiveRepository.setup.collectAsState()
    val now = rememberNow()
    val groups = remember(channels) { channels.map { it.group }.distinct() }
    val special = listOf("Favorites", "Recent", "All channels")
    var group by rememberSaveable { mutableStateOf(if (setup.favorites.isNotEmpty()) "Favorites" else "All channels") }
    var focused by remember { mutableStateOf<LiveChannel?>(null) }
    val list = remember(channels, group, setup, recent) {
        when (group) {
            "Favorites" -> channels.filter { LiveRepository.isFavorite(it) }
            "Recent" -> recent.mapNotNull { k -> channels.firstOrNull { it.key == k } }
            "All channels" -> channels
            else -> channels.filter { it.group == group }
        }
    }
    Row(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.width(230.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(special + groups) { g ->
                FocusBox(Modifier.fillMaxWidth(), selected = g == group, onFocus = { group = g }, onClick = { group = g }) { f ->
                    Text(g, color = if (f || g == group) Color.White else Muted, fontSize = 15.sp, fontWeight = if (g == group) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (list.isEmpty()) item {
                Text(if (group == "Favorites") "No favourites yet: hold OK on a channel to add it." else "Nothing here yet.", color = Muted, fontSize = 15.sp, modifier = Modifier.padding(16.dp))
            }
            items(list, key = { it.key }) { c ->
                val (current, next) = LiveRepository.nowNext(c, now)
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
                        if (next != null) {
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.width(200.dp)) {
                                Text("Next · ${clockText(next.startMs)}", color = Muted, fontSize = 12.sp)
                                Text(next.title, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        // What's on the focused channel.
        Column(Modifier.width(300.dp).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Card).padding(18.dp)) {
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

@Composable
private fun Logo(c: LiveChannel, w: Dp, h: Dp) {
    Box(Modifier.size(w, h).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
        if (c.logo != null) AsyncImage(c.logo, contentDescription = c.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
        else Text(c.name.take(3).uppercase(), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Progress(p: LiveProgram, now: Long) {
    val f = ((now - p.startMs).toFloat() / (p.endMs - p.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))) {
        Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Gold))
    }
}

// ====================================================================== guide

private const val DP_PER_MIN = 5f

@Composable
private fun GuidePane(nav: NavHostController, channels: List<LiveChannel>) {
    val programs by LiveRepository.programs.collectAsState()
    val now = rememberNow()
    val start = remember { (LiveClock.now() / 1_800_000L) * 1_800_000L - 1_800_000L }
    val hours = 12
    val end = start + hours * 3_600_000L
    val scroll = rememberScrollState()
    var focus by remember { mutableStateOf<Pair<LiveChannel, LiveProgram?>?>(null) }
    val totalWidth = (hours * 60 * DP_PER_MIN).dp
    Column(Modifier.fillMaxSize()) {
        // What's focused.
        Row(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(16.dp)).background(Card).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            val f = focus
            if (f != null) {
                Logo(f.first, 96.dp, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    val p = f.second
                    Text(p?.title ?: f.first.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        listOfNotNull(f.first.name, p?.let { "${clockText(it.startMs)} – ${clockText(it.endMs)}" }, p?.category).joinToString(" · "),
                        color = Gold, fontSize = 12.sp,
                    )
                    p?.description?.let { Text(it, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            } else {
                Text("Move around the guide. OK on what's on now watches the channel.", color = Muted, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        // Times.
        Row {
            Spacer(Modifier.width(200.dp))
            Box(Modifier.weight(1f).horizontalScroll(scroll, enabled = false)) {
                Box(Modifier.width(totalWidth).height(26.dp)) {
                    for (i in 0 until hours * 2) {
                        Text(clockText(start + i * 1_800_000L), color = Muted, fontSize = 12.sp, modifier = Modifier.offset(x = (i * 30 * DP_PER_MIN).dp))
                    }
                    val nowX = ((now - start) / 60_000f * DP_PER_MIN).dp
                    Box(Modifier.offset(x = nowX).width(2.dp).height(26.dp).background(Gold))
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(channels, key = { it.key }) { c ->
                Row(Modifier.height(58.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.width(200.dp).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(Card).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Logo(c, 52.dp, 34.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(c.name, color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(4.dp))
                    GuideRow(nav, c, programs[c.key].orEmpty(), start, end, totalWidth, scroll, now) { focus = it }
                }
            }
        }
    }
}

@Composable
private fun GuideRow(
    nav: NavHostController,
    c: LiveChannel,
    list: List<LiveProgram>,
    start: Long,
    end: Long,
    totalWidth: Dp,
    scroll: ScrollState,
    now: Long,
    onFocus: (Pair<LiveChannel, LiveProgram?>) -> Unit,
) {
    Box(Modifier.fillMaxHeight().horizontalScroll(scroll)) {
        Box(Modifier.width(totalWidth).fillMaxHeight()) {
            val shown = list.filter { it.endMs > start && it.startMs < end }
            if (shown.isEmpty()) {
                FocusBox(Modifier.width(((now - start) / 60_000f * DP_PER_MIN).dp + 300.dp).fillMaxHeight(), shape = RoundedCornerShape(10.dp), onFocus = { onFocus(c to null) }, onClick = { playChannel(nav, c) }) {
                    Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.04f)).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                        Text(c.name, color = Muted, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
            shown.forEach { p ->
                val x = ((maxOf(p.startMs, start) - start) / 60_000f * DP_PER_MIN).dp
                val w = ((minOf(p.endMs, end) - maxOf(p.startMs, start)) / 60_000f * DP_PER_MIN).dp - 3.dp
                val live = now in p.startMs until p.endMs
                FocusBox(
                    Modifier.offset(x = x).width(w.coerceAtLeast(12.dp)).fillMaxHeight(),
                    shape = RoundedCornerShape(10.dp),
                    onFocus = { onFocus(c to p) },
                    onClick = { if (p.startMs <= now + 5 * 60_000L) playChannel(nav, c) },
                ) {
                    Box(
                        Modifier.fillMaxSize().background(if (live) Color(0xFF26303F) else Color.White.copy(alpha = 0.05f)).padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Column {
                            Text(p.title, color = Color.White, fontSize = 13.sp, fontWeight = if (live) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(clockText(p.startMs), color = Muted, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

// ====================================================================== setup

@Composable
private fun LiveSetupPane() {
    val setup by LiveRepository.setup.collectAsState()
    val url = remember { com.nuvio.tv.thor.chat.PhoneChatServer.url()?.replace("/?k=", "/live?k=") }
    val qr = remember(url) { url?.let { runCatching { com.nuvio.tv.core.qr.QrCodeGenerator.generate(it, 360, 1).asImageBitmap() }.getOrNull() } }
    val thor by com.nuvio.tv.thor.ThorLinkTv.thorConnected.collectAsState()
    Row(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Playlists", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            if (setup.playlists.isEmpty()) item { Text("None yet. Add one from your phone or copy your setup from your AYN Thor.", color = Muted, fontSize = 14.sp) }
            items(setup.playlists, key = { it.id }) { p ->
                FocusBox(Modifier.fillMaxWidth(), onClick = {}, onLongClick = { LiveRepository.removePlaylist(p.id) }) {
                    Column(Modifier.padding(14.dp)) {
                        Text(p.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (p.isXtream) "Xtream · ${p.server}" else p.url.take(80), color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Hold OK to remove", color = Muted.copy(alpha = 0.6f), fontSize = 11.sp)
                    }
                }
            }
            item { Text("Guides (XMLTV)", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp)) }
            item { Text("Xtream logins and playlists that name a guide bring theirs automatically.", color = Muted, fontSize = 13.sp) }
            items(setup.epgUrls) { u ->
                FocusBox(Modifier.fillMaxWidth(), onClick = {}, onLongClick = { LiveRepository.removeEpg(u) }) {
                    Text(u.take(90), color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(14.dp))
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
private fun Button(label: String, enabled: Boolean = true, primary: Boolean = false, onClick: () -> Unit) {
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

@Suppress("unused")
private val unusedCircle = CircleShape
@Suppress("unused")
private fun unusedClick(m: Modifier) = m.clickable { }
