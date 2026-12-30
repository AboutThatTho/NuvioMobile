@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.nuvio.tv.livetv.mui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.ui.formatClock
import com.nuvio.tv.livetv.ui.preview

/** The Live TV page's preview: the picture, what is on now and next, and the channel's buttons. */
@Composable
internal fun PreviewInfo(
    playing: LiveChannel?,
    /** The past show playing in the preview, instead of the channel live. */
    replayTitle: String?,
    programs: Map<String, List<EpgProgram>>,
    now: Long,
    use24h: Boolean,
    quality: String?,
    onOptions: () -> Unit,
    onRect: (Rect) -> Unit,
    onPastShows: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        // The video sits here (the screen draws it into this box).
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(Color.Black)  // theme-check: ok: behind and over the picture, the same on every theme
            .onGloballyPositioned { onRect(it.boundsInWindow()) }) {
            if (playing != null && replayTitle == null) MuiLiveTag(Modifier.align(Alignment.TopStart).padding(10.dp), dot = true, solid = true)
            if (playing != null && quality != null) {
                Box(Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xCC000000))  // theme-check: ok: behind and over the picture, the same on every theme
                    .padding(horizontal = 9.dp, vertical = 3.dp)) { MuiText(quality, size = 14, weight = FontWeight.SemiBold) }
            }
        }
        Spacer(Modifier.height(14.dp))
        if (playing == null) {
            Column(Modifier.padding(horizontal = 6.dp)) {
                MuiText(stringResource(R.string.mui_pick_a_channel_to_watch), size = 17, weight = FontWeight.Bold)
                if (com.nuvio.tv.mobile.keyHintsShown) MuiText(stringResource(R.string.mui_ok_plays_it_here_ok_again_opens_it_ful), size = 14, color = Mui.Dim, maxLines = 2, modifier = Modifier.padding(top = 6.dp))
            }
            return@Column
        }
        val list = programs[playing.key]
        val cur = list?.firstOrNull { now >= it.startMs && now < it.stopMs }
        val next = list?.firstOrNull { it.startMs >= now && it !== cur }
        if (replayTitle != null) {
            // What's on the channel now isn't what the picture shows.
            Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                MuiText(replayTitle, size = 17, weight = FontWeight.Bold, maxLines = 2)
                MuiText("${stringResource(R.string.iptv_guide_catch_up)} · ${playing.name}", size = 14, color = Mui.Dim, modifier = Modifier.padding(top = 4.dp))
            }
        } else if (cur == null && next == null) {
            // No guide: the empty state sits at the left, straight under the picture.
            Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                MuiText(playing.name, size = 17, weight = FontWeight.Bold, maxLines = 2)
                MuiText(stringResource(R.string.mui_no_guide_for_this_channel), size = 14, color = Mui.Dim, modifier = Modifier.padding(top = 4.dp))
            }
        } else Row(Modifier.padding(horizontal = 0.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.width(75.dp).padding(start = 0.dp)) {
                if (cur != null) {
                    MuiText(formatClock(cur.startMs, use24h), size = 15, weight = FontWeight.SemiBold)
                    MuiLiveTag(Modifier.padding(top = 6.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                val curMarks = cur?.let { com.nuvio.tv.livetv.ui.titleMarks(it.title) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MuiText(curMarks?.title ?: stringResource(R.string.mui_no_guide_for_this_channel), size = 17, weight = FontWeight.Bold, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
                    if (curMarks?.isNew == true) GuideTitleTag(stringResource(R.string.iptv_panel_new), Mui.accent)
                }
                MuiText(listOfNotNull(cur?.category, playing.name).joinToString(" · "), size = 14, color = Mui.Dim, modifier = Modifier.padding(top = 2.dp))
                if (cur != null) {
                    MuiProgress(cur.progress(now), Modifier.padding(top = 10.dp), height = 4.dp)
                    MuiText(stringResource(R.string.mui8_min_left, ((cur.stopMs - now) / 60_000L).coerceAtLeast(0).toInt()), size = 14, color = Mui.Dim, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        if (next != null && replayTitle == null) {
            Box(Modifier.padding(top = 14.dp, bottom = 14.dp, start = 75.dp).fillMaxWidth().height(1.dp).background(Mui.Line))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.width(75.dp)) {
                    MuiText(formatClock(next.startMs, use24h), size = 15, color = Mui.Dim, weight = FontWeight.SemiBold)
                    MuiNextTag(Modifier.padding(top = 6.dp))
                }
                Column(Modifier.weight(1f)) {
                    val nextMarks = com.nuvio.tv.livetv.ui.titleMarks(next.title)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MuiText(nextMarks.title, size = 17, weight = FontWeight.Bold, color = Mui.Dim, modifier = Modifier.weight(1f, fill = false))
                        if (nextMarks.live) GuideTitleTag(stringResource(R.string.home_hero_live), Mui.Live)
                        if (nextMarks.isNew) GuideTitleTag(stringResource(R.string.iptv_panel_new), Mui.accent)
                    }
                    MuiText(next.category ?: "", size = 14, color = Mui.Dim, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.padding(start = 6.dp, end = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            MuiText(stringResource(com.nuvio.tv.mobile.touchHint(R.string.mui_hold_ok_for_channel_options, R.string.iptv_calendar_hold_more_touch)), size = 14, color = Mui.Dim, maxLines = 2, modifier = Modifier.weight(1f))
            // Past shows (board 42): channels with catch-up list what can still be replayed.
            val pastDays = playing.catchup?.days?.coerceIn(1, 14)
            if (pastDays != null) {
                Spacer(Modifier.width(12.dp))
                MuiPill(stringResource(R.string.mui_past_pill, pastDays), selected = false, vector = Icons.Filled.History, small = true, off = Mui.Raised, onClick = onPastShows)
            }
            Spacer(Modifier.width(12.dp))
            MuiPill(stringResource(R.string.mui_options), selected = false, vector = Icons.Filled.MoreHoriz, small = true, off = Mui.Raised, onClick = onOptions)
        }
    }
}
