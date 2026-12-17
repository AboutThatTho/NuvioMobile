package com.nuvio.tv.thor.media

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.nuvio.tv.R
import com.nuvio.tv.thor.live.clockText
import com.nuvio.tv.thor.live.rememberNow
import com.nuvio.tv.thor.ui.redesign.FocusMemory
import com.nuvio.tv.thor.ui.redesign.HeroScrim
import com.nuvio.tv.thor.ui.redesign.Kicker
import com.nuvio.tv.thor.ui.redesign.Notice
import com.nuvio.tv.thor.ui.redesign.NoticeCard
import com.nuvio.tv.thor.ui.redesign.RestoreFocus
import com.nuvio.tv.thor.ui.redesign.Thor
import com.nuvio.tv.thor.ui.redesign.ThorArt
import com.nuvio.tv.thor.ui.redesign.ThorButton
import com.nuvio.tv.thor.ui.redesign.ThorHeader
import com.nuvio.tv.thor.ui.redesign.ThorTab
import com.nuvio.tv.thor.ui.redesign.ThorText
import com.nuvio.tv.thor.ui.redesign.rememberFocusMemory
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** A list that loads on its own: still loading, loaded, or failed (with its own Retry). */
private sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String?) : Load<Nothing>
}

private fun <T> Result<T>.toLoad(): Load<T> = fold({ Load.Ready(it) }, { Load.Failed(it.message) })

/** The show at the top: where you left off, or else something new today. */
private sealed interface Lead {
    val anime: Anime?
    data class Continue(val resume: AnimeData.Resume, override val anime: Anime?) : Lead
    data class Fresh(override val anime: Anime, val episode: AiringEpisode?) : Lead
}

/**
 * Anime: one show fills the top (the episode you were watching, with your progress, or else a new episode today),
 * then the schedule (English dub or Japanese, today, tomorrow or the week, as landscape episode cards with local
 * times), then trending, this season, top rated, all-time popular and movies. Every list loads on its own.
 */
