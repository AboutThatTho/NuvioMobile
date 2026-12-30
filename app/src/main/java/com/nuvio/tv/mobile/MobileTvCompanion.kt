package com.nuvio.tv.mobile

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.music.bitchord.data.model.BrowseItem
import com.nuvio.tv.R
import com.nuvio.tv.core.party.PartyError
import com.nuvio.tv.core.tvlink.OnTvWatchParty
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.livetv.sports.GameDetails
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.ui.spokenSeekBar
import com.nuvio.tv.ui.screens.player.formatTime
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.YouTubePlayerViewModel
import com.nuvio.tv.youtube.YouTubeViewModel
import kotlinx.coroutines.delay

/*
 * The remote's other tab: a page about what the connected TV plays, so nothing has to cover the picture there. A nuTube
 * video has its comments, chapters and what comes next (MobileTvNuTube.kt), a song its queue (MobileTvMusic.kt), a game its score and stats (MobileTvGame.kt), a film or
 * episode its cast, chapters, sound and subtitles (MobileTvFilm.kt). A film also has the watch party's tab (MobileTvWatchParty.kt).
 */

internal enum class AboutTv { NUTUBE, MUSIC, GAME, FILM, WATCH_PARTY }

/** Which page there is about what the TV plays; null for none. */
internal fun TvState.about(): AboutTv? = when {
    nuTube.isNotEmpty() -> AboutTv.NUTUBE
    song.isNotEmpty() -> AboutTv.MUSIC
    game != null -> AboutTv.GAME
    film != null -> AboutTv.FILM
    party?.running == true && kind != TvState.Kind.VIDEO && kind != TvState.Kind.LIVE -> AboutTv.MUSIC // Waiting for its first song
    watchParty?.running == true -> AboutTv.WATCH_PARTY // Its film isn't on here yet
    else -> null
}

/** The watch party, where there is a tab for it: while a film or an episode is on, and as long as the TV is in one. */
private fun TvState.partyTab(): OnTvWatchParty? = watchParty?.takeIf { it.running || (film != null && it.blocked != PartyError.Unavailable) }

private enum class TvTab { PAGE, PARTY, REMOTE }

/** The page about what the TV plays, which it opens on, and the [remote], a tap away. */
@Composable
internal fun ColumnScope.TvCompanion(
    name: String, state: PhoneTvState, send: (PhoneSays) -> Unit, onOpenMusicPage: (BrowseItem) -> Unit,
    aboutVideo: @Composable () -> YouTubePlayerViewModel = { hiltViewModel(key = "nutube on tv") }, // theme-check: ok: a key
    browse: @Composable () -> YouTubeViewModel = { hiltViewModel(key = "nutube channel on tv") }, // theme-check: ok: a key
    openOnRemote: Boolean = false,
    onOpenPerson: (Int, String) -> Unit = { _, _ -> },
    gameDetails: @Composable (SportsEvent, Long) -> GameDetails = { game, delay -> rememberTvGameDetails(game, delay) },
    remote: @Composable () -> Unit,
) {
    val about = state.now.about() ?: return
    val party = state.now.partyTab()
    var picked by remember { mutableStateOf(if (openOnRemote) TvTab.REMOTE else TvTab.PAGE) }
    val tab = when {
        picked == TvTab.PAGE && about == AboutTv.WATCH_PARTY -> TvTab.PARTY
        picked == TvTab.PARTY && party == null -> TvTab.PAGE
        else -> picked
    }
    // Joining takes the film away until the party's one is on: the chat stays open through it.
    LaunchedEffect(tab) { if (tab == TvTab.PARTY) picked = tab }
    val track = NuvioTheme.colors.TextPrimary.copy(alpha = 0.08f)
    // One row, so what plays has the rest of the page: the TV's name, and the switch between its page and the remote.
    Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.sm, end = NuvioTheme.spacing.lg), Arrangement.spacedBy(NuvioTheme.spacing.sm), Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { TvName(name, centered = false, onSwitch = { PhoneTvPages.picking = true }) }
        val page = when (about) {
            AboutTv.MUSIC -> Icons.Default.MusicNote to R.string.music_nav_label
            AboutTv.GAME -> Icons.Default.SportsScore to R.string.iptv_panel_game
            AboutTv.NUTUBE -> Icons.Default.SmartDisplay to R.string.video_section
            AboutTv.FILM -> Icons.Default.Movie to if (state.now.detail.isEmpty()) R.string.type_movie else R.string.episodes_episode
            AboutTv.WATCH_PARTY -> null
        }
        Row(Modifier.height(48.dp).drawBehind { // Drawn lower than the 48 dp a finger gets
            val inset = 6.dp.toPx()
            drawRoundRect(track, Offset(0f, inset), Size(size.width, size.height - inset * 2), CornerRadius(size.height))
        }) {
            page?.let { (icon, label) -> Half(icon, stringResource(label), tab == TvTab.PAGE) { picked = TvTab.PAGE } }
            if (party != null) Half(Icons.Default.Groups, stringResource(R.string.party_title), tab == TvTab.PARTY) { picked = TvTab.PARTY }
            Half(Icons.Default.SettingsRemote, stringResource(R.string.tv_link_remote), tab == TvTab.REMOTE) { picked = TvTab.REMOTE }
        }
    }
    when {
        tab == TvTab.PARTY && party != null -> TvWatchPartyPage(state, party, send)
        tab == TvTab.REMOTE -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { remote() }
        about == AboutTv.NUTUBE -> TvNuTubePage(state, send, aboutVideo(), browse)
        about == AboutTv.GAME -> TvGamePage(state, send, gameDetails)
        about == AboutTv.FILM -> TvFilmPage(state, send, onOpenPerson)
        else -> TvMusicPage(state, send, onOpenMusicPage)
    }
}

