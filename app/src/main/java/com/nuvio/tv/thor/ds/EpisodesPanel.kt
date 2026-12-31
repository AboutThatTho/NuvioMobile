package com.nuvio.tv.thor.ds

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Which season the Episodes tab shows (null: the one playing). Shared with the controller. */
internal object EpisodesPick {
    private val mutableSeason = MutableStateFlow<Int?>(null)
    val season: StateFlow<Int?> = mutableSeason
    fun pick(season: Int?) { mutableSeason.value = season }

    fun seasonOf(state: DualScreenPlayerState): Int? = season.value?.takeIf { s -> state.episodes.any { it.season == s } } ?: state.seasonNumber
    fun shown(state: DualScreenPlayerState): List<DualScreenEpisode> {
        val s = seasonOf(state)
        return state.episodes.filter { it.season == s }.sortedBy { it.episode }
    }
}

/**
 * The Episodes tab: the season's episodes with their stills, the one playing marked; tap one to play it (its source is
 * found the way the player's own episode list finds it: auto-play when it's on, else its sources show on the top screen).
 * Seasons along the top; "All episodes" opens the player's own list.
 */
@Composable
internal fun EpisodesPanel(
    state: DualScreenPlayerState,
    focusedIndex: Int,
    accent: Color,
    onOpenAll: () -> Unit,
    onPick: (Int, DualScreenEpisode) -> Unit,
) {
    @Suppress("UNUSED_VARIABLE") val picked by EpisodesPick.season.collectAsState()
    if (state.episodes.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("The episode list loads from the player.", color = DualMuted, fontSize = 13.sp)
            Text(
                "Load episodes", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(accent).clickable(onClick = onOpenAll)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        return
    }
    val season = EpisodesPick.seasonOf(state)
    val seasons = state.episodes.map { it.season }.distinct().sorted()
    val shown = EpisodesPick.shown(state)
    val list = rememberLazyListState()
    LaunchedEffect(season, state.episodeNumber) {
        val at = shown.indexOfFirst { it.season == state.seasonNumber && it.episode == state.episodeNumber }
        if (at >= 0) list.scrollToItem((at - 1).coerceAtLeast(0))
    }
    LaunchedEffect(focusedIndex) { if (focusedIndex in shown.indices) list.animateScrollToItem((focusedIndex - 1).coerceAtLeast(0)) }
    Column(Modifier.fillMaxSize()) {
        if (seasons.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(px(13f))) {
                itemsIndexed(seasons) { _, s ->
                    val on = s == season
                    Box(
                        Modifier.height(px(100f)).clip(RoundedCornerShape(px(30f))).background(if (on) V2.GOLD else V2.SURFACE)
                            .clickable { EpisodesPick.pick(s) }.padding(horizontal = px(36f)),
                        contentAlignment = Alignment.Center,
                    ) { Text(if (s == 0) "Specials" else "Season $s", color = if (on) V2.INK else V2.PAPER, fontSize = pxSp(33f), fontWeight = FontWeight.Bold) }
                }
            }
            Spacer(Modifier.height(px(15f)))
        }
        // The design's cards (v2 page 13): the still on the left, "03 The crossing", then "Playing" in gold or "Up next".
        val playingAt = shown.indexOfFirst { it.season == state.seasonNumber && it.episode == state.episodeNumber }
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(px(15f)), modifier = Modifier.weight(1f)) {
            itemsIndexed(shown) { index, ep ->
                val current = index == playingAt
                val next = playingAt >= 0 && index == playingAt + 1
                val focused = index == focusedIndex
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(px(163f))
                        .clip(RoundedCornerShape(px(32f)))
                        .background(V2.SURFACE)
                        .border(if (focused) px(5f) else 0.dp, if (focused) V2.GOLD else Color.Transparent, RoundedCornerShape(px(32f)))
                        .clickable { onPick(index, ep) }
                        .padding(start = px(21f)),
                ) {
                    Box(Modifier.width(px(306f)).height(px(122f)).clip(RoundedCornerShape(px(10f))).background(V2.RAISED)) {
                        if (ep.thumbnail != null) {
                            AsyncImage(ep.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                    Spacer(Modifier.width(px(36f)))
                    Column(Modifier.weight(1f).padding(end = px(24f))) {
                        Text(
                            ep.episode.toString().padStart(2, '0') + " " + ep.title,
                            color = V2.PAPER, fontSize = pxSp(39f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        val minutes = ep.runtimeMin?.let { "$it min" }
                        val meta = listOfNotNull(if (current) "Playing" else if (next) "Up next" else null, minutes).joinToString(" · ")
                        if (meta.isNotEmpty()) Text(meta, color = if (current) V2.GOLD else V2.MUTED, fontSize = pxSp(34f), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
            item {
                Text(
                    "All episodes", color = V2.GOLD, fontSize = pxSp(34f), fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(px(30f))).clickable(onClick = onOpenAll).padding(px(30f)),
                )
            }
        }
    }
}