@Composable
fun AnimeScreen(nav: NavHostController) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AnimeData.init(context) }
    val scope = rememberCoroutineScope()
    val now = rememberNow(60_000L)
    // Midnight rollover: "today" moves on by itself.
    val today = remember(now / 60_000L) { LocalDate.now() }
    val memory = rememberFocusMemory("anime")

    var dayChoice by rememberSaveable { mutableIntStateOf(AnimeData.lastDay.coerceIn(0, 2)) }
    var dub by rememberSaveable { mutableStateOf(AnimeData.lastDub) }
    var scheduleRetry by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf<String?>(null) }
    var help by remember { mutableStateOf(false) }

    val schedule by produceState<Load<List<AiringEpisode>>>(Load.Loading, today, dayChoice, dub, scheduleRetry) {
        value = Load.Loading
        val result = when (dayChoice) {
            0 -> AnimeData.airingResult(today, dub)
            1 -> AnimeData.airingResult(today.plusDays(1), dub)
            else -> AnimeData.week(today, 7, dub)
        }
        // Cards need wide art: AniList banners for the shows, in batches.
        value = result.map { list ->
            val enriched = runCatching { AnimeData.enrichAll(list.map { it.anime }) }.getOrNull()
            if (enriched == null) list else list.mapIndexed { i, e -> e.copy(anime = enriched.getOrNull(i) ?: e.anime) }
        }.toLoad()
    }
    val shelfRetry = remember { mutableStateOf(0) }
    val shelves = AnimeData.Shelf.entries.associateWith { s ->
        produceState<Load<List<Anime>>>(Load.Loading, s, shelfRetry.value) { value = AnimeData.shelfResult(s).toLoad() }.value
    }
    val todayDub by produceState<List<AiringEpisode>>(emptyList(), today) { value = AnimeData.airingResult(today, true).getOrDefault(emptyList()) }

    // The lead: your unfinished anime episode, else the first new dub today, else the top trending show.
    val titles = remember(shelves.values.toList(), todayDub) {
        (shelves.values.filterIsInstance<Load.Ready<List<Anime>>>().flatMap { it.value } + todayDub.map { it.anime }).flatMap { listOf(it.title, it.romaji) }
    }
    val lead by produceState<Lead?>(null, titles.size > 0, todayDub) {
        val resume = runCatching { AnimeData.resume(titles) }.getOrNull()
        value = when {
            resume != null -> Lead.Continue(resume, null)
            todayDub.isNotEmpty() -> {
                val pick = todayDub.firstOrNull { it.atMs <= System.currentTimeMillis() } ?: todayDub.first()
                Lead.Fresh(runCatching { AnimeData.enrich(pick.anime) }.getOrDefault(pick.anime), pick)
            }
            else -> (shelves[AnimeData.Shelf.Trending] as? Load.Ready)?.value?.firstOrNull()?.let { Lead.Fresh(it, null) }
        }
    }

    fun open(a: Anime) {
        note = context.getString(R.string.thor_anime_opening, a.title)
        scope.launch {
            val found = AnimeData.imdbIdFor(a)
            if (found != null) {
                note = null
                nav.navigate(Screen.Detail.createRoute(found.first, found.second))
            } else {
                note = context.getString(R.string.thor_anime_not_found, a.title)
            }
        }
    }

    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize().background(Thor.Ink)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 40.dp)) {
            item(key = "hero") {
                Hero(lead, now, note, memory, onResume = { r ->
                    val p = r.progress
                    nav.navigate(
                        Screen.Stream.createRoute(
                            videoId = p.videoId, contentType = "series", title = p.name, poster = p.poster, backdrop = p.backdrop, logo = p.logo,
                            season = p.season, episode = p.episode, episodeName = p.episodeTitle, contentId = p.contentId, contentName = p.name,
                            returnToDetailOnBack = true, profileId = com.nuvio.tv.core.profile.ActiveProfile.id,
                        ),
                    )
                }, onEpisodes = { r ->
                    nav.navigate(Screen.Detail.createRoute(r.progress.contentId, "series", returnFocusSeason = r.progress.season, returnFocusEpisode = r.progress.episode))
                }, onOpen = ::open)
            }
            item(key = "schedule") { Column {
                ScheduleHeader(dub, dayChoice, memory, onDub = { dub = it; AnimeData.lastDub = it }, onDay = { dayChoice = it; AnimeData.lastDay = it })
                when (val s = schedule) {
                    Load.Loading -> PlaceholderCards()
                    is Load.Failed -> Box(Modifier.padding(horizontal = Thor.PageX)) {
                        NoticeCard(
                            if (dub && AnimeData.dubProblem != null) Notice(stringResource(R.string.thor_anime_dub_failed), stringResource(R.string.thor_anime_dub_setup), { help = true })
                            else Notice(stringResource(R.string.thor_anime_schedule_failed), stringResource(R.string.thor_retry), { scheduleRetry++ }, retry = true),
                        )
                    }
                    is Load.Ready -> if (s.value.isEmpty()) Box(Modifier.padding(horizontal = Thor.PageX)) {
                        NoticeCard(Notice(stringResource(if (dub) R.string.thor_anime_no_dubs else R.string.thor_anime_no_episodes), stringResource(R.string.thor_anime_this_week), { dayChoice = 2 }))
                    } else EpisodeCards(s.value, now, showDay = dayChoice == 2, memory = memory, onOpen = { open(it.anime) })
                }
            } }
            for (s in AnimeData.Shelf.entries) {
                item(key = "shelf:${s.name}") {
                    PosterShelf(shelfTitle(s), shelves[s] ?: Load.Loading, now, memory, "shelf:${s.name}", onRetry = { shelfRetry.value++ }, onOpen = ::open)
                }
            }
        }
        AnimatedVisibility(help, enter = fadeIn(), exit = fadeOut()) { DubHelp { help = false } }
    }
    RestoreFocus(memory, fallback = "hero:primary", ready = !help && lead != null)
}

// ------------------------------------------------------------------------------------------------ the hero