/** The TV these pages are about. With [onSwitch] it is a button to the list of TVs. */
@Composable
internal fun TvName(name: String, centered: Boolean = true, onSwitch: (() -> Unit)? = null) = Box(Modifier.fillMaxWidth().padding(horizontal = if (onSwitch == null) NuvioTheme.spacing.lg else 0.dp), if (centered) Alignment.Center else Alignment.CenterStart) {
    Row(
        if (onSwitch == null) Modifier else Modifier.clip(CircleShape).clickable(onClickLabel = stringResource(R.string.tv_link_switch), role = Role.Button, onClick = onSwitch)
            .heightIn(min = 48.dp).padding(horizontal = NuvioTheme.spacing.lg),
        Arrangement.spacedBy(NuvioTheme.spacing.sm), Alignment.CenterVertically
    ) { TvNameParts(name, arrow = onSwitch != null) }
}

@Composable
private fun RowScope.TvNameParts(name: String, arrow: Boolean) {
    Icon(Icons.Default.Tv, null, Modifier.size(20.dp), tint = NuvioTheme.colors.TextSecondary)
    Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (arrow) Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(20.dp), tint = NuvioTheme.colors.TextSecondary)
}

/** Half of the small switch at the top: a picture, with its [name] for a screen reader. */
@Composable
private fun Half(icon: ImageVector, name: String, selected: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(48.dp).clip(CircleShape).selectable(selected, role = Role.Tab, onClick = onClick), Alignment.Center
) {
    Box(Modifier.size(width = 44.dp, height = 32.dp).then(if (selected) Modifier.background(NuvioTheme.colors.TextPrimary, CircleShape) else Modifier), Alignment.Center) {
        Icon(icon, name, Modifier.size(20.dp), tint = if (selected) NuvioTheme.colors.Background else NuvioTheme.colors.TextSecondary)
    }
}

/** One part of a page about what the TV plays, in a row of them; [selected] as light as the switch's half. */
@Composable
internal fun TvChip(text: String, selected: Boolean, onClick: () -> Unit) = Box(
    Modifier.height(48.dp).clip(CircleShape).selectable(selected, role = Role.Tab, onClick = onClick), Alignment.Center
) {
    Text(
        text, Modifier.background(NuvioTheme.colors.TextPrimary.copy(alpha = if (selected) 1f else 0.1f), CircleShape).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
        style = MaterialTheme.typography.titleSmall, color = if (selected) NuvioTheme.colors.Background else NuvioTheme.colors.TextPrimary, maxLines = 1
    )
}

/** [head] over [rest], which scrolls by itself; beside each other on a phone held sideways. */
@Composable
internal fun ColumnScope.TvPageParts(head: @Composable ColumnScope.() -> Unit, rest: @Composable ColumnScope.() -> Unit) {
    if (LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE) {
        head()
        Column(Modifier.weight(1f), content = rest)
    } else Row(Modifier.weight(1f)) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), content = head)
        Column(Modifier.weight(1f).fillMaxHeight(), content = rest)
    }
}

