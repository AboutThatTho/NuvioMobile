@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.nuvio.tv.livetv.mui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.descriptionText
import com.nuvio.tv.livetv.ui.BarPart
import com.nuvio.tv.livetv.ui.GuideInfoPart
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.livetv.ui.channelAbout
import com.nuvio.tv.livetv.ui.channelPoster
import com.nuvio.tv.livetv.ui.details
import com.nuvio.tv.livetv.ui.formatClock
import com.nuvio.tv.livetv.ui.matchFixes
import com.nuvio.tv.livetv.ui.posterFor
import com.nuvio.tv.livetv.ui.preferredEnglishEventTitle
import com.nuvio.tv.ui.util.datePattern
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

internal data class MuiShowInfo(val program: EpgProgram?, val description: String?, val about: String?)

@Composable
internal fun rememberMuiShowInfo(vm: LiveTvViewModel, ch: LiveChannel?, p: EpgProgram?, pauseMs: Long = 250L): MuiShowInfo =
    androidx.compose.runtime.key(ch?.key, p?.startMs, p?.title) {
        // Start with this show's cached details in the same frame as focus. A reused producer
        // would first display the previous show's details and then invalidate the panel again.
        val initial = MuiShowInfo(p, p?.descriptionText?.takeIf { it.isNotBlank() }, null)
        androidx.compose.runtime.produceState(initial, vm) {
            if (ch == null) return@produceState
            if (pauseMs > 0) delay(pauseMs)
            val full = if (p != null) runCatching { vm.details(ch.key, p) }.getOrDefault(p) else null
            val filler = com.nuvio.tv.livetv.data.LiveTvPosterResolver.isChannelFiller(ch, p)
            val meta = if (filler || full?.descriptionText.isNullOrBlank()) runCatching { if (filler) vm.channelAbout(ch, p?.title) else null }.getOrNull() else null
            value = MuiShowInfo(
                full,
                meta?.description?.takeIf { it.isNotBlank() } ?: full?.descriptionText?.takeIf { it.isNotBlank() },
                meta?.let { com.nuvio.tv.livetv.ui.aboutLine(it) }?.takeIf { it.isNotBlank() },
            )
        }.value
    }

/**
 * The guide's info panel across the top (Guide board): the show's poster (Show posters on; the channel's logo
 * when off or none is found), where and when it's on, how far in, its description and tags, and the video
 * box on the right where the channel playing keeps showing. Follows the guide display settings: the panel and
 * each of its parts on or off, the preview window, a smaller one-line top (more rows fit) and guide darkness.
 */
