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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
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
import kotlinx.coroutines.launch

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

    /**
     * The guide over the player, TiviMate-style: the playing channel shrinks into the top-right corner (the same
     * player, never a second one) while you browse. The player reads [guideOpen] to resize its picture.
     */
    val guideOpen = MutableStateFlow(false)
    /** Open the guide as soon as the next channel starts (Live TV opens this way). */
    @Volatile var guideOnStart = false

    fun openGuide() {
        bannerVisible.value = false
        listOpen.value = false
        closeStrip()
        // The player's own controls would sit under the guide: put them away.
        ThorLinkTv.openPlayer?.let { vm -> if (vm.controller.uiState.value.showControls) vm.onEvent(com.nuvio.tv.ui.screens.player.PlayerEvent.OnToggleControls) }
        guideOpen.value = true
    }

    fun closeGuide() { guideOpen.value = false }

    /** The Quick Switch strip: favourites and recent channels to flick through without tuning. */
    val stripOpen = MutableStateFlow(false)
    val stripItems = MutableStateFlow<List<LiveChannel>>(emptyList())
    val stripIndex = MutableStateFlow(0)
    /** A switch that failed: the channel that wouldn't play, and the one to go back to. */
    val failed = MutableStateFlow<Pair<LiveChannel, LiveChannel>?>(null)
    private val quick = QuickSwitch()
    /** Tunes asked for, for the tests' "no tune while browsing" check. */
    @Volatile var tunes = 0; private set
    private var lastGood: LiveChannel? = null
    private var swallowUp: Int? = null
    private var watchJob: kotlinx.coroutines.Job? = null
    private val hideStrip = Runnable { closeStrip() }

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
            guideOpen.value = false
            closeStrip()
            return
        }
        if (guideOnStart) { guideOnStart = false; guideOpen.value = true }
        // Follow the player: remember the last channel that played, and offer it back if a switch fails.
        watchJob?.cancel()
        val vm = ThorLinkTv.openPlayer ?: return
        watchJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate).launch {
            // A station also follows the playback clock: to fetch the next episode ahead and spot the end.
            launch {
                vm.controller.playbackTimeline.collect {
                    val c = current.value ?: return@collect
                    if (Stations.isStation(c)) stationTick(c, vm, vm.controller.uiState.value)
                }
            }
            vm.controller.uiState.collect { ui ->
                val c = current.value ?: return@collect
                if (Stations.isStation(c)) stationTick(c, vm, ui)
                if (ui.isPlaying && !ui.isBuffering) { lastGood = c; if (failed.value?.first == c) failed.value = null }
                else if (ui.error != null) {
                    val back = lastGood
                    if (back != null && back.key != c.key && failed.value?.first != c) { failed.value = c to back; closeStrip() }
                }
            }
        }
    }

    internal fun detached() {
        if (expecting) return // we're swapping channels
        active = false
        current.value = null
        listOpen.value = false
        bannerVisible.value = false
        closeStrip()
        guideOpen.value = false
        failed.value = null
        watchJob?.cancel()
    }

    // ---------------------------------------------------------------- Quick Switch

    /** Opens the strip over the playing channel. Nothing tunes until OK. */
    fun openStrip(): Boolean {
        val channels = channelList()
        val byKey = channels.associateBy { it.key }
        val favs = channels.filter { LiveRepository.isFavorite(it) }.map { it.key }
        val playing = current.value?.key
        val i = channels.indexOfFirst { it.key == playing }
        val around = if (i >= 0) (1..6).flatMap { listOf(channels[(i + it) % channels.size].key) } else channels.take(6).map { it.key }
        if (!quick.show(favs, LiveRepository.recent.value, playing, allowed = { it in byKey }, fallback = around)) return false
        stripItems.value = quick.items.mapNotNull { byKey[it] }
        stripIndex.value = quick.index
        stripOpen.value = true
        bannerVisible.value = false
        idle()
        return true
    }

    fun closeStrip() {
        quick.close()
        stripOpen.value = false
        main.removeCallbacks(hideStrip)
    }

    private fun idle() {
        main.removeCallbacks(hideStrip)
        main.postDelayed(hideStrip, 8_000)
    }

    private fun stripKey(event: KeyEvent): Boolean {
        val code = event.keyCode
        val key = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> QuickSwitch.Key.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> QuickSwitch.Key.RIGHT
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> QuickSwitch.Key.OK
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> QuickSwitch.Key.BACK
            KeyEvent.KEYCODE_DPAD_UP -> QuickSwitch.Key.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> QuickSwitch.Key.DOWN
            else -> return false // volume, CH+/-, Last and the rest keep working as before
        }
        if (event.action != KeyEvent.ACTION_DOWN) return true
        idle()
        when (val r = quick.key(key, repeat = event.repeatCount > 0)) {
            QuickSwitch.Result.Moved -> stripIndex.value = quick.index
            QuickSwitch.Result.Closed -> { swallowUp = code; closeStrip() }
            is QuickSwitch.Result.Switch -> {
                swallowUp = code
                closeStrip()
                stripItems.value.firstOrNull { it.key == r.key }?.let { switchTo(it) }
            }
            QuickSwitch.Result.Ignored -> {}
        }
        return true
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
        failed.value = null
        if (c == current.value) return
        tunes++
        if (Stations.isStation(c)) { playStation(c, list) { ThorLinkTv.replacePlayer(it) }; return }
        started(c, list)
        ThorLinkTv.replacePlayer(channelRoute(c))
    }

    // ---------------------------------------------------------------- 24/7 stations

    private val stationScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    private var stationSlot: StationSchedule.Slot? = null
    private var stationSeeked = false
    private var stationPrefetched = false
    private var stationAdvancing = false

    /** Finds what's on [c] now, then [open]s the player there; the player then joins at the clock's point in the episode. */
    fun playStation(c: LiveChannel, from: List<LiveChannel>, open: (String) -> Unit) {
        LiveReminders.flash("Tuning in · ${c.number} ${c.title}", "Finding this episode's stream…", hold = true)
        stationScope.launch {
            val t = Stations.tune(c)
            LiveReminders.clear()
            if (t == null) {
                LiveReminders.flash(c.title, "None of your add-ons has a stream for what's on right now.")
                return@launch
            }
            LiveRepository.played(c)
            started(c, from.ifEmpty { list })
            stationSlot = t.slot
            stationSeeked = false
            stationPrefetched = false
            stationAdvancing = false
            open(t.route)
        }
    }

    /** Joins at the clock's point, fetches the next episode ahead, and changes over when this one ends. */
    private fun stationTick(c: LiveChannel, vm: com.nuvio.tv.ui.screens.player.PlayerViewModel, ui: com.nuvio.tv.ui.screens.player.PlayerUiState) {
        val slot = stationSlot ?: return
        val time = vm.controller.playbackTimeline.value
        val duration = time?.duration ?: 0L
        val position = time?.currentPosition ?: 0L
        if (!stationSeeked && duration > 0 && !ui.isBuffering) {
            stationSeeked = true
            val offset = LiveClock.now() - slot.startMs
            if (offset > 8_000L && offset < duration - 15_000L) vm.onEvent(com.nuvio.tv.ui.screens.player.PlayerEvent.OnSeekTo(offset))
        }
        if (!stationPrefetched && duration > 0 && position > duration - 120_000L) {
            stationPrefetched = true
            Stations.prefetch(c, slot)
        }
        if (ui.playbackEnded && !stationAdvancing) {
            stationAdvancing = true
            stationScope.launch {
                // Ended early: the next episode from its start. Ended late: the next one at the clock's point.
                val t = Stations.tune(c, at = maxOf(LiveClock.now(), slot.endMs + 1)) ?: run {
                    LiveReminders.flash(c.title, "The next episode has no stream right now.")
                    return@launch
                }
                started(c, list)
                stationSlot = t.slot
                stationSeeked = false
                stationPrefetched = false
                stationAdvancing = false
                ThorLinkTv.replacePlayer(t.route)
            }
        }
    }

    fun channelList(): List<LiveChannel> = list.ifEmpty { LiveRepository.channels.value }

    /** From MainActivity: true when the key was ours. */
    fun onKey(event: KeyEvent): Boolean {
        if (!active || current.value == null) return false
        // The key-up after OK or Back closed the strip belongs to the strip, not the player.
        if (event.action == KeyEvent.ACTION_UP && swallowUp == event.keyCode) { swallowUp = null; return true }
        if (stripOpen.value) return stripKey(event)
        failed.value?.let { (_, back) ->
            val code = event.keyCode
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) { swallowUp = code; switchTo(back) }
                return true
            }
            if (code == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_DOWN) { swallowUp = code; failed.value = null }
                return true
            }
        }
        if (listOpen.value || guideOpen.value) return false // the list or guide has focus and handles its own keys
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
            // OK, Left or Guide: the guide over the picture.
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_GUIDE -> if (down && event.repeatCount == 0) openGuide()
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (down && event.repeatCount == 0) { swallowUp = code; openGuide() }
            KeyEvent.KEYCODE_LAST_CHANNEL -> if (down && event.repeatCount == 0) previous?.let { switchTo(it) }
            // Right on a live channel (controls hidden) opens Quick Switch; there's nothing ahead of live to seek to.
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down && event.repeatCount == 0) openStrip()
            KeyEvent.KEYCODE_INFO -> if (down) showBanner()
            // Number keys tune by channel number, like a TV: type 9, 0, 0 for DBZ 24/7.
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> if (down && event.repeatCount == 0) digit(code - KeyEvent.KEYCODE_0)
            else -> return false
        }
        return true
    }

    // ---------------------------------------------------------------- channel numbers and sleep

    /** Digits typed so far, shown big in the corner until they tune. */
    val typed = MutableStateFlow<String?>(null)
    private val tuneTyped = Runnable {
        val n = typed.value?.toIntOrNull()
        typed.value = null
        val c = n?.let { num -> channelList().firstOrNull { it.number == num } ?: LiveRepository.channels.value.firstOrNull { it.number == num } }
        if (c != null) switchTo(c) else if (n != null) LiveReminders.flash("Channel $n", "There's no channel $n.")
    }

    private fun digit(d: Int) {
        typed.value = ((typed.value ?: "") + d).takeLast(4)
        main.removeCallbacks(tuneTyped)
        main.postDelayed(tuneTyped, 1_600L)
    }

    /** When the sleep timer turns the TV off, or null. */
    val sleepAt = MutableStateFlow<Long?>(null)
    private val sleep = Runnable {
        sleepAt.value = null
        if (current.value != null) ThorLinkTv.stopPlayback()
    }

    /** Off, 30, 60, 90, 120 minutes, then off again. */
    fun cycleSleep() {
        val left = sleepAt.value?.let { ((it - System.currentTimeMillis()) / 60_000L).toInt() }
        val next = when {
            left == null -> 30
            left < 30 -> 60
            left < 60 -> 90
            left < 90 -> 120
            else -> null
        }
        main.removeCallbacks(sleep)
        sleepAt.value = next?.let { System.currentTimeMillis() + it * 60_000L }
        if (next != null) main.postDelayed(sleep, next * 60_000L)
    }
}



