package com.nuvio.tv.thor.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.tv.material3.Text
import coil3.compose.AsyncImage

/** Sports: today's games (live first) with scores, and the Live TV channels showing each one. */
@Composable
fun SportsScreen(nav: NavHostController) {
    LaunchedEffect(Unit) { SportsRepository.start() }
    val games by SportsRepository.games.collectAsState()
    val loading by SportsRepository.loading.collectAsState()
    val day by SportsRepository.dayOffset.collectAsState()
    val channels by LiveRepository.channels.collectAsState()
    var league by rememberSaveable { mutableStateOf("all") }
    var picked by remember { mutableStateOf<Game?>(null) }
    val shown = remember(games, league) { if (league == "all") games else games.filter { it.league.id == league } }
    val leaguesWithGames = remember(games) { SportsRepository.LEAGUES.filter { l -> games.any { it.league.id == l.id } } }

    Column(Modifier.fillMaxSize().background(Ink).padding(start = 32.dp, end = 32.dp, top = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sports", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(24.dp))
            Tabs(listOf("Yesterday", "Today", "Tomorrow"), day + 1) { SportsRepository.setDay(it - 1) }
            Spacer(Modifier.weight(1f))
            Text(if (loading) "Updating scores…" else "${games.count { it.live }} live · ${games.size} games", color = Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { LeagueChip("All", league == "all") { league = "all" } }
            items(leaguesWithGames) { l -> LeagueChip(l.label, league == l.id) { league = l.id } }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxSize()) {
            if (shown.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Text(if (loading) "Loading games…" else "No games.", color = Muted, fontSize = 18.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (picked == null) 3 else 2),
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(shown, key = { it.league.id + it.id }) { g ->
                        GameCard(g, channels.isNotEmpty() && SportsRepository.channelsFor(g, channels).isNotEmpty()) { picked = g }
                    }
                }
            }
            picked?.let { g ->
                Spacer(Modifier.width(16.dp))
                WatchPanel(nav, g, SportsRepository.channelsFor(g, channels), channels.isEmpty()) { picked = null }
            }
        }
    }
}

@Composable
private fun LeagueChip(label: String, on: Boolean, onClick: () -> Unit) {
    FocusBox(shape = RoundedCornerShape(50), selected = on, onClick = onClick) { f ->
        Text(label, color = if (on || f) Color.White else Muted, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.background(if (on) Gold.copy(alpha = 0.2f) else Color.Transparent).padding(horizontal = 14.dp, vertical = 7.dp))
    }
}

@Composable
private fun GameCard(g: Game, watchable: Boolean, onClick: () -> Unit) {
    FocusBox(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), onClick = onClick) { f ->
        val home = g.home.color?.let { runCatching { Color(android.graphics.Color.parseColor("#$it")) }.getOrNull() } ?: Card
        val away = g.away.color?.let { runCatching { Color(android.graphics.Color.parseColor("#$it")) }.getOrNull() } ?: Card
        Column(
            Modifier
                .background(Brush.horizontalGradient(listOf(away.copy(alpha = 0.35f), Card, home.copy(alpha = 0.35f))))
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(g.league.label, color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                if (g.live) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFE5484D)))
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (g.state == "pre") clockText(g.startMs) else g.detail, color = if (g.live) Color(0xFFFF6B6B) else Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            TeamLine(g.away, g.state != "pre")
            Spacer(Modifier.height(6.dp))
            TeamLine(g.home, g.state != "pre")
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(g.networks.take(3).joinToString(" · ").ifBlank { g.venue ?: "" }, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (watchable) Text(if (f) "Watch ▸" else "On your channels", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun TeamLine(t: Team, showScore: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
            if (t.logo != null) AsyncImage(t.logo, contentDescription = t.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, color = Color.White, fontSize = 15.sp, fontWeight = if (t.winner) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            t.record?.let { Text(it, color = Muted, fontSize = 11.sp) }
        }
        if (showScore) Text(t.score ?: "", color = if (t.winner) Color.White else Color.White.copy(alpha = 0.8f), fontSize = 24.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.End)
    }
}

@Composable
private fun WatchPanel(nav: NavHostController, g: Game, matches: List<LiveChannel>, noChannels: Boolean, onClose: () -> Unit) {
    val now = rememberNow()
    Column(Modifier.width(360.dp).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Card).padding(18.dp)) {
        Text(g.away.short + " at " + g.home.short, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(listOfNotNull(g.league.label, if (g.state == "pre") clockText(g.startMs) else g.detail, g.venue).joinToString(" · "), color = Muted, fontSize = 12.sp)
        if (g.networks.isNotEmpty()) Text("On " + g.networks.joinToString(", "), color = Gold, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(14.dp))
        when {
            noChannels -> Text("Add your Live TV playlist (Live TV → Setup) to watch games here.", color = Muted, fontSize = 14.sp)
            matches.isEmpty() -> Text("None of your channels match ${g.networks.joinToString(", ").ifBlank { "this game's broadcast" }}. It may be on a streaming service, or your playlist names it differently.", color = Muted, fontSize = 14.sp)
            else -> {
                Text("Watch on", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f, fill = false)) {
                    items(matches, key = { it.key }) { c ->
                        val (current, _) = LiveRepository.nowNext(c, now)
                        FocusBox(Modifier.fillMaxWidth(), onClick = { playChannel(nav, c) }) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                                Logo(c, 56.dp, 34.dp)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(c.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    current?.let { Text(it.title, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button("Close", onClick = onClose)
    }
}