@Composable
internal fun GuideInfoPanel(
    vm: LiveTvViewModel,
    settings: com.nuvio.tv.livetv.model.LiveTvSettings,
    selected: Pair<LiveChannel, EpgProgram?>?,
    now: Long,
    use24h: Boolean,
    playing: LiveChannel?,
    previewWidth: Dp,
    onPreviewRect: (androidx.compose.ui.geometry.Rect?) -> Unit,
    showSelectionHint: Boolean,
    lookupDelay: Long,
) {
    val details = settings.showProgramDetails
    val preview = settings.showPreview
    if (!preview) androidx.compose.runtime.SideEffect { onPreviewRect(null) }
    if (!details && !preview) { Spacer(Modifier.height(4.dp)); return }
    val small = settings.smallHeader
    val hid = remember(settings.guideInfoHidden) { BarPart.parse(settings.guideInfoHidden) }
    // The board's open look: no card behind the info panel (the classic look's Guide darkness doesn't apply here).
    Row(
        Modifier.fillMaxWidth().height(if (small) 104.dp else 156.dp),
        horizontalArrangement = Arrangement.spacedBy(if (small) 14.dp else 20.dp),
    ) {
        val ch = selected?.first
        val p = selected?.second
        if (details) {
            if (BarPart.POSTER !in hid && (ch != null || com.nuvio.tv.mobile.keyHintsShown)) {
                val poster by androidx.compose.runtime.produceState<String?>(null, ch?.key, p?.startMs to p?.title, settings.showPosters, vm.matchFixes.collectAsState().value) {
                    value = null
                    if (ch == null || !settings.showPosters) return@produceState
                    if (com.nuvio.tv.livetv.data.LiveTvPosterResolver.isChannelFiller(ch, p)) {
                        delay(lookupDelay); com.nuvio.tv.core.image.RemoteScroll.awaitIdle(); value = vm.channelPoster(ch, p); return@produceState
                    }
                    if (p == null || com.nuvio.tv.livetv.data.LiveTvRepository.isPlaceholderTitle(p.title)) return@produceState
                    delay(lookupDelay)
                    // Your poster service's poster; the guide's own image only if it has none.
                    value = vm.posterFor(p.title, p, ch) ?: p.icon?.takeIf { it.isNotBlank() }
                }
                GuideStageArt(poster)
                // ---- poster (2:3), or the channel's logo
                Box(
                    Modifier.fillMaxHeight().aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)).background(Mui.Raised),  // theme-check: ok: the poster's own frame
                    contentAlignment = Alignment.Center,
                ) {
                    val shown = poster
                    if (!shown.isNullOrBlank()) {
                        com.nuvio.tv.livetv.ui.LivePosterImage(shown, Modifier.fillMaxSize()) {
                            if (ch != null) MuiLogo(ch.logo, if (small) 40.dp else 54.dp, name = ch.name)
                        }
                    } else if (ch != null) MuiLogo(ch.logo, if (small) 40.dp else 54.dp, name = ch.name)
                }
            }
            // ---- what's on
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(if (small) 3.dp else 5.dp)) {
                if (ch == null) {
                    if (showSelectionHint && com.nuvio.tv.mobile.keyHintsShown) {
                        MuiText(stringResource(R.string.mui_move_over_a_show_to_see_it_here), size = 17, color = Mui.Dim)
                    }
                    return@Column
                }
                val infoDays = com.nuvio.tv.livetv.ui.rememberGuideDayLabels()
                val info = rememberMuiShowInfo(vm, ch, p, pauseMs = lookupDelay)
                val full = info.program ?: p
                val fromName = p?.channelNameSchedule != null
                val live = p != null && !fromName && p.isLive(now)
                val whenText = when {
                    p == null || fromName -> null
                    live -> stringResource(R.string.mpb_on_now)
                    p.stopMs <= now -> dayOrWord(p.startMs, now, stringResource(R.string.mpb_earlier))
                    else -> dayOrWord(p.startMs, now, stringResource(R.string.mpb_later))
                }
                val playlistNames by vm.playlistNames.collectAsState()
                val playlist = if (settings.showPlaylistInInfo) playlistNames[ch.sourceId] else null
                if (!small && GuideInfoPart.CHANNEL !in hid) {
                    val label = buildList {
                        if (settings.showChannelNumbers) add("${ch.number}")
                        add(ch.name)
                        if (whenText != null) add(whenText)
                        if (playlist != null) add(playlist)
                    }.joinToString(" · ")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (settings.showChannelLogos) { MuiLogo(ch.logo, 22.dp, name = ch.name); Spacer(Modifier.width(8.dp)) }
                        MuiText(label.uppercase(), size = 13, weight = FontWeight.Bold, color = Mui.Dim)
                    }
                }
                val marks = p?.let { com.nuvio.tv.livetv.ui.titleMarks(it.title) }
                val liveText = stringResource(R.string.home_hero_live)
                val newText = stringResource(R.string.iptv_panel_new)
                val catchupText = stringResource(R.string.iptv_guide_catch_up).uppercase()
                val tags = if (small || GuideInfoPart.TAGS in hid) emptyList() else listOfNotNull(
                    // The title's own LIVE / NEW marks, as tags (as in the classic guide).
                    (liveText to Mui.Live).takeIf { marks?.live == true && p != null && p.stopMs > now },
                    (newText to Mui.accent).takeIf { marks?.isNew == true },
                    (catchupText to Mui.Text).takeIf { ch.catchup != null },
                    full?.category?.takeIf { it.isNotBlank() && GuideInfoPart.CATEGORY !in hid }?.uppercase()?.let { it to Mui.Text },
                )
                @Composable
                fun TagChips() {
                    tags.forEach { (t, c) ->
                        Box(Modifier.clip(RoundedCornerShape(5.dp)).background(if (c == Mui.Text) Mui.Raised else c.copy(alpha = 0.18f)).padding(horizontal = 7.dp, vertical = 2.dp)) {  // theme-check: ok: a tiny tag
                            MuiText(t, size = 11, weight = FontWeight.Bold, color = c)
                        }
                    }
                }
                // The tags sit beside the title (not on a line of their own), leaving the description another line.
                if (GuideInfoPart.TITLE !in hid) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MuiText(p?.let { com.nuvio.tv.livetv.ui.titleMarks(if (ch.key in vm.guidePresentation.value.eventLabels || com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key) in vm.guidePresentation.value.eventLabels) it.preferredEnglishEventTitle() ?: it.title else it.title).title } ?: ch.name, size = if (small) 21 else 26, weight = FontWeight.Bold, strong = true, modifier = Modifier.weight(1f, fill = false).padding(end = 6.dp))
                    TagChips()
                } else if (tags.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { TagChips() }
                if (p != null) {
                    val left = if (live && GuideInfoPart.LEFT !in hid) stringResource(R.string.mpb_min_left, ((p.stopMs - now) / 60_000L).coerceAtLeast(0).toInt()) else null
                    val meta = listOfNotNull(
                        full?.episode?.takeIf { it.isNotBlank() && settings.showEpisodeNumbers },
                        // Another day's show says which day ("Tue 8:00 PM – 9:00 PM"), as in the classic guide.
                        "${infoDays.dayClock(p.startMs, now, use24h)} – ${formatClock(p.stopMs, use24h)}".takeIf { GuideInfoPart.TIME !in hid },
                        left,
                        // Only here when it isn't already a tag beside the title.
                        full?.category?.takeIf { it.isNotBlank() && GuideInfoPart.CATEGORY !in hid && (small || GuideInfoPart.TAGS in hid) },
                        // The small top has no channel line: the channel (and playlist) go here.
                        ch.name.takeIf { small && GuideInfoPart.CHANNEL !in hid },
                        playlist.takeIf { small && GuideInfoPart.CHANNEL !in hid },
                        info.about,
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) MuiText(meta, size = if (small) 14 else 15, color = Mui.Text.copy(alpha = 0.82f))
                    if (live && GuideInfoPart.PROGRESS !in hid) MuiProgress(p.progress(now), Modifier.width(300.dp).padding(top = 2.dp), height = 4.dp)
                }
                // The description last, in as many lines as the room left holds (the small top included, as in the classic
                // guide). Measured last, so the lines above it never push it out of sight.
                // A 24/7 channel with nothing listed has no show, but its show's description (found by the channel's name) still goes here.
                if (p == null && GuideInfoPart.DESCRIPTION !in hid) info.about?.takeIf { it.isNotBlank() }?.let { MuiText(it, size = if (small) 14 else 15, color = Mui.Text.copy(alpha = 0.82f)) }
                if ((p != null || com.nuvio.tv.livetv.data.LiveTvPosterResolver.is247(ch)) && GuideInfoPart.DESCRIPTION !in hid) info.description?.let { d ->
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        val textSize = if (small) 13 else 14
                        // The classic guide's slow reading scroll: a line is 1.3 times the text size, and the text
                        // fills the room, then slowly scrolls through the rest.
                        val lineH = with(LocalDensity.current) { (textSize * 1.3f).sp.toDp() }
                        val lines = (maxHeight / lineH).toInt()
                        if (lines >= 1) com.nuvio.tv.livetv.ui.ScrollingDescription(d, color = Mui.Dim, size = textSize.sp, maxLines = lines)
                    }
                }
            }
        } else Spacer(Modifier.weight(1f))
        // ---- the video box (16:9): the screen draws the playing channel's picture here
        if (preview) Box(
            // Use the space reserved at the end of the toolbar above. Keep the bottom
            // on the info panel baseline so the timeline never loses a channel row.
            Modifier.width(previewWidth).fillMaxHeight().wrapContentHeight(Alignment.Bottom, unbounded = true)
                .aspectRatio(16f / 9f).clip(com.nuvio.tv.ui.components.pageCardShape(14.dp)).background(Color.Black)  // theme-check: ok: behind and over the picture, the same on every theme
                .onGloballyPositioned { onPreviewRect(it.boundsInWindow()) }
        ) {
            if (playing != null && !small) {
                Box(
                    Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000))  // theme-check: ok: behind and over the picture, the same on every theme
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    MuiText("${playing.number} ${playing.name} · " + stringResource(R.string.mpb_playing), size = 12, weight = FontWeight.SemiBold)
                }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
}

/** "Earlier" / "Later" for a show today; the day itself (e.g. "Mon 14 Dec") for a show on another day. */
private fun dayOrWord(startMs: Long, now: Long, word: String): String {
    val zone = ZoneId.systemDefault()
    val d = Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate()
    if (d == Instant.ofEpochMilli(now).atZone(zone).toLocalDate()) return word
    return java.text.SimpleDateFormat(datePattern("EEEdMMM"), java.util.Locale.getDefault()).format(java.util.Date(startMs))
}
