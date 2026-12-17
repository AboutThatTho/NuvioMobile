package com.nuvio.tv.thor.live

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.thor.ui.Badge
import com.nuvio.tv.thor.ui.Look
import com.nuvio.tv.thor.ui.MetaLine
import com.nuvio.tv.thor.ui.Pill
import com.nuvio.tv.thor.ui.ShelfRow
import com.nuvio.tv.thor.ui.Showcase
import com.nuvio.tv.thor.ui.Tile

private fun teamColor(t: Team): Color? = Look.parse(t.color)?.takeIf { it != Color.Black && it != Color.White }

/**
 * Sports: the focused game fills the top as a big scoreboard; underneath, live games first and then a row per
 * league. OK on a game shows which of your Live TV channels carry it.
 */
@Composable
fun SportsScreen(nav: NavHostController) {
    LaunchedEffect(Unit) { SportsRepository.start() }
    val games by SportsRepository.games.collectAsState()
    val loading by SportsRepository.loading.collectAsState()
    val day by SportsRepository.dayOffset.collectAsState()
    val channels by LiveRepository.channels.collectAsState()
    var focused by remember { mutableStateOf<Game?>(null) }
    var picked by remember { mutableStateOf<Game?>(null) }
    // Keep the focused game's score fresh as the list updates.
    val hero = focused?.let { f -> games.firstOrNull { it.id == f.id && it.league.id == f.league.id } ?: f } ?: games.firstOrNull()
    val live = remember(games) { games.filter { it.live } }
    val byLeague = remember(games) { SportsRepository.LEAGUES.mapNotNull { l -> games.filter { it.league.id == l.id }.takeIf { it.isNotEmpty() }?.let { l to it } } }

    Box(Modifier.fillMaxSize()) {
        Showcase(
            backdrop = null,
            tint = hero?.let { teamColor(it.home) ?: teamColor(it.away) } ?: Color(0xFF2E86DE),
            heroHeight = 226.dp,
            header = {
                Text("Sports", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.width(14.dp))
                Text(
                    if (loading && games.isEmpty()) "Getting scores…" else "${live.size} live · ${games.size} games",
                    color = Look.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f),
                )
                listOf("Yesterday", "Today", "Tomorrow").forEachIndexed { i, label ->
                    Pill(label, on = day == i - 1) { focused = null; SportsRepository.setDay(i - 1) }
                    Spacer(Modifier.width(8.dp))
                }
            },
            hero = {
                if (hero == null) {
                    Text(if (loading) "Loading games…" else "No games on this day.", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
                } else {
                    Scoreboard(hero, watchable = SportsRepository.channelsFor(hero, channels).isNotEmpty())
                }
            },
        ) {
            if (live.isNotEmpty()) item(key = "live") { GameRow("Live now", "${live.size} games", live, channels, onFocus = { focused = it }) { picked = it } }
            for ((league, list) in byLeague) {
                item(key = "league-${league.id}") {
                    val liveCount = list.count { it.live }
                    GameRow(league.label, if (liveCount > 0) "$liveCount live" else null, list, channels, onFocus = { focused = it }) { picked = it }
                }
            }
        }
        AnimatedVisibility(visible = picked != null, enter = fadeIn(), exit = fadeOut()) {
            picked?.let { g -> WatchSheet(nav, g, SportsRepository.channelsFor(g, channels), channels.isEmpty()) { picked = null } }
        }
    }
}

@Composable
private fun Scoreboard(g: Game, watchable: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
        Badge(g.league.label.uppercase(), Color.White.copy(alpha = 0.9f))
        Spacer(Modifier.width(10.dp))
        when (g.state) {
            "in" -> Badge("● LIVE  ${g.detail}", Look.Live, textColor = Color.White)
            "post" -> Text(g.detail.ifBlank { "Final" }, color = Look.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            else -> Text(clockText(g.startMs), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        BigTeam(g.away, g.state != "pre")
        Text(if (g.state == "pre") "at" else "–", color = Look.Muted, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 18.dp))
        BigTeam(g.home, g.state != "pre")
    }
    MetaLine(
        parts = listOfNotNull(g.networks.take(3).joinToString(", ").ifBlank { null }?.let { "On $it" }, g.venue),
    )
    Text(
        if (watchable) "OK to watch on your channels" else "OK for where to watch",
        color = if (watchable) Look.Gold else Look.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp),
    )
}

