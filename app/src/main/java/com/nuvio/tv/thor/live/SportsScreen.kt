package com.nuvio.tv.thor.live

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.thor.ThorRoutes
import com.nuvio.tv.thor.ui.redesign.FocusMemory
import com.nuvio.tv.thor.ui.redesign.HeroScrim
import com.nuvio.tv.thor.ui.redesign.Kicker
import com.nuvio.tv.thor.ui.redesign.Notice
import com.nuvio.tv.thor.ui.redesign.NoticeCard
import com.nuvio.tv.thor.ui.redesign.RestoreFocus
import com.nuvio.tv.thor.ui.redesign.Rule
import com.nuvio.tv.thor.ui.redesign.Thor
import com.nuvio.tv.thor.ui.redesign.ThorArt
import com.nuvio.tv.thor.ui.redesign.ThorButton
import com.nuvio.tv.thor.ui.redesign.ThorHeader
import com.nuvio.tv.thor.ui.redesign.ThorTab
import com.nuvio.tv.thor.ui.redesign.ThorText
import com.nuvio.tv.thor.ui.redesign.rememberFocusMemory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun teamColor(t: Team): Color? = Thor.parse(t.color)?.takeIf { it != Color.Black && it != Color.White }

/** "Knicks" where ESPN has it, else the short name. */
private fun Team.label(): String = nick.ifBlank { short }

/**
 * Sports: the selected game as a broadcast-style feature (arena photo or team colours, crests, scoreboard, venue),
 * the other games on a board beside it, and your teams underneath. OK opens where to watch; a channel only tunes
 * when you pick it.
 */