@Composable
private fun Hero(
    lead: Lead?,
    now: Long,
    note: String?,
    memory: FocusMemory,
    onResume: (AnimeData.Resume) -> Unit,
    onEpisodes: (AnimeData.Resume) -> Unit,
    onOpen: (Anime) -> Unit,
) {
    // Wide art and a title logo: from your progress when resuming, else Cinemeta via the show's IMDb id.
    val art by produceState<AnimeData.Art?>(null, lead) {
        value = when (lead) {
            is Lead.Continue -> {
                val p = lead.resume.progress
                if (p.backdrop != null && p.logo != null) AnimeData.Art(p.backdrop, p.logo)
                else AnimeData.artFor(p.contentId, "series").let { AnimeData.Art(p.backdrop ?: it.backdrop, p.logo ?: it.logo) }
            }
            is Lead.Fresh -> AnimeData.imdbIdFor(lead.anime)?.let { (id, type) -> AnimeData.artFor(id, type) }
            null -> null
        }
    }
    val fallbackArt = when (lead) {
        is Lead.Fresh -> lead.anime.banner ?: lead.anime.poster
        is Lead.Continue -> lead.resume.progress.poster
        null -> null
    }
    val glow = (lead?.anime?.color?.let { Thor.parse(it) }) ?: Thor.AnimeAccent
    // At least 304 dp, and taller when the title, episode, progress and buttons need it: the buttons are never covered.
    Box(Modifier.fillMaxWidth().heightIn(min = 304.dp)) {
        Box(Modifier.matchParentSize().background(Brush.radialGradient(listOf(glow.copy(alpha = 0.35f), Color.Transparent), radius = 1300f)))
        Box(Modifier.matchParentSize()) {
            Crossfade(art?.backdrop ?: fallbackArt, animationSpec = tween(400), label = "animeArt", modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(0.8f).fillMaxHeight()) { url ->
                Box(Modifier.fillMaxSize()) { ThorArt(url, Modifier.matchParentSize(), bias = 0.7f) }
            }
        }
        HeroScrim(left = 1f, mid = 0.7f, bottom = 1f)
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            ThorHeader(stringResource(R.string.thor_anime_title))
            Column(Modifier.padding(start = Thor.PageX, top = 14.dp).widthIn(max = 470.dp)) {
                when (lead) {
                    null -> {
                        Kicker(stringResource(R.string.thor_anime_title), Thor.AnimeAccent)
                        Spacer(Modifier.height(10.dp))
                        ThorText(stringResource(R.string.thor_anime_loading), 22.sp, Thor.Muted, FontWeight.SemiBold, lines = 2)
                    }
                    is Lead.Continue -> {
                        val p = lead.resume.progress
                        Kicker(stringResource(R.string.thor_anime_continue), Thor.AnimeAccent)
                        Spacer(Modifier.height(8.dp))
                        TitleArt(art?.logo, p.name)
                        Spacer(Modifier.height(8.dp))
                        ThorText(
                            listOfNotNull(
                                stringResource(R.string.thor_anime_season_episode, p.season ?: 1, p.episode ?: 1),
                                p.episodeTitle?.takeIf { it.isNotBlank() },
                            ).joinToString("  •  "),
                            19.sp, Color.White, FontWeight.Bold,
                        )
                        lead.resume.fraction?.let { f ->
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(230.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.22f))) {
                                    Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(Thor.AnimeAccent))
                                }
                                lead.resume.leftMs?.let { left ->
                                    Spacer(Modifier.width(12.dp))
                                    ThorText(stringResource(R.string.thor_anime_min_left, ((left + 59_999) / 60_000).toInt()), 14.sp, Thor.Muted)
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ThorButton(stringResource(R.string.thor_anime_resume), icon = Icons.Default.PlayArrow, primary = true, modifier = memory.track("hero:primary")) { onResume(lead.resume) }
                            ThorButton(stringResource(R.string.thor_anime_episodes), quiet = true, modifier = memory.track("hero:episodes")) { onEpisodes(lead.resume) }
                        }
                    }
                    is Lead.Fresh -> {
                        val a = lead.anime
                        val e = lead.episode
                        Kicker(
                            if (e != null) stringResource(if (e.atMs <= now) R.string.thor_anime_new_today_dub else R.string.thor_anime_tonight_dub)
                            else stringResource(R.string.thor_anime_trending_now),
                            Thor.AnimeAccent,
                        )
                        Spacer(Modifier.height(8.dp))
                        TitleArt(art?.logo, a.title)
                        Spacer(Modifier.height(8.dp))
                        ThorText(
                            listOfNotNull(
                                e?.let { stringResource(R.string.thor_anime_episode_n, it.episode) },
                                e?.let { if (it.atMs <= now) stringResource(R.string.thor_anime_out_now) else clockText(it.atMs) },
                                a.genres.take(2).joinToString(", ").ifBlank { null },
                                a.score?.let { stringResource(R.string.thor_anime_liked, it) },
                            ).joinToString("  •  "),
                            18.sp, Color.White, FontWeight.Bold,
                        )
                        a.description?.let { ThorText(it, 14.sp, Thor.Muted, lines = 2, modifier = Modifier.padding(top = 8.dp)) }
                        Spacer(Modifier.height(16.dp))
                        ThorButton(stringResource(R.string.thor_anime_view_show), icon = Icons.Default.PlayArrow, primary = true, modifier = memory.track("hero:primary")) { onOpen(a) }
                    }
                }
                note?.let { ThorText(it, 13.sp, Thor.Paper, lines = 2, modifier = Modifier.padding(top = 10.dp)) }
            }
        }
    }
}