@Composable
private fun BigTeam(t: Team, showScore: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(64.dp).clip(CircleShape).background((teamColor(t) ?: Look.Card).copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
            if (t.logo != null) AsyncImage(t.logo, contentDescription = t.name, contentScale = ContentScale.Fit, modifier = Modifier.size(48.dp))
            else Text(t.short.take(3), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(t.short, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
            t.record?.let { Text(it, color = Look.Muted, fontSize = 12.sp) }
        }
        if (showScore) {
            Spacer(Modifier.width(14.dp))
            Text(t.score ?: "0", color = if (t.winner) Look.Gold else Color.White, fontSize = 40.sp, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun GameRow(title: String, note: String?, list: List<Game>, channels: List<LiveChannel>, onFocus: (Game) -> Unit, onClick: (Game) -> Unit) {
    ShelfRow(title, note) {
        items(list, key = { it.league.id + it.id }) { g ->
            GameTile(g, channels.isNotEmpty() && SportsRepository.channelsFor(g, channels).isNotEmpty(), onFocus = { onFocus(g) }) { onClick(g) }
        }
    }
}

@Composable
private fun GameTile(g: Game, watchable: Boolean, onFocus: () -> Unit, onClick: () -> Unit) {
    val away = teamColor(g.away) ?: Look.Card
    val home = teamColor(g.home) ?: Look.Card
    Tile(268.dp, 132.dp, glow = home, shape = RoundedCornerShape(16.dp), onFocus = onFocus, onClick = onClick) {
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(away.copy(alpha = 0.75f), Color(0xFF15171D), home.copy(alpha = 0.75f)))))
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.SpaceBetween) {
            TeamLine(g.away, g.state != "pre", 26.dp)
            TeamLine(g.home, g.state != "pre", 26.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (g.live) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Look.Live))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    if (g.state == "pre") clockText(g.startMs) else g.detail,
                    color = if (g.live) Color(0xFFFF8F8F) else Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                if (watchable) Text("▶ On your TV", color = Look.Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                else g.networks.firstOrNull()?.let { Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun TeamLine(t: Team, showScore: Boolean, logo: Dp) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(logo), contentAlignment = Alignment.Center) {
            if (t.logo != null) AsyncImage(t.logo, contentDescription = t.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(10.dp))
        Text(t.name, color = Color.White, fontSize = 14.sp, fontWeight = if (t.winner) FontWeight.Black else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (showScore) Text(t.score ?: "", color = if (t.winner) Look.Gold else Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
    }
}

/** Which of your channels carry the game, over the screen. */
@Composable
private fun WatchSheet(nav: NavHostController, g: Game, matches: List<LiveChannel>, noChannels: Boolean, onClose: () -> Unit) {
    val now = rememberNow()
    androidx.activity.compose.BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(520.dp).heightIn(max = 460.dp).clip(RoundedCornerShape(22.dp)).background(Look.Card).padding(24.dp)) {
            Text(g.away.short + " at " + g.home.short, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
            Text(listOfNotNull(g.league.label, if (g.state == "pre") clockText(g.startMs) else g.detail, g.venue).joinToString(" · "), color = Look.Muted, fontSize = 13.sp)
            if (g.networks.isNotEmpty()) Text("On " + g.networks.joinToString(", "), color = Look.Gold, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(16.dp))
            when {
                noChannels -> Text("Add your Live TV playlist (Live TV → Setup) to watch games here.", color = Look.Muted, fontSize = 15.sp)
                matches.isEmpty() -> Text("None of your channels match ${g.networks.joinToString(", ").ifBlank { "this game's broadcast" }}. It may be on a streaming service, or your playlist names it differently.", color = Look.Muted, fontSize = 15.sp)
                else -> {
                    Text("Watch on", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f, fill = false)) {
                        items(matches, key = { it.key }) { c ->
                            val (current, _) = LiveRepository.nowNext(c, now)
                            FocusBox(Modifier.fillMaxWidth(), onClick = { onClose(); playChannel(nav, c) }) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                                    Logo(c, 56.dp, 34.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(c.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        current?.let { Text(it.title, color = Look.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Pill("Close", onClick = onClose)
        }
    }
}