@Composable
fun SportsScreen(nav: NavHostController) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        SportsRepository.init(context)
        SportsRepository.start()
    }
    val games by SportsRepository.games.collectAsState()
    val loading by SportsRepository.loading.collectAsState()
    val failure by SportsRepository.error.collectAsState()
    val day by SportsRepository.dayOffset.collectAsState()
    val favourites by SportsRepository.favourites.collectAsState()
    val hideScores by SportsRepository.hideScores.collectAsState()
    val channels by LiveRepository.channels.collectAsState()
    val programs by LiveRepository.programs.collectAsState()

    var league by rememberSaveable { mutableStateOf("all") }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var sheetKey by rememberSaveable { mutableStateOf<String?>(null) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var leagueSheet by rememberSaveable { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val memory = rememberFocusMemory("sports")
    val watchFocus = remember { FocusRequester() }
    val teamsFocus = remember { FocusRequester() }

    val leagues = remember(games) { SportsRepository.LEAGUES.filter { l -> games.any { it.league.id == l.id } } }
    LaunchedEffect(leagues) { if (league != "all" && leagues.none { it.id == league } && games.isNotEmpty()) league = "all" }

    // Keep the board's order steady while scores update: games keep the place they first had.
    val order = remember(day, league) { ArrayList<String>() }
    val board = remember(games, league, favourites, order) {
        val filtered = if (league == "all") games else games.filter { it.league.id == league }
        val favKeys = favourites.map { it.key }.toSet()
        val fresh = filtered.filter { it.key !in order }.sortedWith(
            compareBy<Game>(
                { g -> if (listOf(g.home, g.away).any { SportsRepository.favKey(g, it) in favKeys }) 0 else 1 },
                { if (it.live) 0 else if (it.state == "pre") 1 else 2 },
                { it.startMs },
            ),
        )
        order += fresh.map { it.key }
        val byKey = filtered.associateBy { it.key }
        order.mapNotNull { byKey[it] }
    }
    // The feature: the selected game, resolved from fresh data by key, else the first game.
    val feature = board.firstOrNull { it.key == selectedKey } ?: board.firstOrNull()
    LaunchedEffect(feature?.key) { if (feature != null && selectedKey != feature.key) selectedKey = feature.key }
    val singleSport = league != "all" || leagues.map { it.sport }.distinct().size <= 1

    Box(Modifier.fillMaxSize().background(Thor.Ink)) {
        Column(Modifier.fillMaxSize()) {
            // Title line: Sports, the day, Hide scores and the clock. The leagues get the next line to themselves.
            SportsTitleLine(day, hideScores, memory)
            LeagueTabs(
                leagues = leagues,
                selected = league,
                memory = memory,
                onSelect = { league = it },
                onMore = { leagueSheet = true },
            )
            Box(Modifier.fillMaxWidth().padding(horizontal = Thor.PageX).padding(top = 12.dp).height(318.dp)) {
                when {
                    feature != null -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        Feature(
                            game = feature,
                            hideScores = hideScores,
                            modifier = Modifier.weight(0.62f).fillMaxHeight(),
                            watchModifier = Modifier
                                .focusRequester(watchFocus)
                                .then(memory.track("watch"))
                                .focusProperties {
                                    right = memory.requester("game:${feature.key}")
                                    down = teamsFocus
                                },
                        ) { sheetKey = feature.key }
                        Board(
                            games = board,
                            selectedKey = feature.key,
                            hideScores = hideScores,
                            title = stringResource(R.string.thor_sports_game_board),
                            memory = memory,
                            left = watchFocus,
                            modifier = Modifier.weight(0.38f).fillMaxHeight(),
                            onPreview = { selectedKey = it.key },
                        ) { sheetKey = it.key }
                    }
                    failure != null -> NoticeCard(
                        Notice(stringResource(R.string.thor_sports_failed), stringResource(R.string.thor_retry), { SportsRepository.refresh() }, retry = true),
                        Modifier.align(Alignment.Center),
                    )
                    loading -> LoadingFeature()
                    else -> NoticeCard(
                        Notice(
                            stringResource(R.string.thor_sports_no_games),
                            stringResource(if (day == 0) R.string.thor_sports_tomorrow else R.string.thor_sports_today),
                            { SportsRepository.setDay(if (day == 0) 1 else 0) },
                        ),
                        Modifier.align(Alignment.Center),
                    )
                }
            }
            // Out-of-date scores (the last good ones stay on screen), or a note from My teams.
            val status = if (failure != null && games.isNotEmpty()) stringResource(R.string.thor_sports_stale) else note
            Box(Modifier.fillMaxWidth().height(18.dp).padding(horizontal = Thor.PageX)) {
                status?.let { ThorText(it, 13.sp, Thor.Muted, modifier = Modifier.align(Alignment.CenterStart)) }
            }
            Rule(Modifier.padding(horizontal = Thor.PageX))
            MyTeams(
                suggestions = feature?.let { f -> listOf(f.home, f.away).map { FavTeam.of(f, it) } }.orEmpty(),
                favourites = favourites,
                firstFocus = teamsFocus,
                memory = memory,
                up = watchFocus,
                onAdd = { picker = true },
                onPick = { fav ->
                    val game = games.firstOrNull { g -> listOf(g.home, g.away).any { SportsRepository.favKey(g, it) == fav.key } }
                    if (game != null) {
                        if (board.none { it.key == game.key }) league = "all"
                        selectedKey = game.key
                        note = null
                    } else {
                        note = context.getString(R.string.thor_sports_no_team_game, fav.nick)
                    }
                },
            )
        }

        // Where to watch: resolved from fresh data by key, so a score update never shows a stale copy.
        AnimatedVisibility(sheetKey != null, enter = fadeIn(tween(160)) + slideInHorizontally { it / 3 }, exit = fadeOut(tween(120)) + slideOutHorizontally { it / 3 }) {
            WatchSheet(
                nav = nav,
                game = games.firstOrNull { it.key == sheetKey },
                hideScores = hideScores,
                channels = channels,
                programs = programs,
                onClose = { sheetKey = null },
            )
        }
        AnimatedVisibility(picker, enter = fadeIn(tween(160)), exit = fadeOut(tween(120))) {
            TeamPicker(games = board.ifEmpty { games }, favourites = favourites) { picker = false }
        }
        AnimatedVisibility(leagueSheet, enter = fadeIn(tween(160)), exit = fadeOut(tween(120))) {
            LeagueSheet(leagues, league, onPick = { league = it; leagueSheet = false }) { leagueSheet = false }
        }
    }
    RestoreFocus(memory, fallback = "watch", ready = sheetKey == null && !picker && !leagueSheet && feature != null)
}

