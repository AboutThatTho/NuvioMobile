package com.nuvio.app.features.player.dualscreen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.livetv.sports.Diamond
import com.nuvio.app.features.livetv.sports.GameExtras
import com.nuvio.app.features.livetv.sports.GameState
import com.nuvio.app.features.livetv.sports.LeagueKind
import com.nuvio.app.features.livetv.sports.ScoringPlay
import com.nuvio.app.features.livetv.sports.Side
import com.nuvio.app.features.livetv.sports.Sport
import com.nuvio.app.features.livetv.sports.SportsCatalog
import com.nuvio.app.features.livetv.sports.SportsEvent
import com.nuvio.app.features.livetv.sports.SportsRepository
import kotlinx.coroutines.delay

private val Panel = Color(0xFF15181B)
private val PanelRaised = Color(0xFF22272C)
private val Muted = Color(0xFF9AA1A8)
private val LiveRed = Color(0xFFFF5252)

/** The game on a Live TV channel, when the Sports hub knows of one. */
internal object DualScreenSports {
    fun gameFor(channelKey: String?): SportsEvent? =
        channelKey?.let { key -> runCatching { SportsRepository.liveGameOn(key)?.event }.getOrNull() }

    /** Wrestling: which match on the card you marked as on now, per event. */
    val wrestlingNow = mutableStateMapOf<String, Int>()
}

/**
 * The bottom screen's Game tab while a game is on: the score, and what matters for that sport.
 * Football: possession, down and distance. Baseball: the count, outs, runners, batter and pitcher.
 * Basketball / hockey / soccer: periods, leaders, scoring. UFC and boxing: the card, with the
 * fight on now and its round. Wrestling: the card, with the match on now (marked by you).
 */
