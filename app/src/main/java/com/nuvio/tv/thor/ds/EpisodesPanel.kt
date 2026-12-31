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
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(seasons) { _, s ->
                    val on = s == season
                    Text(
                        if (s == 0) "Specials" else "Season $s",
                        color = if (on) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (on) accent else DualSurfaceRaised)
                            .clickable { EpisodesPick.pick(s) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            itemsIndexed(shown) { index, ep ->
                val current = ep.season == state.seasonNumber && ep.episode == state.episodeNumber
                val focused = index == focusedIndex
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (current) accent.copy(alpha = 0.16f) else DualSurface)
                        .border(1.dp, if (focused) accent else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable { onPick(index, ep) }
                        .padding(8.dp),
                ) {
                    Box(Modifier.size(width = 96.dp, height = 54.dp).clip(RoundedCornerShape(8.dp)).background(DualSurfaceRaised)) {
                        if (ep.thumbnail != null) {
                            AsyncImage(ep.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "E${ep.episode}" + (ep.runtimeMin?.let { " · ${it}m" } ?: "") + if (current) " · Playing" else "",
                            color = if (current) accent else DualMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        )
                        Text(ep.title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            item {
                Text(
                    "All episodes", color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenAll).padding(12.dp),
                )
            }
        }
    }
}