// ------------------------------------------------------------------------------------------------ the feature

@Composable
private fun Feature(game: Game, hideScores: Boolean, modifier: Modifier, watchModifier: Modifier, onWatch: () -> Unit) {
    val home = teamColor(game.home) ?: Color(0xFF15467C)
    val away = teamColor(game.away) ?: Color(0xFF3A2A5C)
    val photo by produceState<String?>(null, game.key) { value = runCatching { SportsRepository.arenaPhoto(game) }.getOrNull() }
    Box(modifier.clip(Thor.Soft).background(Thor.Card)) {
        Crossfade(game.key, animationSpec = tween(320), label = "feature") { _ ->
            Box(Modifier.fillMaxSize()) {
                // Team colours and the home crest, big, for when there's no photo (and under it while it loads).
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(away.copy(alpha = 0.9f), Color(0xFF0E1118), home.copy(alpha = 0.95f)))))
                game.home.logo?.let { ThorArt(it, Modifier.align(Alignment.CenterEnd).offset(x = 40.dp).size(300.dp).alpha(0.55f), fit = true) }
                ThorArt(photo, Modifier.matchParentSize(), bias = 0.6f)
                // Dark behind the team names and numbers; the right of the photo stays clear.
                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to Thor.Ink.copy(alpha = 0.96f), 0.5f to Thor.Ink.copy(alpha = 0.88f), 0.72f to Thor.Ink.copy(alpha = 0.25f), 0.9f to Color.Transparent)))
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Thor.Ink.copy(alpha = 0.7f))))
            }
        }
        Column(Modifier.fillMaxHeight().fillMaxWidth(0.66f).padding(horizontal = 22.dp, vertical = 18.dp), verticalArrangement = Arrangement.Center) {
            Status(game, 17)
            Spacer(Modifier.height(12.dp))
            TeamLine(game.away, game.hasScore && !hideScores, 30, 46.dp)
            Rule(Modifier.padding(vertical = 8.dp).padding(start = 58.dp))
            TeamLine(game.home, game.hasScore && !hideScores, 30, 46.dp)
            Rule(Modifier.padding(top = 10.dp, bottom = 8.dp))
            ThorText(listOfNotNull(game.venue, game.networks.take(2).joinToString(" · ").ifBlank { null }).joinToString("   ·   "), 15.sp, Thor.Muted)
            Spacer(Modifier.height(14.dp))
            ThorButton(stringResource(R.string.thor_sports_where_to_watch), icon = Icons.Default.PlayArrow, primary = true, modifier = watchModifier, onClick = onWatch)
        }
    }
}

@Composable
private fun Status(game: Game, size: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        when {
            game.called -> ThorText(game.detail.ifBlank { stringResource(R.string.thor_sports_postponed) }, size.sp, Thor.Paper, FontWeight.Bold)
            game.live -> {
                Box(Modifier.size((size * 0.6f).dp).clip(CircleShape).background(Thor.Live))
                Spacer(Modifier.width(8.dp))
                ThorText(stringResource(R.string.thor_sports_live), size.sp, Thor.Live, FontWeight.Black)
                Spacer(Modifier.width(10.dp))
                ThorText("•  " + game.detail, size.sp, Color.White, FontWeight.SemiBold, tabular = true)
            }
            game.state == "pre" -> ThorText(clockText(game.startMs), size.sp, Color.White, FontWeight.Bold, tabular = true)
            else -> ThorText(game.detail.ifBlank { stringResource(R.string.thor_sports_final) }, size.sp, Thor.Muted, FontWeight.Bold)
        }
    }
}

