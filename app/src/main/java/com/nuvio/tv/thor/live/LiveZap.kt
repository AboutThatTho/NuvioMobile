package com.nuvio.tv.thor.live

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.thor.ThorLinkTv
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Channel surfing inside the player, like a cable box: up/down (or CH+/CH-) changes channel when the player's
 * controls are hidden, a banner shows what's on now and next, left opens the channel list, and "last channel"
 * flips back. Keys reach us from MainActivity.dispatchKeyEvent's one-line hook.
 */
object LiveZap {
    /** The channel playing (or about to). Null when the player isn't showing Live TV. */
    val current = MutableStateFlow<LiveChannel?>(null)
    /** The channel the banner shows: while you're flicking through, it runs ahead of [current]. */
    val preview = MutableStateFlow<LiveChannel?>(null)
    val bannerVisible = MutableStateFlow(false)
    val listOpen = MutableStateFlow(false)

    private var list: List<LiveChannel> = emptyList()
    private var previous: LiveChannel? = null
    private var expecting = false
    private var active = false
    private val main = Handler(Looper.getMainLooper())
    private val tune = Runnable { preview.value?.let { if (it != current.value) switchTo(it) } }
    private val hideBanner = Runnable { bannerVisible.value = false }

    /** A channel is being opened from Live TV, Sports or the list. */
    fun started(c: LiveChannel, from: List<LiveChannel>) {
        if (current.value != null && current.value != c) previous = current.value
        current.value = c
        preview.value = c
        if (from.isNotEmpty()) list = from
        if (list.none { it.key == c.key }) list = LiveRepository.channels.value
        expecting = true
        showBanner()
    }

    internal fun attached() {
        active = expecting
        expecting = false
        if (!active) {
            current.value = null
            listOpen.value = false
            bannerVisible.value = false
        }
    }

    internal fun detached() {
        if (expecting) return // we're swapping channels
        active = false
        current.value = null
        listOpen.value = false
        bannerVisible.value = false
    }

    private fun showBanner() {
        bannerVisible.value = true
        main.removeCallbacks(hideBanner)
        main.postDelayed(hideBanner, 5_000)
    }

    private fun step(delta: Int) {
        val channels = list.ifEmpty { LiveRepository.channels.value }
        if (channels.isEmpty()) return
        val from = preview.value ?: current.value ?: return
        val i = channels.indexOfFirst { it.key == from.key }
        val next = channels[((if (i < 0) 0 else i + delta) % channels.size + channels.size) % channels.size]
        preview.value = next
        showBanner()
        // Wait for the presses to stop before tuning, so flicking through doesn't load every channel.
        main.removeCallbacks(tune)
        main.postDelayed(tune, 700)
    }

    fun switchTo(c: LiveChannel) {
        main.removeCallbacks(tune)
        listOpen.value = false
        if (c == current.value) return
        started(c, list)
        ThorLinkTv.replacePlayer(channelRoute(c))
    }

    fun channelList(): List<LiveChannel> = list.ifEmpty { LiveRepository.channels.value }

    /** From MainActivity: true when the key was ours. */
    fun onKey(event: KeyEvent): Boolean {
        if (!active || current.value == null) return false
        if (listOpen.value) return false // the list has focus and handles its own keys
        val vm = ThorLinkTv.openPlayer ?: return false
        val ui = vm.controller.uiState.value
        val busy = ui.showControls || ui.showSourcesPanel || ui.showEpisodesPanel || ui.showAudioOverlay || ui.showSubtitleOverlay ||
            ui.showMoreDialog || ui.showPartyPanel || ui.showSubtitleStylePanel || ui.showSpeedDialog || ui.showChaptersPanel
        val code = event.keyCode
        val always = code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_CHANNEL_DOWN ||
            code == KeyEvent.KEYCODE_LAST_CHANNEL || code == KeyEvent.KEYCODE_GUIDE
        if (busy && !always) return false
        val down = event.action == KeyEvent.ACTION_DOWN
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> if (down) step(-1)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> if (down) step(1)
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_GUIDE -> if (down && event.repeatCount == 0) {
                bannerVisible.value = false
                listOpen.value = true
            }
            KeyEvent.KEYCODE_LAST_CHANNEL -> if (down && event.repeatCount == 0) previous?.let { switchTo(it) }
            KeyEvent.KEYCODE_INFO -> if (down) showBanner()
            else -> return false
        }
        return true
    }
}