/** The channel banner and the channel list, drawn over the player. */
@Composable
fun LiveZapOverlay() {
    val current by LiveZap.current.collectAsState()
    if (current == null) return
    TypedNumber()
    Banner()
    ChannelList()
    LiveGuideOverlay()
    QuickSwitchStrip()
    SwitchFailed()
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
                        Text(c.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                        (if (LiveRepository.isFavorite(c)) "★ " else "") + c.title,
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

/** Quick Switch, over the playing channel: what's playing stays on its own line while you flick through cards. */
@Composable
private fun QuickSwitchStrip() {
    val open by LiveZap.stripOpen.collectAsState()
    val items by LiveZap.stripItems.collectAsState()
    val index by LiveZap.stripIndex.collectAsState()
    val playing by LiveZap.current.collectAsState()
    val now = rememberNow(15_000L)
    AnimatedVisibility(
        visible = open && playing != null,
        enter = slideInVertically(tween(200)) { it / 3 } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(180)) { it / 3 } + fadeOut(tween(180)),
    ) {
        QuickSwitchContent(playing ?: return@AnimatedVisibility, items, index, now)
    }
}

@Composable
internal fun QuickSwitchContent(playing: LiveChannel, items: List<LiveChannel>, index: Int, now: Long) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.22f to LiveLook.Bg.copy(alpha = 0.82f), 1f to LiveLook.Bg.copy(alpha = 0.97f)))
                .padding(start = 28.dp, end = 28.dp, top = 36.dp, bottom = 16.dp),
        ) {
            val (on, _) = LiveRepository.nowNext(playing, now)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape).background(LiveLook.Coral))
                Spacer(Modifier.width(10.dp))
                Text("PLAYING", color = LiveLook.Coral, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(18.dp))
                Text("${playing.number}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(14.dp))
                Text(playing.title + (on?.let { "   /   ${it.title}" } ?: ""), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(clockText(now), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            // Three cards with the focused one in the middle where there's room.
            val start = (index - 1).coerceIn(0, (items.size - 3).coerceAtLeast(0))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (i in start until minOf(items.size, start + 3)) {
                    QuickCard(items[i], i == index, now, Modifier.weight(1f))
                }
                repeat(3 - (minOf(items.size, start + 3) - start)) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Hint("OK", "Switch channel")
                Spacer(Modifier.width(36.dp))
                Hint("Back", "Keep watching")
                Spacer(Modifier.width(36.dp))
                Hint("◀ ▶", "Browse")
            }
        }
    }
}