@Composable
private fun TeamLine(t: Team, showScore: Boolean, size: Int, crest: Dp) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Crest(t, crest)
        Spacer(Modifier.width(12.dp))
        ThorText(t.label(), size.sp, Color.White, FontWeight.Black, modifier = Modifier.weight(1f))
        if (showScore) Box(Modifier.width((size * 2.6f).dp), contentAlignment = Alignment.CenterEnd) {
            ThorText(t.score ?: "0", (size * 1.35f).sp, if (t.winner) Thor.Paper else Color.White, FontWeight.Black, tabular = true)
        }
    }
}

/** A team's crest, or its initials on its colour. */
@Composable
private fun Crest(t: Team, size: Dp) {
    var ok by remember(t.logo) { mutableStateOf(false) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (!ok) Box(Modifier.size(size).clip(CircleShape).background(teamColor(t) ?: Thor.CardHi), contentAlignment = Alignment.Center) {
            ThorText(t.short.take(3), (size.value * 0.3f).sp, Color.White, FontWeight.Black)
        }
        ThorArt(t.logo, Modifier.size(size), fit = true, onState = { ok = it })
    }
}

@Composable
private fun LoadingFeature() {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.weight(0.62f).fillMaxHeight().clip(Thor.Soft).background(Thor.Card), contentAlignment = Alignment.CenterStart) {
            ThorText(stringResource(R.string.thor_sports_loading), 20.sp, Thor.Muted, FontWeight.SemiBold, modifier = Modifier.padding(24.dp))
        }
        Column(Modifier.weight(0.38f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(4) { Box(Modifier.fillMaxWidth().height(62.dp).clip(Thor.Cut).background(Thor.Card.copy(alpha = 0.6f))) }
        }
    }
}

// ------------------------------------------------------------------------------------------------ the board

