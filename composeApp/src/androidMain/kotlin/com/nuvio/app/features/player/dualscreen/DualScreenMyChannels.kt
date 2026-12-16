package com.nuvio.app.features.player.dualscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.thor.ChannelEntry
import com.nuvio.app.features.thor.ChannelOrder
import com.nuvio.app.features.thor.MyChannel
import com.nuvio.app.features.thor.MyChannels

/** Asks for a name on the bottom-screen keyboard, then makes a channel (and opens it). */
internal fun newChannelWithName(then: (String) -> Unit) {
    DualScreenKeyboard.startEditing(
        DualScreenKeyboard.TextRequest(placeholder = "Name your channel", doneLabel = "Create") { name ->
            then(MyChannels.createChannel(name).id)
        },
    )
}

/**
 * The title open on the main screen: add it to a channel, or to Up Next. Shown at the top of the
 * bottom-screen dashboard (and Browse) while a title's page is open.
 */
@Composable
internal fun OpenTitleActions(accent: Color, tap: (() -> Unit) -> Unit) {
    val title by DualScreenAppBridge.openTitle.collectAsState()
    val data by MyChannels.data.collectAsState()
    val open = title ?: return
    var choosing by remember(open.id) { mutableStateOf(false) }
    var done by remember(open.id) { mutableStateOf<String?>(null) }
    val entry = ChannelEntry(type = open.type, id = open.id, name = open.name, poster = open.poster)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DualSurface)
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = open.poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 40.dp, height = 58.dp).clip(RoundedCornerShape(6.dp)).background(DualSurfaceRaised),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(open.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(done ?: "Open on the top screen", color = if (done != null) accent else DualMuted, fontSize = 12.sp, maxLines = 1)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            ActionChip("Add to channel", Icons.Rounded.LiveTv, accent, Modifier.weight(1.3f), filled = choosing) { tap { choosing = !choosing } }
            ActionChip("Play next", Icons.Rounded.PlayArrow, accent, Modifier.weight(1f)) {
                tap {
                    MyChannels.queueTitle(open.type, open.id, open.name, open.poster, playNext = true)
                    done = "Plays next"
                }
            }
            ActionChip("Up Next", Icons.AutoMirrored.Rounded.PlaylistAdd, accent, Modifier.weight(1f)) {
                tap {
                    MyChannels.queueTitle(open.type, open.id, open.name, open.poster, playNext = false)
                    done = "Added to Up Next (${MyChannels.data.value.queue.size})"
                }
            }
        }
        if (choosing) {
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                data.channels.forEach { channel ->
                    val inIt = channel.entries.any { it.id == open.id }
                    Text(
                        text = if (inIt) "✓ ${channel.name}" else channel.name,
                        color = if (inIt) accent else Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(DualSurfaceRaised)
                            .clickable {
                                tap {
                                    if (inIt) MyChannels.removeFromChannel(channel.id, open.id) else MyChannels.addToChannel(channel.id, entry)
                                    done = if (inIt) "Removed from ${channel.name}" else "Added to ${channel.name}"
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
                Text(
                    text = "+ New channel",
                    color = accent,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .clickable {
                            tap {
                                newChannelWithName { id ->
                                    MyChannels.addToChannel(id, entry)
                                    done = "Added to ${MyChannels.channel(id)?.name}"
                                }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun ActionChip(
    label: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (filled) accent else DualSurfaceRaised)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) Color.Black else Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = if (filled) Color.Black else Color.White, fontSize = 12.sp, maxLines = 1)
    }
}

/** The dashboard's My Channels row: what's on air, your channels, and Up Next. */
@Composable
internal fun MyChannelsRow(
    accent: Color,
    tap: (() -> Unit) -> Unit,
    onManage: () -> Unit,
    onOpenChannel: (String) -> Unit,
) {
    val data by MyChannels.data.collectAsState()
    val air by MyChannels.onAir.collectAsState()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("My Channels", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(
            text = if (data.queue.isEmpty()) "Manage" else "Up Next (${data.queue.size}) · Manage",
            color = accent,
            fontSize = 13.sp,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { tap(onManage) }.padding(6.dp),
        )
    }
    air?.let { onAir ->
        Spacer(Modifier.height(6.dp))
        OnAirBanner(onAir.channelName, onAir.now?.label, onAir.message, onAir.tuning, accent, tap)
    }
    Spacer(Modifier.height(8.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 8.dp)) {
        items(data.channels, key = { it.id }) { channel ->
            ChannelCard(channel, accent, live = air?.channelId == channel.id, onPlay = { tap { MyChannels.start(channel.id) } }) {
                tap { onOpenChannel(channel.id) }
            }
        }
        item {
            Column(
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .size(width = 150.dp, height = 92.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .clickable { tap { newChannelWithName { id -> onOpenChannel(id); startAddingShows(id) } } },
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = accent)
                Text(if (data.channels.isEmpty()) "Create your first channel" else "New channel", color = accent, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun OnAirBanner(name: String, now: String?, message: String?, tuning: Boolean, accent: Color, tap: (() -> Unit) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFFF5252)))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("On air: $name", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                text = message ?: if (tuning) "Tuning in…" else now?.let { "Now: $it" } ?: "",
                color = DualMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text("Next", color = accent, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { tap(MyChannels::skip) }.padding(6.dp))
        Text("Stop", color = accent, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { tap(MyChannels::stop) }.padding(6.dp))
    }
}

@Composable
private fun ChannelCard(channel: MyChannel, accent: Color, live: Boolean, onPlay: () -> Unit, onOpen: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 150.dp, height = 92.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(DualSurface)
            .border(1.dp, if (live) accent else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen),
    ) {
        // A strip of the lineup's posters behind the name.
        Row(modifier = Modifier.fillMaxSize()) {
            channel.entries.take(4).forEach { entry ->
                AsyncImage(
                    model = entry.poster,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.weight(1f).fillMaxSize(),
                )
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            Text(channel.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${channel.entries.size} titles · ${channel.order.label}", color = DualMuted, fontSize = 11.sp, maxLines = 1)
            Spacer(Modifier.weight(1f))
            val empty = channel.entries.isEmpty()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent)
                    .clickable { if (empty) startAddingShows(channel.id) else onPlay() }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Icon(if (empty) Icons.Rounded.Add else Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                Text(if (empty) "Add shows" else if (live) "On air" else "Watch", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** My Channels, full page: all channels and Up Next, or one channel's settings and lineup. */
@Composable
internal fun MyChannelsPage(
    channelId: String?,
    accent: Color,
    tap: (() -> Unit) -> Unit,
    onOpenChannel: (String?) -> Unit,
    onBack: () -> Unit,
) {
    val data by MyChannels.data.collectAsState()
    val channel = channelId?.let { id -> data.channels.firstOrNull { it.id == id } }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { tap { if (channel != null) onOpenChannel(null) else onBack() } }.padding(6.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(channel?.name ?: "My Channels", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1)
            if (channel != null) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = "Rename",
                    tint = accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            tap {
                                DualScreenKeyboard.startEditing(
                                    DualScreenKeyboard.TextRequest("Channel name", "Save") { MyChannels.rename(channel.id, it) },
                                    initial = channel.name,
                                )
                            }
                        }
                        .padding(6.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (channel == null) ChannelsList(data.channels, data.queue, accent, tap, onOpenChannel) else ChannelEditor(channel, accent, tap) { onOpenChannel(null) }
    }
}

@Composable
private fun ChannelsList(
    channels: List<MyChannel>,
    queue: List<com.nuvio.app.features.thor.QueueItem>,
    accent: Color,
    tap: (() -> Unit) -> Unit,
    onOpenChannel: (String?) -> Unit,
) {
    val air by MyChannels.onAir.collectAsState()
    Text(
        "Build your own 24/7 channels from your favourite shows and movies. To add a title, open it on the top screen and tap Add to channel here.",
        color = DualMuted,
        fontSize = 12.sp,
    )
    Spacer(Modifier.height(10.dp))
    channels.forEach { channel ->
        val live = air?.channelId == channel.id
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(DualSurface)
                .border(1.dp, if (live) accent else Color.Transparent, RoundedCornerShape(14.dp))
                .clickable { tap { onOpenChannel(channel.id) } }
                .padding(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(channel.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    "${channel.entries.size} titles · ${channel.order.label}" + if (channel.noRepeats) " · no repeats" else "",
                    color = DualMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
            SmallAction(if (live) "Stop" else "Watch", if (live) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, accent) {
                tap { if (live) MyChannels.stop() else MyChannels.start(channel.id) }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    SmallAction("New channel", Icons.Rounded.Add, accent) { tap { newChannelWithName { onOpenChannel(it); startAddingShows(it) } } }

    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("Up Next", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (queue.isNotEmpty()) {
            Text("Clear", color = accent, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { tap(MyChannels::clearQueue) }.padding(6.dp))
        }
    }
    Text(
        if (queue.isEmpty()) "Queue movies and shows with Play next / Up Next on a title. They play after the current video, before any channel." else "Plays after the current video, top first.",
        color = DualMuted,
        fontSize = 12.sp,
    )
    Spacer(Modifier.height(6.dp))
    queue.forEachIndexed { index, item ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(DualSurface)
                .padding(8.dp),
        ) {
            AsyncImage(
                model = item.poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 30.dp, height = 44.dp).clip(RoundedCornerShape(5.dp)).background(DualSurfaceRaised),
            )
            Spacer(Modifier.width(10.dp))
            Text("${index + 1}. ${item.label}", color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (index > 0) IconTap(Icons.Rounded.KeyboardArrowUp, "Move up") { tap { MyChannels.moveUp(item.key) } }
            IconTap(Icons.Rounded.Close, "Remove") { tap { MyChannels.removeFromQueue(item.key) } }
        }
    }
}

@Composable
private fun ChannelEditor(channel: MyChannel, accent: Color, tap: (() -> Unit) -> Unit, onDeleted: () -> Unit) {
    val air by MyChannels.onAir.collectAsState()
    val live = air?.channelId == channel.id
    var confirmDelete by remember(channel.id) { mutableStateOf(false) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        SmallAction(if (live) "Stop channel" else "Watch now", if (live) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, accent, filled = true) {
            tap { if (live) MyChannels.stop() else MyChannels.start(channel.id) }
        }
    }
    if (live) {
        air?.let { onAir ->
            Spacer(Modifier.height(8.dp))
            OnAirBanner(onAir.channelName, onAir.now?.label, onAir.message, onAir.tuning, accent, tap)
            if (onAir.upcoming.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Coming up", color = DualMuted, fontSize = 12.sp)
                onAir.upcoming.take(4).forEach { slot ->
                    Text("· ${slot.label}", color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    Text("Order", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
    ChannelOrder.entries.forEach { order ->
        val selected = channel.order == order
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) accent.copy(alpha = 0.18f) else DualSurface)
                .border(1.dp, if (selected) accent else Color.Transparent, RoundedCornerShape(12.dp))
                .clickable { tap { MyChannels.setOrder(channel.id, order) } }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(order.label, color = if (selected) accent else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(order.blurb, color = DualMuted, fontSize = 12.sp)
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DualSurface)
            .clickable { tap { MyChannels.setNoRepeats(channel.id, !channel.noRepeats) } }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("No repeats", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("Nothing plays twice until the whole lineup has played", color = DualMuted, fontSize = 12.sp)
        }
        Text(if (channel.noRepeats) "On" else "Off", color = if (channel.noRepeats) accent else DualMuted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }

    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("Lineup (${channel.entries.size})", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        SmallAction("Add shows", Icons.Rounded.Add, accent, filled = channel.entries.isEmpty()) { tap { startAddingShows(channel.id) } }
    }
    Text(
        "Add shows opens Search on the top screen: tap any show or movie (in Search, Home or Library) to add it, then Done. " +
            "Or hold a poster anywhere and pick Add to channel.",
        color = DualMuted,
        fontSize = 12.sp,
    )
    Spacer(Modifier.height(6.dp))
    channel.entries.forEach { entry ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(DualSurface)
                .clickable { tap { DualScreenAppBridge.navigator?.openDetails(entry.type, entry.id, entry.name) } }
                .padding(8.dp),
        ) {
            AsyncImage(
                model = entry.poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 30.dp, height = 44.dp).clip(RoundedCornerShape(5.dp)).background(DualSurfaceRaised),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.name, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (entry.type == "movie") "Movie" else "Show", color = DualMuted, fontSize = 11.sp)
            }
            IconTap(Icons.Rounded.Close, "Remove") { tap { MyChannels.removeFromChannel(channel.id, entry.id) } }
        }
    }

    Spacer(Modifier.height(20.dp))
    Text(
        text = if (confirmDelete) "Tap again to delete ${channel.name}" else "Delete channel",
        color = Color(0xFFFF6B6B),
        fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable {
                tap {
                    if (confirmDelete) {
                        MyChannels.deleteChannel(channel.id)
                        onDeleted()
                    } else {
                        confirmDelete = true
                    }
                }
            }
            .padding(6.dp),
    )
}

@Composable
private fun SmallAction(label: String, icon: ImageVector, accent: Color, filled: Boolean = false, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (filled) accent else accent.copy(alpha = 0.16f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) Color.Black else accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (filled) Color.Black else accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun IconTap(icon: ImageVector, description: String, onClick: () -> Unit) {
    Icon(
        icon,
        contentDescription = description,
        tint = DualMuted,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(6.dp).size(20.dp),
    )
}

/** Starts filling [channelId]: the top screen goes to Search, and tapping posters adds them. */
internal fun startAddingShows(channelId: String) {
    com.nuvio.app.features.thor.ChannelPicking.start(channelId)
    DualScreenAppBridge.navigator?.openSection(DualScreenSection.Search)
}