@Composable
private fun Hint(key: String, label: String) {
    Text(key, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 4.dp))
    Spacer(Modifier.width(10.dp))
    Text(label, color = Color.White, fontSize = 16.sp)
}

@Composable
private fun QuickCard(c: LiveChannel, focused: Boolean, now: Long, modifier: Modifier) {
    val (on, _) = LiveRepository.nowNext(c, now)
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.height(96.dp).clip(shape).background(Color(0xE6141C2A))
            .border(if (focused) 3.dp else 1.dp, if (focused) LiveLook.Ivory else Color.White.copy(alpha = 0.08f), shape)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.fillMaxHeight().width(92.dp).clip(RoundedCornerShape(9.dp))
                .background(Brush.radialGradient(listOf(com.nuvio.tv.thor.ui.redesign.Thor.colorFor(c.title), Color(0xFF151A29)))),
            contentAlignment = Alignment.Center,
        ) {
            if (c.logo != null) coil3.compose.AsyncImage(c.logo, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(10.dp))
            else Text(com.nuvio.tv.thor.ui.redesign.initialsOf(c.title), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${c.number}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(10.dp))
                Text(c.title, color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Text(on?.title ?: c.title, color = if (focused) LiveLook.Ivory else Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 21.sp)
        }
    }
}

/** A switch that didn't play: say so, and offer the channel that did. */
@Composable
private fun SwitchFailed() {
    val f by LiveZap.failed.collectAsState()
    Box(Modifier.fillMaxSize().padding(bottom = 48.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(f != null, enter = fadeIn(), exit = fadeOut()) {
            val (bad, back) = f ?: return@AnimatedVisibility
            Row(
                Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xF2101826)).padding(horizontal = 22.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${bad.title} isn't playing.", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(18.dp))
                Hint("OK", "Back to ${back.title}")
                Spacer(Modifier.width(24.dp))
                Hint("Back", "Stay here")
            }
        }
    }
}

/** The channel number being typed, big in the corner. */
@Composable
private fun TypedNumber() {
    val typed by LiveZap.typed.collectAsState()
    Box(Modifier.fillMaxSize().padding(top = 32.dp, end = 40.dp), contentAlignment = Alignment.TopEnd) {
        AnimatedVisibility(typed != null, enter = fadeIn(), exit = fadeOut()) {
            Text(typed.orEmpty(), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xD9101826)).padding(horizontal = 26.dp, vertical = 8.dp))
        }
    }
}