@Composable
private fun Board(
    games: List<Game>,
    selectedKey: String,
    hideScores: Boolean,
    title: String,
    memory: FocusMemory,
    left: FocusRequester,
    modifier: Modifier,
    onPreview: (Game) -> Unit,
    onOpen: (Game) -> Unit,
) {
    val state = rememberLazyListState()
    LaunchedEffect(selectedKey) {
        val i = games.indexOfFirst { it.key == selectedKey }
        if (i >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == i }) state.animateScrollToItem(i)
    }
    Column(modifier) {
        ThorText(title, 22.sp, Color.White, FontWeight.Black)
        Spacer(Modifier.height(8.dp))
        Rule()
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = state) {
            items(games, key = { it.key }) { g ->
                BoardRow(g, g.key == selectedKey, hideScores, memory.track("game:${g.key}").focusProperties { this.left = left }, { onPreview(g) }) { onOpen(g) }
                Rule()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoardRow(g: Game, selected: Boolean, hideScores: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val showScore = g.hasScore && !hideScores
    // Read aloud without scores (or a winner) when they're hidden.
    val spoken = buildString {
        append(g.away.name).append(if (showScore) " ${g.away.score}" else "").append(", ")
        append(g.home.name).append(if (showScore) " ${g.home.score}" else "").append(". ")
        append(if (g.state == "pre") clockText(g.startMs) else g.detail)
        append(". ").append(g.league.label)
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(Thor.Cut)
            .background(if (focused) Thor.CardHi else Color.Transparent)
            .border(2.dp, if (focused) Thor.Paper else Color.Transparent, Thor.Cut)
            .onFocusChanged {
                if (focused != it.isFocused) {
                    focused = it.isFocused
                    if (it.isFocused) onFocus()
                }
            }
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp)).background(if (selected) (teamColor(g.home) ?: Thor.SportsAccent) else Color.Transparent))
        Spacer(Modifier.width(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Crest(g.away, 26.dp)
            Crest(g.home, 26.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ThorText(g.away.label(), 17.sp, Color.White, if (g.away.winner && showScore) FontWeight.Black else FontWeight.SemiBold)
            ThorText(g.home.label(), 17.sp, Color.White, if (g.home.winner && showScore) FontWeight.Black else FontWeight.SemiBold)
        }
        if (showScore) Column(Modifier.width(40.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ThorText(g.away.score ?: "", 17.sp, Color.White, FontWeight.Black, tabular = true)
            ThorText(g.home.score ?: "", 17.sp, Color.White, FontWeight.Black, tabular = true)
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.width(1.dp).height(40.dp).background(Thor.Line))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.width(82.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            when {
                g.called -> ThorText(g.detail.ifBlank { stringResource(R.string.thor_sports_postponed) }, 13.sp, Thor.Paper, FontWeight.Bold, lines = 2)
                g.live -> ThorText(g.detail, 14.sp, Thor.Live, FontWeight.Bold, tabular = true)
                g.state == "pre" -> ThorText(clockText(g.startMs), 14.sp, Color.White, FontWeight.Bold, tabular = true)
                else -> ThorText(g.detail.ifBlank { stringResource(R.string.thor_sports_final) }, 14.sp, Thor.Muted, FontWeight.Bold)
            }
            ThorText(g.league.label, 12.sp, Thor.Dim)
        }
    }
}

// ------------------------------------------------------------------------------------------------ my teams

@Composable
private fun MyTeams(
    suggestions: List<FavTeam>,
    favourites: List<FavTeam>,
    firstFocus: FocusRequester,
    memory: FocusMemory,
    up: FocusRequester,
    onAdd: () -> Unit,
    onPick: (FavTeam) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Thor.PageX, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        ThorText(stringResource(R.string.thor_sports_my_teams), 26.sp, Color.White, FontWeight.Black)
        Spacer(Modifier.width(24.dp))
        LazyRow(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            items(favourites, key = { it.key }) { fav ->
                val first = fav.key == favourites.first().key
                CrestButton(
                    label = fav.nick,
                    modifier = (if (first) Modifier.focusRequester(firstFocus) else Modifier).then(memory.track("fav:${fav.key}")).focusProperties { this.up = up },
                    onLongClick = { SportsRepository.toggleFavourite(fav) },
                    onClick = { onPick(fav) },
                ) {
                    var ok by remember(fav.logo) { mutableStateOf(false) }
                    if (!ok) ThorText(fav.nick.take(3).uppercase(), 15.sp, Color.White, FontWeight.Black)
                    ThorArt(fav.logo, Modifier.fillMaxSize().padding(4.dp), fit = true, onState = { ok = it })
                }
            }
        }
        if (favourites.isNotEmpty()) {
            Spacer(Modifier.width(18.dp))
            Box(Modifier.width(1.dp).height(40.dp).background(Thor.Line))
            Spacer(Modifier.width(18.dp))
        }
        CrestButton(
            label = stringResource(R.string.thor_sports_add_team),
            modifier = (if (favourites.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier).then(memory.track("fav:add")).focusProperties { this.up = up },
            round = true,
            onClick = onAdd,
        ) {
            Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        if (favourites.isEmpty()) {
            // Nothing followed yet: offer the teams in the featured game.
            Spacer(Modifier.width(14.dp))
            if (suggestions.isEmpty()) ThorText(stringResource(R.string.thor_sports_my_teams_hint), 14.sp, Thor.Muted, lines = 2)
            suggestions.forEach { t ->
                ThorButton(stringResource(R.string.thor_sports_follow_team, t.nick), quiet = true, modifier = Modifier.padding(end = 8.dp).focusProperties { this.up = up }) {
                    SportsRepository.toggleFavourite(t)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CrestButton(label: String, modifier: Modifier, round: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = if (round) CircleShape else Thor.Cut
    Box(
        modifier
            .size(60.dp)
            .clip(shape)
            .background(if (focused) Thor.CardHi else Color.Transparent)
            .border(if (focused) 3.dp else if (round) 2.dp else 0.dp, if (focused) Thor.Paper else Color.White.copy(alpha = 0.5f), shape)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Follow or unfollow the teams playing on this day. */
@Composable
private fun TeamPicker(games: List<Game>, favourites: List<FavTeam>, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val teams = remember(games) {
        games.flatMap { g -> listOf(g.away, g.home).map { g to it } }.distinctBy { (g, t) -> SportsRepository.favKey(g, t) }
            .sortedBy { (g, t) -> g.league.label + t.label() }
    }
    val first = remember { FocusRequester() }
    val done = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { if (teams.isNotEmpty()) first.requestFocus() else done.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Thor.Ink.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(560.dp).height(440.dp).clip(Thor.Soft).background(Thor.Card).padding(24.dp)) {
            ThorText(stringResource(R.string.thor_sports_follow_title), 26.sp, Color.White, FontWeight.Black)
            ThorText(stringResource(R.string.thor_sports_follow_hint), 14.sp, Thor.Muted, lines = 2, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            if (teams.isEmpty()) ThorText(stringResource(R.string.thor_sports_follow_none), 16.sp, Thor.Muted, lines = 3)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(teams, key = { (g, t) -> SportsRepository.favKey(g, t) }) { (g, t) ->
                    val key = SportsRepository.favKey(g, t)
                    val isFirst = SportsRepository.favKey(teams.first().first, teams.first().second) == key
                    PickerRow(t, g.league.label, favourites.any { it.key == key }, if (isFirst) Modifier.focusRequester(first) else Modifier) {
                        SportsRepository.toggleFavourite(FavTeam.of(g, t))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ThorButton(stringResource(R.string.thor_done), primary = true, modifier = Modifier.focusRequester(done), onClick = onClose)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PickerRow(t: Team, league: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().height(52.dp).clip(Thor.Cut)
            .background(if (focused) Thor.Paper else Thor.CardHi)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Crest(t, 34.dp)
        Spacer(Modifier.width(12.dp))
        ThorText(t.name, 17.sp, if (focused) Thor.Ink else Color.White, FontWeight.Bold, modifier = Modifier.weight(1f))
        ThorText(league, 13.sp, if (focused) Thor.Ink else Thor.Muted)
        Spacer(Modifier.width(12.dp))
        if (on) Icon(Icons.Default.Check, contentDescription = stringResource(R.string.thor_sports_following), tint = if (focused) Thor.Ink else Thor.SportsAccent, modifier = Modifier.size(22.dp))
    }
}

// ------------------------------------------------------------------------------------------------ where to watch

@Composable
private fun WatchSheet(
    nav: NavHostController,
    game: Game?,
    hideScores: Boolean,
    channels: List<LiveChannel>,
    programs: Map<String, List<LiveProgram>>,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    val options by produceState<List<WatchOption>?>(null, game?.key, channels, programs) {
        value = if (game == null) emptyList() else withContext(Dispatchers.Default) { SportsRepository.watchOptions(game, channels, programs) }
    }
    LaunchedEffect(options != null) { delay(60); runCatching { first.requestFocus() } }
    val now = rememberNow()
    Box(Modifier.fillMaxSize().background(Thor.Ink.copy(alpha = 0.6f)), contentAlignment = Alignment.CenterEnd) {
        Column(Modifier.fillMaxHeight().width(440.dp).background(Thor.Card).padding(26.dp)) {
            Kicker(stringResource(R.string.thor_sports_where_to_watch), Thor.SportsAccent)
            Spacer(Modifier.height(8.dp))
            if (game == null) {
                ThorText(stringResource(R.string.thor_sports_game_gone), 18.sp, Color.White, FontWeight.Bold, lines = 3)
                Spacer(Modifier.height(16.dp))
                ThorButton(stringResource(R.string.thor_close), primary = true, modifier = Modifier.focusRequester(first), onClick = onClose)
                return@Column
            }
            val showScore = game.hasScore && !hideScores
            ThorText(
                "${game.away.label()}${if (showScore) " ${game.away.score}" else ""}  ·  ${game.home.label()}${if (showScore) " ${game.home.score}" else ""}",
                24.sp, Color.White, FontWeight.Black, lines = 2,
            )
            Spacer(Modifier.height(4.dp))
            Status(game, 15)
            if (game.networks.isNotEmpty()) ThorText(stringResource(R.string.thor_sports_on_networks, game.networks.joinToString(", ")), 14.sp, Thor.Paper, lines = 2, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(16.dp))
            val list = options
            when {
                channels.isEmpty() -> {
                    ThorText(stringResource(R.string.thor_sports_no_playlist), 16.sp, Thor.Muted, lines = 4)
                    Spacer(Modifier.height(14.dp))
                    ThorButton(stringResource(R.string.thor_sports_setup_live), icon = Icons.Default.LiveTv, primary = true, modifier = Modifier.focusRequester(first)) {
                        onClose()
                        nav.navigate(ThorRoutes.LIVE)
                    }
                }
                list == null -> ThorText(stringResource(R.string.thor_sports_matching), 16.sp, Thor.Muted)
                list.isEmpty() -> {
                    ThorText(
                        stringResource(R.string.thor_sports_no_match, game.networks.joinToString(", ").ifBlank { stringResource(R.string.thor_sports_its_broadcast) }),
                        16.sp, Thor.Muted, lines = 5,
                    )
                    Spacer(Modifier.height(14.dp))
                    ThorButton(stringResource(R.string.thor_sports_browse_channels), icon = Icons.Default.LiveTv, primary = true, modifier = Modifier.focusRequester(first)) {
                        onClose()
                        nav.navigate(ThorRoutes.LIVE)
                    }
                }
                else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list, key = { it.channel.key }) { o ->
                        ChannelRow(o, now, if (o.channel.key == list.first().channel.key) Modifier.focusRequester(first) else Modifier) {
                            onClose()
                            playChannel(nav, o.channel)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ThorButton(stringResource(R.string.thor_close), quiet = true, onClick = onClose)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelRow(o: WatchOption, now: Long, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val current = o.program ?: LiveRepository.nowNext(o.channel, now).first
    Row(
        modifier.fillMaxWidth().clip(Thor.Cut)
            .background(if (focused) Thor.Paper else Thor.CardHi)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(64.dp, 38.dp).clip(Thor.Cut).background(Color.White.copy(alpha = 0.9f)), contentAlignment = Alignment.Center) {
            ThorText(o.channel.name.take(4), 12.sp, Thor.Ink, FontWeight.Bold)
            ThorArt(o.channel.logo, Modifier.fillMaxSize().padding(3.dp), fit = true)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            ThorText(o.channel.name, 16.sp, if (focused) Thor.Ink else Color.White, FontWeight.Bold)
            current?.let { ThorText(it.title, 13.sp, if (focused) Thor.Ink.copy(alpha = 0.75f) else Thor.Muted) }
            ThorText(
                stringResource(if (o.confirmed) R.string.thor_sports_in_guide else R.string.thor_sports_name_match),
                12.sp,
                when {
                    o.confirmed && focused -> Color(0xFF0B6B3A)
                    o.confirmed -> Color(0xFF6BE3A2)
                    focused -> Thor.Ink.copy(alpha = 0.6f)
                    else -> Thor.Dim
                },
                FontWeight.Bold,
            )
        }
    }
}


// ------------------------------------------------------------------------------------------------ header

@Composable
private fun SportsTitleLine(day: Int, hideScores: Boolean, memory: FocusMemory) {
    val now = rememberNow(15_000L)
    Row(Modifier.fillMaxWidth().padding(start = Thor.PageX, end = Thor.PageX, top = Thor.PageTop), verticalAlignment = Alignment.CenterVertically) {
        ThorText(stringResource(R.string.thor_sports_title), 34.sp, Color.White, FontWeight.Black)
        Spacer(Modifier.width(22.dp))
        listOf(R.string.thor_sports_yesterday, R.string.thor_sports_today, R.string.thor_sports_tomorrow).forEachIndexed { i, res ->
            ThorTab(stringResource(res), day == i - 1, Thor.Paper, modifier = memory.track("day:$i")) { SportsRepository.setDay(i - 1) }
        }
        Spacer(Modifier.weight(1f))
        ThorButton(
            stringResource(if (hideScores) R.string.thor_sports_show_scores else R.string.thor_sports_hide_scores),
            icon = if (hideScores) Icons.Default.Visibility else Icons.Default.VisibilityOff,
            quiet = true,
            state = stringResource(if (hideScores) R.string.thor_sports_scores_hidden else R.string.thor_sports_scores_shown),
            modifier = memory.track("hide"),
        ) { SportsRepository.setHideScores(!hideScores) }
        Spacer(Modifier.width(14.dp))
        com.nuvio.tv.thor.avatar.NuvitarPresence()
        ThorText(clockText(now), 19.sp, Color.White, FontWeight.SemiBold, tabular = true)
    }
}

/**
 * The leagues on their own line, whole: labels are measured, as many as fit are shown, the selected one always among
 * them, and More opens the rest.
 */
@Composable
private fun LeagueTabs(leagues: List<League>, selected: String, memory: FocusMemory, onSelect: (String) -> Unit, onMore: () -> Unit) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val all = listOf("all" to stringResource(R.string.thor_sports_all)) + leagues.map { it.id to it.label }
    val moreLabel = stringResource(R.string.thor_sports_more)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(start = Thor.PageX - 12.dp, end = Thor.PageX, top = 4.dp)) {
        val style = androidx.compose.ui.text.TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold)
        fun widthOf(label: String): Float = with(density) { measurer.measure(label, style).size.width.toDp().value } + 24f + 4f
        val available = maxWidth.value
        val moreWidth = widthOf(moreLabel)
        var used = 0f
        val shown = ArrayList<Pair<String, String>>()
        for ((i, item) in all.withIndex()) {
            val w = widthOf(item.second)
            val needMore = i < all.lastIndex
            if (used + w + (if (needMore) moreWidth else 0f) > available && shown.isNotEmpty()) break
            shown += item
            used += w
        }
        // Keep the selected league in view: it takes the last place if it didn't fit.
        if (shown.none { it.first == selected }) all.firstOrNull { it.first == selected }?.let { sel -> if (shown.size > 1) shown[shown.lastIndex] = sel }
        val hidden = shown.size < all.size
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            shown.forEach { (id, label) ->
                ThorTab(label, selected == id, Thor.SportsAccent, modifier = memory.track("tab:$id"), onFocus = { onSelect(id) }) { onSelect(id) }
            }
            if (hidden) ThorTab(moreLabel, false, Thor.SportsAccent, modifier = memory.track("tab:more"), onClick = onMore)
        }
    }
}

@Composable
private fun LeagueSheet(leagues: List<League>, selected: String, onPick: (String) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Thor.Ink.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(460.dp).clip(Thor.Soft).background(Thor.Card).padding(24.dp)) {
            ThorText(stringResource(R.string.thor_sports_all_leagues), 24.sp, Color.White, FontWeight.Black)
            Spacer(Modifier.height(12.dp))
            val all = listOf("all" to stringResource(R.string.thor_sports_all)) + leagues.map { it.id to it.label }
            LazyColumn(Modifier.height(320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(all, key = { it.first }) { (id, label) ->
                    ThorButton(
                        label, icon = if (id == selected) Icons.Default.Check else null, quiet = id != selected,
                        modifier = (if (id == all.first().first) Modifier.focusRequester(first) else Modifier).fillMaxWidth(),
                    ) { onPick(id) }
                }
            }
        }
    }
}