/** The channel banner and the channel list, drawn over the player. */
@Composable
fun LiveZapOverlay() {
    val current by LiveZap.current.collectAsState()
    if (current == null) return
    Banner()
    ChannelList()
}

@Composable
private fun Banner() {
    val visible by LiveZap.bannerVisible.collectAsState()
    val shown by LiveZap.preview.collectAsState()
    val current by LiveZap.current.collectAsState()
    val now = rememberNow(15_000L)
    Box(Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, bottom = 40.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = visible && shown != null,
            enter = slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(220)) { it / 2 } + fadeOut(tween(220)),
        ) {
            val c = shown ?: return@AnimatedVisibility
            val (on, next) = LiveRepository.nowNext(c, now)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xF0151824), Color(0xE00E1014))))
                    .padding(18.dp),
            ) {
                Text("${c.number}", color = Gold, fontSize = 30.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(76.dp))
                Logo(c, 110.dp, 64.dp)
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (c != current) {
                            Spacer(Modifier.width(10.dp))
                            Text("Tuning…", color = Muted, fontSize = 14.sp)
                        }
                    }
                    if (on != null) {
                        Text("Now  ${on.title}", color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val f = ((now - on.startMs).toFloat() / (on.endMs - on.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(clockText(on.startMs), color = Muted, fontSize = 12.sp)
                            Box(Modifier.padding(horizontal = 8.dp).width(260.dp).height(4.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.15f))) {
                                Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Gold))
                            }
                            Text(clockText(on.endMs), color = Muted, fontSize = 12.sp)
                        }
                    } else {
                        Text(c.group, color = Muted, fontSize = 15.sp)
                    }
                    if (next != null) Text("Next  ${clockText(next.startMs)}  ${next.title}", color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(clockText(now), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("▲▼ channels  ◀ list", color = Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ChannelList() {
    val open by LiveZap.listOpen.collectAsState()
    val current by LiveZap.current.collectAsState()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
        AnimatedVisibility(
            visible = open,
            enter = slideInHorizontally(tween(240)) { -it } + fadeIn(tween(240)),
            exit = slideOutHorizontally(tween(200)) { -it } + fadeOut(tween(200)),
        ) {
            val channels = remember(open) { LiveZap.channelList() }
            val start = channels.indexOfFirst { it.key == current?.key }.coerceAtLeast(0)
            val state = rememberLazyListState(initialFirstVisibleItemIndex = (start - 3).coerceAtLeast(0))
            val focus = remember { FocusRequester() }
            val now = rememberNow()
            BackHandler(open) { LiveZap.listOpen.value = false }
            LaunchedEffect(open) {
                if (open) {
                    delay(60)
                    runCatching { focus.requestFocus() }
                }
            }
            Column(
                Modifier
                    .width(460.dp)
                    .fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(Color(0xF5101320), Color(0xE0101320), Color.Transparent)))
                    .padding(start = 28.dp, end = 20.dp, top = 28.dp, bottom = 20.dp),
            ) {
                Text("Channels", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("OK to watch · hold OK to favourite · Back to close", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                LazyColumn(state = state) {
                    itemsIndexed(channels, key = { _, c -> c.key }) { i, c ->
                        val (on, _) = LiveRepository.nowNext(c, now)
                        FocusBox(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp).let { if (i == start) it.focusRequester(focus) else it },
                            selected = c.key == current?.key,
                            onLongClick = { LiveRepository.toggleFavorite(c) },
                            onClick = { LiveZap.switchTo(c) },
                        ) { f ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                                Text("${c.number}", color = Muted, fontSize = 13.sp, modifier = Modifier.width(40.dp))
                                Logo(c, 54.dp, 34.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        (if (LiveRepository.isFavorite(c)) "★ " else "") + c.name,
                                        color = if (f || c.key == current?.key) Color.White else Color.White.copy(alpha = 0.85f),
                                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    if (on != null) Text(on.title, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
