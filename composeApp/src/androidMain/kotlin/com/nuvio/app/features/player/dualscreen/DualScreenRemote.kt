package com.nuvio.app.features.player.dualscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.automirrored.rounded.Toc
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Power
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

private val RemoteBackground = Color(0xFF050607)
private val RemoteSurface = Color(0xFF15181B)
private val RemoteSurfaceRaised = Color(0xFF1F2327)
private val RemoteMuted = Color(0xFF9AA1A8)

private enum class RemoteTab(val label: String) {
    Subtitles("Subtitles"),
    Audio("Audio"),
    More("More"),
}

/**
 * The touch remote shown on the second display while a video plays on the main one.
 */
@Composable
internal fun DualScreenRemote(
    state: DualScreenPlayerState,
    actions: DualScreenPlayerActions?,
    onHide: () -> Unit,
) {
    var blanked by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(RemoteTab.Subtitles) }
    val accent = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RemoteBackground),
    ) {
        state.artworkUrl?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(180.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(181.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to RemoteBackground.copy(alpha = 0.55f),
                            1f to RemoteBackground,
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            HeaderRow(
                state = state,
                onBlank = { blanked = true },
                onHide = onHide,
            )
            Spacer(Modifier.height(10.dp))
            Timeline(state = state, accent = accent, onSeekTo = { actions?.seekTo(it) })
            Spacer(Modifier.height(6.dp))
            TransportRow(state = state, accent = accent, actions = actions)

            if (state.skipLabel != null || state.nextEpisodeLabel != null) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    state.skipLabel?.let { label ->
                        PillButton(
                            label = label,
                            icon = Icons.Rounded.FastForward,
                            filled = true,
                            accent = accent,
                            modifier = Modifier.weight(1f),
                            onClick = { actions?.skip() },
                        )
                    }
                    state.nextEpisodeLabel?.let { label ->
                        PillButton(
                            label = label,
                            icon = Icons.Rounded.SkipNext,
                            filled = state.skipLabel == null,
                            accent = accent,
                            modifier = Modifier.weight(1f),
                            onClick = { actions?.playNextEpisode() },
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            TabSelector(selected = tab, accent = accent, onSelect = { tab = it })
            Spacer(Modifier.height(8.dp))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    RemoteTab.Subtitles -> TrackList(
                        tracks = state.subtitleTracks,
                        accent = accent,
                        offRow = "Off",
                        offSelected = state.subtitlesOff,
                        emptyText = "No subtitles found for this video yet.",
                        onOff = { actions?.selectSubtitle(null) },
                        onSelect = { actions?.selectSubtitle(it.key) },
                    )
                    RemoteTab.Audio -> TrackList(
                        tracks = state.audioTracks,
                        accent = accent,
                        offRow = null,
                        offSelected = false,
                        emptyText = "Audio tracks appear once the video has loaded.",
                        onOff = {},
                        onSelect = { actions?.selectAudio(it.key) },
                    )
                    RemoteTab.More -> MoreGrid(state = state, actions = actions)
                }
            }
        }

        if (blanked) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { blanked = false },
            ) {
                Text(
                    text = "Tap to wake",
                    color = Color.White.copy(alpha = 0.18f),
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun HeaderRow(
    state: DualScreenPlayerState,
    onBlank: () -> Unit,
    onHide: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.title,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            state.episodeLabel?.let {
                Text(
                    text = it,
                    color = RemoteMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SmallIconButton(icon = Icons.Default.Power, description = "Turn this screen dark", onClick = onBlank)
        Spacer(Modifier.width(6.dp))
        SmallIconButton(icon = Icons.Rounded.VisibilityOff, description = "Hide remote", onClick = onHide)
    }
}

@Composable
private fun Timeline(
    state: DualScreenPlayerState,
    accent: Color,
    onSeekTo: (Long) -> Unit,
) {
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(0L)
    val liveFraction = if (duration > 0L) (state.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val shownFraction = scrubFraction ?: liveFraction
    val shownPositionMs = if (duration > 0L) (shownFraction * duration).toLong() else state.positionMs

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = shownFraction,
            onValueChange = { scrubFraction = it },
            onValueChangeFinished = {
                scrubFraction?.let { fraction ->
                    if (duration > 0L) onSeekTo((fraction * duration).toLong())
                }
                scrubFraction = null
            },
            enabled = duration > 0L,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                disabledThumbColor = Color.White.copy(alpha = 0.3f),
                disabledInactiveTrackColor = Color.White.copy(alpha = 0.12f),
            ),
            modifier = Modifier.fillMaxWidth().height(32.dp),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(formatTime(shownPositionMs), color = Color.White, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            val remaining = if (duration > 0L) "-" + formatTime((duration - shownPositionMs).coerceAtLeast(0L)) else "--:--"
            Text(remaining, color = RemoteMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun TransportRow(
    state: DualScreenPlayerState,
    accent: Color,
    actions: DualScreenPlayerActions?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxWidth(),
    ) {
        RoundIconButton(Icons.Rounded.FastRewind, "Back 30 seconds", 46) { actions?.seekBy(-30_000L) }
        RoundIconButton(Icons.Rounded.Replay10, "Back 10 seconds", 50) { actions?.seekBy(-10_000L) }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(accent)
                .clickable { actions?.togglePlayback() },
        ) {
            Icon(
                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                tint = contentColorFor(accent),
                modifier = Modifier.size(40.dp),
            )
        }
        RoundIconButton(Icons.Rounded.Forward10, "Forward 10 seconds", 50) { actions?.seekBy(10_000L) }
        RoundIconButton(Icons.Rounded.FastForward, "Forward 30 seconds", 46) { actions?.seekBy(30_000L) }
    }
}

@Composable
private fun TabSelector(
    selected: RemoteTab,
    accent: Color,
    onSelect: (RemoteTab) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(RemoteSurface)
            .padding(4.dp),
    ) {
        RemoteTab.entries.forEach { tab ->
            val isSelected = tab == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) RemoteSurfaceRaised else Color.Transparent)
                    .clickable { onSelect(tab) },
            ) {
                Text(
                    text = tab.label,
                    color = if (isSelected) accent else RemoteMuted,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun TrackList(
    tracks: List<DualScreenTrack>,
    accent: Color,
    offRow: String?,
    offSelected: Boolean,
    emptyText: String,
    onOff: () -> Unit,
    onSelect: (DualScreenTrack) -> Unit,
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(bottom = 8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (offRow != null) {
            item(key = "off") {
                TrackRow(label = offRow, detail = null, selected = offSelected, accent = accent, onClick = onOff)
            }
        }
        if (tracks.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = emptyText,
                    color = RemoteMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                )
            }
        }
        items(tracks) { track ->
            TrackRow(
                label = track.label,
                detail = track.detail,
                selected = track.selected,
                accent = accent,
                onClick = { onSelect(track) },
            )
        }
    }
}

@Composable
private fun TrackRow(
    label: String,
    detail: String?,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accent.copy(alpha = 0.16f) else RemoteSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = if (selected) accent else Color.White,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    color = RemoteMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = accent, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun MoreGrid(
    state: DualScreenPlayerState,
    actions: DualScreenPlayerActions?,
) {
    val speedLabel = "Speed " + formatSpeed(state.playbackSpeed)
    val moreItems = buildList {
        add(MoreItem(speedLabel, Icons.Rounded.Speed) { actions?.cycleSpeed() })
        add(MoreItem(state.resizeModeLabel.ifBlank { "Resize" }, Icons.Rounded.Fullscreen) { actions?.cycleResizeMode() })
        if (state.hasEpisodes) add(MoreItem("Episodes", Icons.AutoMirrored.Rounded.ListAlt) { actions?.openEpisodes() })
        if (state.hasSources) add(MoreItem("Sources", Icons.Default.Layers) { actions?.openSources() })
        if (state.hasChapters) add(MoreItem("Chapters", Icons.AutoMirrored.Rounded.Toc) { actions?.openChapters() })
        add(MoreItem("Exit player", Icons.AutoMirrored.Rounded.ArrowBack) { actions?.exitPlayer() })
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(moreItems.chunked(2)) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { item ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(64.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(RemoteSurface)
                            .clickable(onClick = item.onClick),
                    ) {
                        Icon(item.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(item.label, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        item(key = "hint") {
            Text(
                text = "Episodes, Sources and Chapters open on the top screen.",
                color = RemoteMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
}

private data class MoreItem(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

@Composable
private fun PillButton(
    label: String,
    icon: ImageVector,
    filled: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val background = if (filled) accent else RemoteSurface
    val content = if (filled) contentColorFor(accent) else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(background)
            .border(1.dp, if (filled) Color.Transparent else Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = content, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RoundIconButton(
    icon: ImageVector,
    description: String,
    sizeDp: Int,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(RemoteSurface)
            .clickable(onClick = onClick),
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size((sizeDp * 0.52f).dp))
    }
}

@Composable
private fun SmallIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(RemoteSurface.copy(alpha = 0.85f))
            .clickable(onClick = onClick),
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

private fun contentColorFor(background: Color): Color {
    val luminance = 0.2126f * background.red + 0.7152f * background.green + 0.0722f * background.blue
    return if (luminance > 0.6f) Color.Black else Color.White
}

private fun formatSpeed(speed: Float): String {
    val rounded = kotlin.math.round(speed * 100f) / 100f
    val text = if (rounded % 1f == 0f) rounded.toInt().toString() else rounded.toString().trimEnd('0')
    return text + "x"
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