/**
 * The show's own title logo when there is one, else its name in big type. The logo is requested once at its final
 * size (360 × 96 dp, fitted) and stays invisible until it has loaded, so a half-decoded or failed logo never shows;
 * success is remembered per URL.
 */
@Composable
private fun TitleArt(logo: String?, title: String) {
    var ok by remember(logo) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { contentDescription = title }, contentAlignment = Alignment.CenterStart) {
        if (!ok) ThorText(title, 44.sp, Color.White, FontWeight.Black, lines = 2)
        if (logo != null) Box(Modifier.width(360.dp).height(96.dp).alpha(if (ok) 1f else 0f)) {
            ThorArt(logo, Modifier.matchParentSize(), fit = true, fitAlign = Alignment.CenterStart, onState = { ok = it })
        }
    }
}

// ------------------------------------------------------------------------------------------------ the schedule

@Composable
private fun ScheduleHeader(dub: Boolean, day: Int, memory: FocusMemory, onDub: (Boolean) -> Unit, onDay: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = Thor.PageX, end = Thor.PageX - 12.dp, top = 0.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ThorText(stringResource(if (dub) R.string.thor_anime_dub_schedule else R.string.thor_anime_jp_schedule), 26.sp, Color.White, FontWeight.Black, modifier = Modifier.weight(1f))
        ThorTab(stringResource(R.string.thor_anime_dub), dub, Thor.AnimeAccent, modifier = memory.track("lang:dub")) { onDub(true) }
        ThorTab(stringResource(R.string.thor_anime_japanese), !dub, Thor.AnimeAccent, modifier = memory.track("lang:jp")) { onDub(false) }
        Spacer(Modifier.width(18.dp))
        Box(Modifier.width(1.dp).height(24.dp).background(Thor.Line))
        Spacer(Modifier.width(10.dp))
        listOf(R.string.thor_anime_today, R.string.thor_anime_tomorrow, R.string.thor_anime_this_week).forEachIndexed { i, res ->
            ThorTab(stringResource(res), day == i, Thor.AnimeAccent, modifier = memory.track("day:$i")) { onDay(i) }
        }
    }
}