/** The seek bar and the buttons under it, with [start] and [end] at their sides. */
@Composable
internal fun TvTransport(state: PhoneTvState, send: (PhoneSays) -> Unit, start: (@Composable () -> Unit)? = null, end: (@Composable () -> Unit)? = null) {
    TvSeekBar(state, send, Modifier.padding(horizontal = NuvioTheme.spacing.lg))
    // Back is on the left in every language, like the seek bar.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.sm, end = NuvioTheme.spacing.sm, bottom = NuvioTheme.spacing.sm),
            horizontalArrangement = if (start != null) Arrangement.SpaceBetween else Arrangement.spacedBy(NuvioTheme.spacing.xl, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            start?.invoke()
            SkipButton(state.now, forward = false, send)
            PlayPause(state.now, 64.dp, filled = true, send = send)
            SkipButton(state.now, forward = true, send)
            end?.invoke()
        }
    }
}

/** Where the TV is in what it plays, counted on between its messages. */
@Composable
internal fun rememberTvPosition(state: PhoneTvState): Long {
    val now = state.now
    fun at() = (now.positionMs + if (now.playing) SystemClock.elapsedRealtime() - state.heardAt else 0L).let { if (now.durationMs > 0L) it.coerceIn(0L, now.durationMs) else it }
    val position by produceState(at(), now, state.heardAt) { while (true) { value = at(); delay(500) } }
    return position
}

/** How far the TV is, with the times under it. A tap or a drag goes there, once the finger lifts. */
@Composable
internal fun TvSeekBar(state: PhoneTvState, send: (PhoneSays) -> Unit, modifier: Modifier = Modifier) {
    val now = state.now
    val length = now.durationMs
    if (length <= 0L) return
    val at = rememberTvPosition(state)
    /** Under the finger, and after it lifts until the TV is there. */
    var held by remember(now.title, length) { mutableStateOf<Float?>(null) }
    var sentAt by remember { mutableStateOf(0L) }
    if (sentAt > 0L && state.heardAt > sentAt + SETTLES_MS) { held = null; sentAt = 0L }
    val go by rememberUpdatedState { share: Float ->
        sentAt = SystemClock.elapsedRealtime()
        send(PhoneSays.Seek((share * length).toLong()))
    }
    val shown = held?.let { (it * length).toLong() } ?: at
    // Time runs from left to right in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier.fillMaxWidth()) {
            val touch = if (!now.canSeek) Modifier else Modifier
                .spokenSeekBar(shown, length) { held = it.toFloat() / length; go(it.toFloat() / length) }
                .pointerInput(Unit) { detectTapGestures { held = (it.x / size.width).coerceIn(0f, 1f); go(held!!) } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(onDragStart = { sentAt = 0L }, onDragEnd = { held?.let(go) }, onDragCancel = { held = null }) { change, _ ->
                        change.consume()
                        held = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                }
            val line = NuvioTheme.colors.TextPrimary
            val done = line
            Canvas(Modifier.fillMaxWidth().height(if (now.canSeek) 32.dp else 12.dp).then(touch)) {
                val knob = if (now.canSeek) 7.dp.toPx() else 0f
                val middle = size.height / 2
                val x = (size.width * shown / length).coerceIn(knob, size.width - knob)
                drawLine(line.copy(alpha = 0.2f), Offset(knob, middle), Offset(size.width - knob, middle), 4.dp.toPx(), StrokeCap.Round)
                drawLine(done, Offset(knob, middle), Offset(x, middle), 4.dp.toPx(), StrokeCap.Round)
                if (knob > 0f) drawCircle(done, knob, Offset(x, middle))
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                listOf(shown, length).forEach { Text(formatTime(it), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary) }
            }
        }
    }
}

/** The title of what plays, and a quiet line under it. */
@Composable
internal fun TvTitle(title: String, under: String, modifier: Modifier = Modifier, large: Boolean = false, centered: Boolean = false, underLines: Int = 1) = Column(modifier, horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
    val align = if (centered) TextAlign.Center else null
    Text(title, style = if (large || centered) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, textAlign = align, color = NuvioTheme.colors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (under.isNotBlank()) Text(under, textAlign = align, style = if (large) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = underLines, overflow = TextOverflow.Ellipsis)
}

/** What the TV says is from before it moved, for this long after it was asked to. */
private const val SETTLES_MS = 1_200L
