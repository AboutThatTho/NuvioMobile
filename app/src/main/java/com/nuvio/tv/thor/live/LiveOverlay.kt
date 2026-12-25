package com.nuvio.tv.thor.live

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.thor.ThorLinkTv
import com.nuvio.tv.thor.ui.redesign.ThorText

/** The picture's place while the guide is open: top right, this share of the width, 16:9. The player reads these too. */
object LivePreview {
    const val WIDTH_FRACTION = 0.36f
    val PAD: Dp = 22.dp
    val CORNER: Dp = 10.dp

    /** The picture's width for a screen [screenWidth] wide: the player sizes it as fillMaxWidth after its padding. */
    fun width(screenWidth: Dp): Dp = (screenWidth - PAD) * WIDTH_FRACTION
}

/**
 * The guide over the playing channel. Everything is drawn around a window where the picture keeps playing, so you
 * always see what's on while you browse. OK on another channel switches the picture; OK on the one playing (or Back)
 * returns to full screen. Moving around never tunes.
 */
@Composable
internal fun LiveGuideOverlay() {
    val open by LiveZap.guideOpen.collectAsState()
    val playing by LiveZap.current.collectAsState()
    AnimatedVisibility(open && playing != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(140))) {
        val current = playing ?: return@AnimatedVisibility
        BackHandler { LiveZap.closeGuide() }
        val now = rememberNow(15_000L)
        val all = remember(open) { LiveZap.channelList() }
        val setup by LiveRepository.setup.collectAsState()
        val recent by LiveRepository.recent.collectAsState()
        val groups = remember(all) { all.map { it.group }.distinct().filter { it.isNotBlank() } }
        var group by rememberSaveable { mutableStateOf("All channels") }
        val shown = remember(all, group, setup, recent) {
            when (group) {
                "All channels" -> all
                "Favourites" -> all.filter { LiveRepository.isFavorite(it) }
                "Recent" -> recent.mapNotNull { k -> all.firstOrNull { it.key == k } }
                else -> all.filter { it.group == group }
            }.ifEmpty { all }
        }
        var focus by remember { mutableStateOf(GuideFocus(null, null, null)) }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val previewW = LivePreview.width(maxWidth)
            val previewH = previewW * 9f / 16f
            val pad = LivePreview.PAD
            val holeX = maxWidth - pad - previewW
            // The page, with a window cut out where the player draws the picture.
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    val hx = holeX.toPx(); val hy = pad.toPx()
                    clipRect(hx, hy, hx + previewW.toPx(), hy + previewH.toPx(), ClipOp.Difference) {
                        drawRect(LiveLook.Bg.copy(alpha = 0.97f), Offset.Zero, Size(size.width, size.height))
                    }
                    drawContent()
                },
            )
            // A thin frame and the Playing line under the picture.
            Box(Modifier.offset(x = holeX - 1.dp, y = pad - 1.dp).size(previewW + 2.dp, previewH + 2.dp).border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(LivePreview.CORNER)))
            Row(Modifier.offset(x = holeX, y = pad + previewH + 8.dp).width(previewW), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(LiveLook.Coral))
                Spacer(Modifier.width(8.dp))
                val on = LiveRepository.nowNext(current, now).first
                ThorText("PLAYING  ${current.number}  ${current.title}" + (on?.let { "  ·  ${it.title}" } ?: ""), 13.sp, Color.White, FontWeight.Bold, modifier = Modifier.weight(1f))
            }

            Column(Modifier.fillMaxSize().padding(start = 40.dp, end = pad, top = pad, bottom = 8.dp)) {
                // What you're on: the focused listing, beside the picture.
                Row(Modifier.fillMaxWidth().height(previewH + 26.dp)) {
                    Column(Modifier.weight(1f).padding(end = 24.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ThorText("Live TV", 26.sp, Color.White, FontWeight.Black)
                            Spacer(Modifier.width(14.dp))
                            ThorText(clockText(now), 16.sp, LiveLook.Soft, FontWeight.SemiBold, tabular = true)
                            Spacer(Modifier.weight(1f))
                            val sleepAt by LiveZap.sleepAt.collectAsState()
                            NowChip(sleepAt?.let { "Sleep in ${((it - System.currentTimeMillis()) / 60_000L + 1)} min" } ?: "Sleep timer") { LiveZap.cycleSleep() }
                            Spacer(Modifier.width(10.dp))
                            NowChip("Player options") {
                                LiveZap.closeGuide()
                                ThorLinkTv.openPlayer?.onEvent(com.nuvio.tv.ui.screens.player.PlayerEvent.OnToggleControls)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        GuideInfo(focus.channel, focus.program, focus.cell, current.key, now, Modifier, showArt = false)
                    }
                    Spacer(Modifier.width(previewW))
                }
                // Groups, like a TV's channel lists.
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    items(listOf("All channels", "Favourites", "Recent") + groups) { g ->
                        GroupChip(g, g == group) { group = g }
                    }
                }
                androidx.compose.runtime.key(group) {
                    GuideGrid(
                        shown, current.key, Modifier.weight(1f),
                        onWatch = { c -> LiveZap.switchTo(c) }, // the picture changes; the guide stays
                        onReturn = { LiveZap.closeGuide() },
                        onFocusChange = { focus = it },
                        onSetup = null,
                        channelWidth = 220.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupChip(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    ThorText(
        label, 14.sp,
        when { focused -> Color(0xFF111820); selected -> LiveLook.Amber; else -> LiveLook.Soft },
        if (selected || focused) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (focused) LiveLook.Ivory else if (selected) Color.White.copy(alpha = 0.1f) else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}