@Composable
private fun EpisodeCards(list: List<AiringEpisode>, now: Long, showDay: Boolean, memory: FocusMemory, onOpen: (AiringEpisode) -> Unit) {
    // Four cards across, as wide as the page allows.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Four whole cards and a deliberate peek at the fifth (not a sliver): width measured after the rail and insets.
        val width = (maxWidth - Thor.PageX - 14.dp * 4) / 4.3f
        LazyRow(contentPadding = PaddingValues(horizontal = Thor.PageX), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // Keyed by show, episode, language and time: the calendar keeps every airing.
            items(list, key = { it.anime.romaji + "|" + it.episode + "|" + it.kind + "|" + it.atMs }) { e ->
                EpisodeCard(e, now, showDay, width, memory.track("ep:${e.anime.romaji}|${e.episode}|${e.kind}|${e.atMs}")) { onOpen(e) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpisodeCard(e: AiringEpisode, now: Long, showDay: Boolean, width: androidx.compose.ui.unit.Dp, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val out = e.atMs <= now
    val time = (if (showDay) dayText(e.atMs) + " " else "") + clockText(e.atMs)
    Column(Modifier.width(width)) {
        Box(
            modifier
                .fillMaxWidth()
                .aspectRatio(16f / 8.5f)
                .clip(Thor.Cut)
                .background(Brush.linearGradient(listOf(Thor.colorFor(e.anime.title).copy(alpha = 0.6f), Thor.Card)))
                .border(if (focused) 3.dp else 0.dp, if (focused) Thor.Paper else Color.Transparent, Thor.Cut)
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = "${e.anime.title}, episode ${e.episode}, $time" }
                .combinedClickable(onClick = onClick),
        ) {
            ThorText(e.anime.title, 16.sp, Color.White.copy(alpha = 0.75f), FontWeight.Bold, lines = 3, modifier = Modifier.padding(12.dp))
            ThorArt(e.anime.banner ?: e.anime.poster, Modifier.matchParentSize(), bias = 0.3f)
            if (out && !showDay) Box(Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(4.dp)).background(Thor.AnimeAccent).padding(horizontal = 6.dp, vertical = 2.dp)) {
                ThorText(stringResource(R.string.thor_anime_new), 11.sp, Thor.Ink, FontWeight.Black)
            }
        }
        Spacer(Modifier.height(6.dp))
        // Two lines, so long titles keep the words that tell them apart.
        ThorText(e.anime.title, 16.sp, if (focused) Thor.Paper else Color.White, FontWeight.Bold, lines = 2)
        ThorText(stringResource(R.string.thor_anime_ep_time, e.episode, if (out && !showDay) stringResource(R.string.thor_anime_out_now) else time), 15.sp, Thor.AnimeAccent, FontWeight.Bold, tabular = true)
    }
}

@Composable
private fun PlaceholderCards() {
    Row(Modifier.padding(horizontal = Thor.PageX), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(4) { Box(Modifier.width(214.dp).aspectRatio(16f / 9f).clip(Thor.Cut).background(Thor.Card)) }
    }
    Spacer(Modifier.height(48.dp))
}

// ------------------------------------------------------------------------------------------------ shelves

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PosterShelf(title: String, load: Load<List<Anime>>, now: Long, memory: FocusMemory, key: String, onRetry: () -> Unit, onOpen: (Anime) -> Unit) {
    Column(Modifier.padding(top = 22.dp)) {
        ThorText(title, 22.sp, Color.White, FontWeight.Black, modifier = Modifier.padding(start = Thor.PageX, bottom = 10.dp))
        when (load) {
            Load.Loading -> Row(Modifier.padding(horizontal = Thor.PageX), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(6) { Box(Modifier.width(120.dp).height(180.dp).clip(Thor.Cut).background(Thor.Card)) }
            }
            is Load.Failed -> Box(Modifier.padding(horizontal = Thor.PageX)) {
                NoticeCard(Notice(stringResource(R.string.thor_anime_list_failed), stringResource(R.string.thor_retry), onRetry, retry = true))
            }
            is Load.Ready -> if (load.value.isEmpty()) Box(Modifier.padding(horizontal = Thor.PageX)) {
                NoticeCard(Notice(stringResource(R.string.thor_anime_list_empty)))
            } else LazyRow(contentPadding = PaddingValues(horizontal = Thor.PageX), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(load.value, key = { it.romaji + "|" + it.year }) { a ->
                    var focused by remember { mutableStateOf(false) }
                    Column(Modifier.width(120.dp)) {
                        Box(
                            memory.track("$key:${a.romaji}|${a.year}")
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(Thor.Cut)
                                .background(Thor.Card)
                                .border(if (focused) 3.dp else 0.dp, if (focused) Thor.Paper else Color.Transparent, Thor.Cut)
                                .onFocusChanged { focused = it.isFocused }
                                .semantics { contentDescription = a.title }
                                .combinedClickable { onOpen(a) },
                        ) {
                            ThorText(a.title, 14.sp, Thor.Muted, FontWeight.Bold, lines = 4, modifier = Modifier.padding(10.dp))
                            ThorArt(a.poster, Modifier.matchParentSize())
                        }
                        Spacer(Modifier.height(6.dp))
                        ThorText(a.title, 14.sp, if (focused) Thor.Paper else Color.White, FontWeight.SemiBold)
                        ThorText(
                            a.nextAt?.let { at -> stringResource(R.string.thor_anime_next_ep, a.nextEpisode ?: 0, inText(at, now)) }
                                ?: listOfNotNull(a.year?.toString(), a.genres.firstOrNull()).joinToString(" · "),
                            12.sp, Thor.Dim,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun shelfTitle(s: AnimeData.Shelf) = stringResource(
    when (s) {
        AnimeData.Shelf.Trending -> R.string.thor_anime_trending
        AnimeData.Shelf.Season -> R.string.thor_anime_season
        AnimeData.Shelf.Popular -> R.string.thor_anime_popular
        AnimeData.Shelf.Top -> R.string.thor_anime_top
        AnimeData.Shelf.Movies -> R.string.thor_anime_movies
    },
)

private fun dayText(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    return d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
}

private fun inText(at: Long, now: Long): String {
    val hours = ((at - now) / 3_600_000L).coerceAtLeast(0)
    return if (hours >= 24) "${hours / 24}d" else "${hours}h"
}

/**
 * The dub schedule needs AnimeSchedule.net; if it refuses, a free token fixes it. Paste it on your phone (scan the
 * code), or type or paste it right here (the Google TV app's keyboard can paste from a phone).
 */
@Composable
private fun DubHelp(onClose: () -> Unit) {
    val url = remember { com.nuvio.tv.thor.chat.PhoneChatServer.url()?.replace("/?k=", "/anime?k=") }
    val qr = remember(url) { url?.let { runCatching { com.nuvio.tv.core.qr.QrCodeGenerator.generate(it, 300, 1).asImageBitmap() }.getOrNull() } }
    androidx.activity.compose.BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Thor.Ink.copy(alpha = 0.9f)), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(Thor.Soft).background(Thor.Card).padding(28.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(540.dp)) {
                ThorText(stringResource(R.string.thor_anime_dub_help_title), 22.sp, Color.White, FontWeight.Black, lines = 2)
                Spacer(Modifier.height(8.dp))
                ThorText(stringResource(R.string.thor_anime_dub_help), 15.sp, Thor.Muted, lines = 6)
                Spacer(Modifier.height(14.dp))
                com.nuvio.tv.thor.ui.redesign.KeyField(
                    hint = stringResource(R.string.thor_anime_token_hint),
                    valid = { it.length >= 16 },
                    onSave = { AnimeData.token = it; onClose() },
                )
                Spacer(Modifier.height(12.dp))
                ThorButton(stringResource(R.string.thor_close), quiet = true, onClick = onClose)
            }
            Spacer(Modifier.width(24.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                qr?.let { Image(it, null, Modifier.size(170.dp).clip(Thor.Cut).background(Color.White).padding(6.dp)) }
                url?.let { ThorText(it.substringBefore("?k=").removePrefix("http://"), 12.sp, Thor.Dim, modifier = Modifier.padding(top = 6.dp)) }
            }
        }
    }
}
