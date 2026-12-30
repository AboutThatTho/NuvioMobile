package com.nuvio.tv.thor.bottom

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.KeyEvent
import coil3.compose.AsyncImage
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.mui.Mui
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.livetv.ui.channelNeedsPin
import com.nuvio.tv.livetv.ui.preview
import com.nuvio.tv.livetv.ui.previousChannel
import com.nuvio.tv.livetv.ui.zap
import com.nuvio.tv.livetv.ui.zapList

/**
 * Live TV on the bottom screen: what's on the channel playing up top, Up / Down / Last channel, and the guide (every
 * channel with what's on now and how far in it is). Tap a channel to tune it; the picture stays full on the top screen.
 */
@Composable
internal fun LivePage(activity: ComponentActivity, vm: LiveTvViewModel) {
    val playback by vm.playbackState.collectAsState()
    val ui by vm.uiState.collectAsState()
    val programs by vm.programs.collectAsState()
    val now by vm.now.collectAsState()
    val settings by vm.settings.collectAsState()
    val user by vm.userState.collectAsState()
    var group by remember { mutableStateOf(ChannelGroup.ALL) }
    val all = remember(ui) { vm.zapList().ifEmpty { ui.allVisibleChannels } }
    val channels = remember(all, group) { if (group == ChannelGroup.ALL) all else all.filter { it.groupId == group } }
    val current = all.firstOrNull { it.key == playback.channelKey }
    fun tune(channel: LiveChannel) {
        if (channelNeedsPin(channel, settings, user)) return // locked: tune it from the guide up top, where the PIN is asked
        vm.preview(channel)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        // What's on now.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Logo(current, 64.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Label(current?.let { "${it.number}  ${it.name}" } ?: "Live TV", 18.sp, FontWeight.Bold)
                val on = current?.let { onNow(programs[it.key], now) }
                Label(on?.title ?: playback.catchupTitle ?: "", 15.sp, color = Mui.Dim)
                if (on != null) Progress(on, now)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Channel up", icon = Icons.Default.KeyboardArrowUp, modifier = Modifier.weight(1f)) {
                vm.zap(playback.channelKey, 1)?.let(::tune)
            }
            Pill("Channel down", icon = Icons.Default.KeyboardArrowDown, modifier = Modifier.weight(1f)) {
                vm.zap(playback.channelKey, -1)?.let(::tune)
            }
            Pill("Last", icon = Icons.Default.History) { vm.previousChannel()?.let(::tune) }
            Pill("Back", icon = Icons.AutoMirrored.Filled.ArrowBack) {
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
            }
        }
        Spacer(Modifier.height(10.dp))
        // Groups.
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ui.groups, key = { it.id }) { g -> Pill(g.title, selected = g.id == group) { group = g.id } }
        }
        Spacer(Modifier.height(10.dp))
        // The guide.
        val list = rememberLazyListState()
        LaunchedEffect(group, current?.key) {
            val at = channels.indexOfFirst { it.key == current?.key }
            if (at >= 0) list.scrollToItem((at - 2).coerceAtLeast(0))
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(channels, key = { it.key }) { ch ->
                GuideRow(ch, playing = ch.key == playback.channelKey, programs[ch.key], now, locked = channelNeedsPin(ch, settings, user)) { tune(ch) }
            }
        }
    }
}

@Composable
private fun GuideRow(ch: LiveChannel, playing: Boolean, shows: List<EpgProgram>?, now: Long, locked: Boolean, onClick: () -> Unit) {
    val on = onNow(shows, now)
    val next = shows?.firstOrNull { it.startMs >= (on?.stopMs ?: now) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (playing) Mui.Raised else Mui.Card)
            .clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(ch.number.toString(), 14.sp, FontWeight.Bold, color = if (playing) Mui.accent else Mui.Dim)
        Spacer(Modifier.width(10.dp))
        Logo(ch, 44.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Label(if (locked) "${ch.name}  🔒" else ch.name, 15.sp, FontWeight.SemiBold)
            Label(on?.title ?: "", 14.sp, color = Color.White.copy(alpha = 0.85f))
            if (on != null) Progress(on, now)
            if (next != null) Label("Next: ${next.title}", 12.sp, color = Mui.Dim)
        }
    }
}

@Composable
private fun Logo(ch: LiveChannel?, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
        if (ch?.logo != null) AsyncImage(ch.logo, ch.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
        else Label(ch?.name?.take(2) ?: "TV", 14.sp, FontWeight.Bold, color = Mui.Dim)
    }
}

@Composable
private fun Progress(p: EpgProgram, now: Long) {
    val span = (p.stopMs - p.startMs).coerceAtLeast(1L)
    val f = ((now - p.startMs).toFloat() / span).coerceIn(0f, 1f)
    Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Mui.Line)) {
        Box(Modifier.fillMaxWidth(f).height(4.dp).background(Mui.accent))
    }
}

private fun onNow(shows: List<EpgProgram>?, now: Long): EpgProgram? = shows?.firstOrNull { now >= it.startMs && now < it.stopMs }
