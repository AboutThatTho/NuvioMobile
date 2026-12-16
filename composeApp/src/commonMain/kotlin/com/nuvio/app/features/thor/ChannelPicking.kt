package com.nuvio.app.features.thor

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.nuvio.app.core.ui.NuvioToastController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private val PickAccent = Color(0xFFFFC83D)
private val PickSurface = Color(0xFF181B22)
private val PickMuted = Color(0xFF9AA3AE)

/**
 * Adding shows to a channel without opening each one: while a channel is being filled, tapping a
 * poster anywhere (Search, Home, Library) adds it to the channel, or takes it out again, instead of
 * opening it. A banner says which channel and has Done.
 */
object ChannelPicking {
    private val mutableTarget = MutableStateFlow<String?>(null)
    val target: StateFlow<String?> = mutableTarget.asStateFlow()

    fun start(channelId: String) {
        mutableTarget.value = channelId
    }

    fun finish() {
        mutableTarget.value = null
    }

    /** A poster was tapped. True when it went into (or out of) the channel being filled. */
    fun handleTap(type: String, id: String, name: String, poster: String?): Boolean {
        val channelId = mutableTarget.value ?: return false
        val channel = MyChannels.channel(channelId) ?: run {
            finish()
            return false
        }
        if (id.isBlank() || !fits(type)) {
            NuvioToastController.show("Only shows and movies can go in a channel")
            return true
        }
        val added = toggle(channel.id, ChannelEntry(type = type, id = id, name = name, poster = poster))
        NuvioToastController.show(if (added) "Added $name to ${channel.name}" else "Took $name out of ${channel.name}", 1_800L)
        return true
    }

    /** Adds the title, or takes it out if it's already there. True when it was added. */
    fun toggle(channelId: String, entry: ChannelEntry): Boolean {
        val channel = MyChannels.channel(channelId) ?: return false
        return if (channel.entries.any { it.id == entry.id }) {
            MyChannels.removeFromChannel(channelId, entry.id)
            false
        } else {
            MyChannels.addToChannel(channelId, entry)
            true
        }
    }

    fun fits(type: String): Boolean = type.lowercase() in setOf("movie", "series", "tv", "show", "anime")
}

/** The bar shown while filling a channel: which one, how many titles, and Done. */
@Composable
fun ChannelPickingBanner() {
    val target by ChannelPicking.target.collectAsState()
    val data by MyChannels.data.collectAsState()
    val channel = target?.let { id -> data.channels.firstOrNull { it.id == id } } ?: return
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier.fillMaxSize().navigationBarsPadding().padding(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(PickSurface)
                .border(1.dp, PickAccent, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Adding to ${channel.name} · ${channel.entries.size} title${if (channel.entries.size == 1) "" else "s"}",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("Tap any show or movie to add it. Tap again to take it out.", color = PickMuted, fontSize = 12.sp, maxLines = 2)
            }
            Spacer(Modifier.width(12.dp))
            Text(
                "Done",
                color = Color.Black,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(PickAccent)
                    .clickable { ChannelPicking.finish() }
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            )
        }
    }
}

/**
 * From holding a poster: tick the channels it should be in, or make a new channel with it.
 * [onFillChannel] starts adding more titles to a channel by tapping posters.
 */
@Composable
fun AddToChannelDialog(
    type: String,
    id: String,
    name: String,
    poster: String?,
    onDismiss: () -> Unit,
    onFillChannel: (String) -> Unit = {},
) {
    val data by MyChannels.data.collectAsState()
    var newName by remember { mutableStateOf("") }
    val entry = ChannelEntry(type = type, id = id, name = name, poster = poster)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(PickSurface)
                .padding(18.dp),
        ) {
            Text("Add to channel", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(name, color = PickMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            Column(modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                if (data.channels.isEmpty()) {
                    Text("No channels yet. Name one below and this goes straight in.", color = PickMuted, fontSize = 13.sp)
                }
                data.channels.forEach { channel ->
                    val inIt = channel.entries.any { it.id == id }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (inIt) PickAccent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f))
                            .clickable { ChannelPicking.toggle(channel.id, entry) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            if (inIt) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (inIt) PickAccent else PickMuted,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(channel.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${channel.entries.size} title${if (channel.entries.size == 1) "" else "s"}", color = PickMuted, fontSize = 12.sp)
                        }
                        Text(
                            "Add more",
                            color = PickAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (!inIt) ChannelPicking.toggle(channel.id, entry)
                                    onFillChannel(channel.id)
                                }
                                .padding(6.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("New channel", color = PickMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val create = {
                    if (newName.isNotBlank()) {
                        val channel = MyChannels.createChannel(newName.trim())
                        MyChannels.addToChannel(channel.id, entry)
                        NuvioToastController.show("Made ${channel.name} with $name in it")
                        newName = ""
                    }
                }
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                        .padding(horizontal = 12.dp),
                ) {
                    if (newName.isEmpty()) Text("Name, e.g. Saturday cartoons", color = PickMuted.copy(alpha = 0.7f), fontSize = 14.sp)
                    BasicTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(PickAccent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { create() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Icon(
                    Icons.Filled.Add,
                    contentDescription = "Create",
                    tint = Color.Black,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (newName.isNotBlank()) PickAccent else PickAccent.copy(alpha = 0.35f))
                        .clickable { create() }
                        .padding(10.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Done",
                color = Color.Black,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.End)
                    .clip(RoundedCornerShape(50))
                    .background(PickAccent)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 22.dp, vertical = 9.dp),
            )
        }
    }
}