@Composable
internal fun SportsGamePanel(channelKey: String, accent: Color) {
    val events by SportsRepository.events.collectAsState()
    val settings by SportsRepository.settings.collectAsState()
    var eventId by remember(channelKey) { mutableStateOf<String?>(null) }
    LaunchedEffect(channelKey, events) {
        DualScreenSports.gameFor(channelKey)?.id?.let { eventId = it }
    }
    val ev = eventId?.let { id -> events.firstOrNull { it.id == id } }
    if (ev == null) {
        Text("No game found on this channel.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
        return
    }
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val hidden = settings.hideScores

    // Leaders, stats and scoring from the game's summary, refreshed while it's on.
    val latest by rememberUpdatedState(ev)
    var extras by remember(ev.id) { mutableStateOf<GameExtras?>(null) }
    var plays by remember(ev.id) { mutableStateOf<List<ScoringPlay>>(emptyList()) }
    LaunchedEffect(ev.id, hidden) {
        if (hidden || league?.kind != LeagueKind.TEAMS) return@LaunchedEffect
        while (true) {
            runCatching { SportsRepository.matchCenterExtras(latest) }.getOrNull()?.let { extras = it }
            runCatching { SportsRepository.scoringPlays(latest) }.getOrNull()?.let { plays = it }
            delay(if (latest.state == GameState.LIVE) 20_000 else 120_000)
        }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        item { Header(ev, league?.name, accent) }
        if (hidden) {
            item {
                Note("Scores are hidden (Sports settings › Hide scores), so this stays spoiler-free.")
            }
            return@LazyColumn
        }
        when {
            ev.away != null && ev.home != null -> {
                item { Scoreboard(ev, sport, accent) }
                if (sport == Sport.AMERICAN_FOOTBALL) ev.situation?.let { item { Situation(it, accent) } }
                if (sport == Sport.BASEBALL) ev.diamond?.let { item { DiamondCard(it, accent) } }
            }
            sport == Sport.WRESTLING -> item { WrestlingCard(ev, accent) }
            ev.standings.isNotEmpty() -> item { CardOrBoard(ev, sport, accent) }
            else -> item { Note(ev.about ?: ev.subtitle ?: "Live details for this event aren't available.") }
        }
        val leaders = extras?.performers.orEmpty()
        if (leaders.isNotEmpty()) {
            item { Heading("Leaders") }
            items(leaders.size.coerceAtMost(6)) { i ->
                val p = leaders[i]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel).padding(8.dp),
                ) {
                    AsyncImage(
                        model = p.photo,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(PanelRaised),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(p.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(p.line, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(p.category, color = accent, fontSize = 10.sp, maxLines = 1)
                }
            }
        }
        if (plays.isNotEmpty()) {
            item { Heading(if (sport == Sport.FOOTBALL || sport == Sport.HOCKEY) "Goals" else "Scoring") }
            val recent = plays.takeLast(6).reversed()
            items(recent.size) { i ->
                val play = recent[i]
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    Text(play.clock, color = Muted, fontSize = 11.sp, modifier = Modifier.width(56.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(listOfNotNull(play.teamAbbr, play.text).joinToString(" · "), color = Color.White, fontSize = 12.sp, maxLines = 3)
                    }
                    if (play.awayScore != null && play.homeScore != null) {
                        Text("${play.awayScore}-${play.homeScore}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        val stats = extras?.stats.orEmpty()
        if (stats.isNotEmpty() && ev.away != null && ev.home != null) {
            item { Heading("Team stats") }
            items(stats.size.coerceAtMost(8)) { i ->
                val stat = stats[i]
                StatBar(stat.label, stat.away, stat.home, stat.awayValue, stat.homeValue, ev.away.team.color, ev.home.team.color, accent)
            }
        }
        extras?.takeIf { it.hasOdds && ev.state == GameState.LIVE }?.let { x ->
            item {
                Note("Win chance: ${ev.away?.team?.abbr} ${x.awayWin?.toInt()}% · ${ev.home?.team?.abbr} ${x.homeWin?.toInt()}%")
            }
        }
    }
}

@Composable
private fun Header(ev: SportsEvent, leagueName: String?, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
        if (ev.state == GameState.LIVE) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(LiveRed))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            listOfNotNull(leagueName, ev.status?.takeIf { it.isNotBlank() }).joinToString(" · "),
            color = if (ev.state == GameState.LIVE) Color.White else Muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        ev.note?.let { Text(it, color = accent, fontSize = 11.sp) }
    }
}

@Composable
private fun Scoreboard(ev: SportsEvent, sport: Sport, accent: Color) {
    val sides = ev.ordered(sport)
    val periods = sides.maxOf { it.periods.size }
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(10.dp)) {
        sides.forEach { side -> TeamRow(side, ev, sport, accent) }
        // Line score: per quarter / period / inning.
        if (periods > 0) {
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(56.dp))
                (1..periods).forEach { n ->
                    Text(periodName(sport, n), color = Muted, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            sides.forEach { side ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(side.team.abbr.ifBlank { side.team.name.take(4) }, color = Muted, fontSize = 11.sp, modifier = Modifier.width(56.dp), maxLines = 1)
                    (0 until periods).forEach { i ->
                        Text(side.periods.getOrNull(i) ?: "", color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun periodName(sport: Sport, n: Int): String = when (sport) {
    Sport.BASEBALL -> "$n"
    Sport.BASKETBALL, Sport.AMERICAN_FOOTBALL -> if (n <= 4) "Q$n" else "OT"
    Sport.HOCKEY -> if (n <= 3) "P$n" else "OT"
    Sport.FOOTBALL, Sport.RUGBY -> if (n <= 2) "H$n" else "ET"
    else -> "$n"
}

@Composable
private fun TeamRow(side: Side, ev: SportsEvent, sport: Sport, accent: Color) {
    val teamColor = side.team.color?.let { Color(it or 0xFF000000) } ?: PanelRaised
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(34.dp).clip(CircleShape).background(teamColor.copy(alpha = 0.35f))) {
            AsyncImage(model = side.team.logo, contentDescription = null, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(side.rankedName, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (side.onOffense && ev.state == GameState.LIVE && sport == Sport.AMERICAN_FOOTBALL) {
                    Spacer(Modifier.width(6.dp))
                    Text("🏈", fontSize = 12.sp)
                }
            }
            side.record?.let { Text(it, color = Muted, fontSize = 11.sp) }
        }
        Text(
            side.score ?: "",
            color = if (ev.state == GameState.POST && !side.winner) Muted else Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun Situation(text: String, accent: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text("🏈", fontSize = 14.sp)
        Spacer(Modifier.width(8.dp))
        Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Baseball: bases, count and outs at a glance, with who's batting and pitching. */
@Composable
private fun DiamondCard(d: Diamond, accent: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(12.dp),
    ) {
        Canvas(modifier = Modifier.size(72.dp)) {
            val s = size.minDimension
            val base = s * 0.24f
            fun bag(cx: Float, cy: Float, on: Boolean) {
                rotate(45f, pivot = Offset(cx, cy)) {
                    val topLeft = Offset(cx - base / 2, cy - base / 2)
                    if (on) drawRect(accent, topLeft, Size(base, base))
                    drawRect(Color.White.copy(alpha = 0.7f), topLeft, Size(base, base), style = Stroke(width = 2f))
                }
            }
            bag(s * 0.5f, s * 0.2f, d.second)
            bag(s * 0.8f, s * 0.5f, d.first)
            bag(s * 0.2f, s * 0.5f, d.third)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CountDots("B", d.balls, 4, Color(0xFF66BB6A))
                Spacer(Modifier.width(10.dp))
                CountDots("S", d.strikes, 3, Color(0xFFFFCA28))
                Spacer(Modifier.width(10.dp))
                CountDots("O", d.outs, 3, LiveRed)
            }
            Spacer(Modifier.height(6.dp))
            d.batter?.let { Text("At bat: $it", color = Color.White, fontSize = 13.sp, maxLines = 1) }
            d.pitcher?.let { Text("Pitching: $it", color = Muted, fontSize = 12.sp, maxLines = 1) }
            d.lastPlay?.let { Text(it, color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun CountDots(label: String, count: Int, max: Int, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(4.dp))
        repeat(max - 1) { i ->
            Box(Modifier.padding(horizontal = 1.5.dp).size(9.dp).clip(CircleShape).background(if (i < count) color else PanelRaised))
        }
    }
}

/** A fight card (the bout on now first, with its round), or a race / golf leaderboard. */
@Composable
private fun CardOrBoard(ev: SportsEvent, sport: Sport, accent: Color) {
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(10.dp)) {
        Text(ev.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        Text(
            if (sport == Sport.FIGHTING) "Fight card" else "Leaderboard",
            color = Muted,
            fontSize = 11.sp,
        )
        Spacer(Modifier.height(6.dp))
        ev.standings.forEach { row ->
            val live = row.pos == "LIVE"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (live) accent.copy(alpha = 0.18f) else Color.Transparent)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(
                    if (live) "NOW" else row.pos,
                    color = if (live) LiveRed else Muted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(if (sport == Sport.FIGHTING) 74.dp else 30.dp),
                    maxLines = 1,
                )
                Text(row.name, color = Color.White, fontSize = 13.sp, fontWeight = if (live) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                row.detail?.let { Text(it, color = if (live) Color.White else Muted, fontSize = 11.sp, maxLines = 1) }
            }
        }
    }
}

/**
 * Wrestling: no live feed says who's in the ring, so the card comes from the show's listing and
 * you tap the match that's on; the one after it shows as next.
 */
@Composable
private fun WrestlingCard(ev: SportsEvent, accent: Color) {
    val matches = remember(ev.about) { wrestlingMatches(ev.about) }
    val nowIndex = DualScreenSports.wrestlingNow[ev.id]
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(10.dp)) {
        Text(ev.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        if (matches.isEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(ev.about ?: "The card for this show hasn't been posted.", color = Muted, fontSize = 12.sp)
            return@Column
        }
        Text("Tap the match that's on now", color = Muted, fontSize = 11.sp)
        Spacer(Modifier.height(6.dp))
        matches.forEachIndexed { index, match ->
            val now = index == nowIndex
            val next = nowIndex != null && index == nowIndex + 1
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (now) accent.copy(alpha = 0.2f) else Color.Transparent)
                    .border(1.dp, if (next) accent.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(8.dp))
                    .clickable { DualScreenSports.wrestlingNow[ev.id] = index }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
            ) {
                Text(
                    when {
                        now -> "NOW"
                        next -> "NEXT"
                        nowIndex != null && index < nowIndex -> "DONE"
                        else -> "${index + 1}"
                    },
                    color = when {
                        now -> LiveRed
                        next -> accent
                        else -> Muted
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(44.dp),
                )
                Text(match, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Matches from a show's write-up: lines (or sentences) that pit names against each other. */
private fun wrestlingMatches(about: String?): List<String> {
    if (about.isNullOrBlank()) return emptyList()
    val vs = Regex("""\s(vs\.?|v\.?|versus)\s""", RegexOption.IGNORE_CASE)
    return about
        .split('\n', '•', ';')
        .flatMap { it.split(Regex("""(?<=[.!?])\s+(?=[A-Z])""")) }
        .map { it.trim().trimStart('-', '*', '·').trim() }
        .filter { it.length in 6..140 && vs.containsMatchIn(it) }
        .distinct()
        .take(14)
}

@Composable
private fun StatBar(label: String, away: String, home: String, awayValue: Double?, homeValue: Double?, awayColor: Long?, homeColor: Long?, accent: Color) {
    val total = (awayValue ?: 0.0) + (homeValue ?: 0.0)
    val share = if (total > 0) ((awayValue ?: 0.0) / total).toFloat() else 0.5f
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(away, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(label, color = Muted, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text(home, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(3.dp))
        Row(modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))) {
            Box(Modifier.weight(share.coerceIn(0.02f, 0.98f)).height(4.dp).background(awayColor?.let { Color(it or 0xFF000000) } ?: accent))
            Box(Modifier.weight((1f - share).coerceIn(0.02f, 0.98f)).height(4.dp).background(homeColor?.let { Color(it or 0xFF000000) } ?: Muted))
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp, start = 2.dp))
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        color = Muted,
        fontSize = 12.sp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel).padding(10.dp),
    )
}
