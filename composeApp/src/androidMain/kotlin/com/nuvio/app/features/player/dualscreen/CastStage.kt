package com.nuvio.app.features.player.dualscreen

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.nuvio.app.core.lights.SmartLights
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.thor.MyChannels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

/** Pauses the TV after a while, or at the end of the episode. */
internal object CastSleep {
    enum class Mode(val label: String, val minutes: Int) {
        Off("Off", 0), M15("15 min", 15), M30("30 min", 30), M60("1 hour", 60), EndOfEpisode("End of episode", -1)
    }

    private val mutableMode = MutableStateFlow(Mode.Off)
    val mode: StateFlow<Mode> = mutableMode.asStateFlow()
    private var endsAt = 0L
    private var titleAtStart: String? = null
    private val main = Handler(Looper.getMainLooper())

    fun cycle() {
        val next = Mode.entries[(mutableMode.value.ordinal + 1) % Mode.entries.size]
        mutableMode.value = next
        endsAt = if (next.minutes > 0) SystemClock.elapsedRealtime() + next.minutes * 60_000L else 0L
        titleAtStart = DualScreenBridge.state.value?.let { it.title + "|" + it.episodeLabel }
        main.removeCallbacks(tick)
        if (next != Mode.Off) main.post(tick)
        NuvioToastController.show(if (next == Mode.Off) "Sleep timer off" else "Sleep timer: ${next.label}", 1_800L)
    }

    fun remaining(): String? {
        val mode = mutableMode.value
        return when {
            mode == Mode.Off -> null
            mode == Mode.EndOfEpisode -> "end of episode"
            else -> "${((endsAt - SystemClock.elapsedRealtime()) / 60_000L + 1).coerceAtLeast(1)} min"
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val mode = mutableMode.value
            if (mode == Mode.Off || !ThorCast.casting()) {
                mutableMode.value = Mode.Off
                return
            }
            val ui = ThorCast.ui.value
            val state = DualScreenBridge.state.value
            val episodeOver = mode == Mode.EndOfEpisode && (
                (ui.durationMs > 0 && ui.positionMs >= ui.durationMs - 20_000L) ||
                    (state != null && titleAtStart != null && state.title + "|" + state.episodeLabel != titleAtStart)
                )
            val timeUp = mode.minutes > 0 && SystemClock.elapsedRealtime() >= endsAt
            if (episodeOver || timeUp) {
                if (ThorCast.tvPlaying()) ThorCast.togglePlayback()
                mutableMode.value = Mode.Off
                NuvioToastController.show("Sleep timer paused the TV. Good night.", 4_000L)
                return
            }
            main.postDelayed(this, 1_000L)
        }
    }
}


// ====================================================================== theme

/** The look of the cast screens: from the title's own artwork, or a universal design. */
internal data class CastLook(
    val background: Color,
    val accent: Color,
    val onAccent: Color,
    val surface: Color,
    val text: Color = Color.White,
    val muted: Color = Color(0xFFB4BAC4),
    val themed: Boolean,
)

private val UniversalLook = CastLook(
    background = Color(0xFF0E1014),
    accent = Color(0xFFF5C451),
    onAccent = Color(0xFF2A1E00),
    surface = Color(0xFF1A1D24),
    themed = false,
)

private object ArtworkColors {
    private val cache = HashMap<String, Color?>()

    /** The artwork's most characterful colour (saturated and bright enough to act as an accent). */
    suspend fun accentOf(context: android.content.Context, url: String): Color? {
        synchronized(cache) { if (url in cache) return cache[url] }
        val color = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context).data(url).size(64, 36).allowHardware(false).build()
                val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return@runCatching null
                pick(result.image.toBitmap())
            }.getOrNull()
        }
        synchronized(cache) { cache[url] = color }
        return color
    }

    private fun pick(bitmap: Bitmap): Color? {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        // Hue buckets weighted by saturation and brightness; the strongest bucket wins.
        val weight = FloatArray(24)
        val sumR = FloatArray(24)
        val sumG = FloatArray(24)
        val sumB = FloatArray(24)
        val hsv = FloatArray(3)
        for (p in pixels) {
            android.graphics.Color.colorToHSV(p, hsv)
            if (hsv[1] < 0.25f || hsv[2] < 0.25f) continue
            val bucket = ((hsv[0] / 15f).toInt()).coerceIn(0, 23)
            val score = hsv[1] * hsv[2]
            weight[bucket] += score
            sumR[bucket] += android.graphics.Color.red(p) * score
            sumG[bucket] += android.graphics.Color.green(p) * score
            sumB[bucket] += android.graphics.Color.blue(p) * score
        }
        val best = weight.indices.maxByOrNull { weight[it] } ?: return null
        if (weight[best] < pixels.size * 0.02f) return null
        val c = android.graphics.Color.rgb(
            (sumR[best] / weight[best]).toInt(),
            (sumG[best] / weight[best]).toInt(),
            (sumB[best] / weight[best]).toInt(),
        )
        // Lift it so it reads on a dark screen.
        android.graphics.Color.colorToHSV(c, hsv)
        hsv[1] = hsv[1].coerceIn(0.45f, 0.85f)
        hsv[2] = hsv[2].coerceIn(0.85f, 1f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }
}

@Composable
private fun rememberCastLook(state: DualScreenPlayerState?): CastLook {
    val features by DualScreenSettings.features.collectAsState()
    val themed = DualScreenSettings.Feature.ThemeToContent in features
    val url = state?.let { it.backdropUrl ?: it.stillUrl ?: it.artworkUrl }
    val context = LocalContext.current
    val accent by produceState<Color?>(null, url, themed) {
        value = if (themed && url != null) ArtworkColors.accentOf(context, url) else null
    }
    val target = accent?.let { a ->
        val luminance = 0.299f * a.red + 0.587f * a.green + 0.114f * a.blue
        CastLook(
            background = Color(0xFF0B0C10),
            accent = a,
            onAccent = if (luminance > 0.6f) Color(0xFF15120A) else Color.White,
            surface = Color(0xFF181B22),
            themed = true,
        )
    } ?: UniversalLook
    val animatedAccent by animateColorAsState(target.accent, tween(700), label = "castAccent")
    return target.copy(accent = animatedAccent)
}

private fun clock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun wallClock(epochMs: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epochMs))

private fun endsAt(cast: CastUi, now: Long): String? {
    if (cast.durationMs <= 0) return null
    val remaining = ((cast.durationMs - cast.positionMs) / cast.rate.coerceAtLeast(0.25f)).toLong()
    return wallClock(now + remaining)
}

@Composable
private fun rememberNow(stepMs: Long = 1_000L): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(stepMs) { while (true) { now = System.currentTimeMillis(); delay(stepMs) } }
    return now
}

// ====================================================================== shared state

/** Which page the top screen shows while casting, and whether it's tucked away for browsing. */
internal object CastStageUi {
    enum class Tab(val label: String) { NowPlaying("Now playing"), XRay("X-Ray"), Episodes("Episodes"), UpNext("Up next") }

    val minimized = MutableStateFlow(false)
    val tab = MutableStateFlow(Tab.NowPlaying)

    /** Keep the TV playing and go to the app's Search, to find something else. */
    fun browse() {
        minimized.value = true
        DualScreenAppBridge.navigator?.openSection(DualScreenSection.Search)
    }
}

/** The channel watched before this one (Live TV), for "Last channel". */
internal object LastChannel {
    private var current: String? = null
    var previous: String? = null
        private set

    fun saw(key: String?) {
        if (key == null || key == current) return
        previous = current
        current = key
    }
}

// ====================================================================== top screen

/**
 * The top screen while casting: the TV has the picture, so the Thor shows what's on it — themed
 * from the title's own artwork (or a universal design) — with pages for X-Ray, episodes and Up
 * Next. All the controls live on the bottom screen.
 */
@Composable
internal fun CastStageHost() {
    val cast by ThorCast.ui.collectAsState()
    val playerState by DualScreenBridge.state.collectAsState()
    val features by DualScreenSettings.features.collectAsState()
    val minimized by CastStageUi.minimized.collectAsState()
    val pictureSync = DualScreenSettings.Feature.CastMirror in features
    val state = playerState ?: ThorCast.nowPlaying()
    val visible = cast.casting && state != null && DualScreenSettings.Feature.CastStage in features

    LaunchedEffect(playerState == null, cast.casting) {
        if (cast.casting) CastStageUi.minimized.value = playerState == null
    }
    LaunchedEffect(cast.casting) { if (!cast.casting) CastStageUi.minimized.value = false }
    LaunchedEffect(state?.liveChannelKey) { LastChannel.saw(state?.liveChannelKey) }

    DisposableEffect(visible && pictureSync && !minimized) {
        val on = visible && pictureSync && !minimized
        if (on) OnScreenCast.setWatching(true)
        onDispose { if (on) OnScreenCast.setWatching(false) }
    }
    androidx.activity.compose.BackHandler(enabled = visible && !minimized) {
        CastStageUi.minimized.value = true
        if (playerState != null) DualScreenBridge.actions?.exitPlayer()
    }

    // Battery saver.
    val dimSeconds by DualScreenSettings.dimDelaySeconds.collectAsState()
    val lastButton by DualScreenGamepad.lastButtonPress.collectAsState()
    var lastTouch by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    var asleep by remember { mutableStateOf(false) }
    LaunchedEffect(lastButton) { if (lastButton > 0) { asleep = false; lastTouch = SystemClock.uptimeMillis() } }
    LaunchedEffect(lastTouch, dimSeconds, visible, minimized, asleep) {
        if (visible && !minimized && !asleep && dimSeconds > 0) {
            delay(dimSeconds * 1_000L)
            asleep = true
        }
    }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(asleep && visible && !minimized) {
        val dark = asleep && visible && !minimized
        val window = (view.context as? android.app.Activity)?.window
        val before = window?.attributes?.screenBrightness ?: -1f
        if (dark && window != null) window.attributes = window.attributes.apply { screenBrightness = 0.02f }
        onDispose { if (dark && window != null) window.attributes = window.attributes.apply { screenBrightness = before } }
    }

    if (!visible || state == null) return
    val look = rememberCastLook(state)
    if (minimized) {
        MiniStage(cast, state, look)
        return
    }
    AnimatedVisibility(visible = true, enter = fadeIn(tween(350)), exit = fadeOut(tween(200))) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        lastTouch = SystemClock.uptimeMillis()
                    }
                }
            },
        ) {
            CastStage(cast, state, look, pictureSync)
            if (asleep) StageSleep(cast, state, onWake = { asleep = false; lastTouch = SystemClock.uptimeMillis() })
        }
    }
}

@Composable
private fun CastStage(cast: CastUi, state: DualScreenPlayerState, look: CastLook, pictureSync: Boolean) {
    val tab by CastStageUi.tab.collectAsState()
    val now = rememberNow()
    val tabs = CastStageUi.Tab.entries.filter { it != CastStageUi.Tab.Episodes || state.episodes.isNotEmpty() }
    val art = if (look.themed) state.backdropUrl ?: state.stillUrl ?: state.artworkUrl else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(look.background)
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        // The title's own artwork, full height on the right, fading into the page on the left.
        if (art != null) {
            AsyncImage(
                model = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
                modifier = Modifier.fillMaxHeight().fillMaxWidth(0.72f).align(Alignment.CenterEnd),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to look.background,
                        0.34f to look.background.copy(alpha = 0.92f),
                        0.62f to look.background.copy(alpha = 0.35f),
                        1f to Color.Transparent,
                    ),
                ),
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to look.background.copy(alpha = 0.9f))))
        }

        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 32.dp, vertical = 18.dp)) {
            // Pages, and where it's playing.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                tabs.forEach { t ->
                    val selected = t == tab
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(end = 22.dp).clip(RoundedCornerShape(8.dp)).clickable { CastStageUi.tab.value = t }.padding(vertical = 4.dp),
                    ) {
                        Text(t.label, color = if (selected) look.text else look.muted, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.width(22.dp).height(2.dp).background(if (selected) look.accent else Color.Transparent))
                    }
                }
                Text(
                    "Browse",
                    color = look.muted,
                    fontSize = 15.sp,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { CastStageUi.browse() }.padding(vertical = 4.dp),
                )
                Spacer(Modifier.weight(1f))
                StatusChip(cast, look)
                Spacer(Modifier.width(16.dp))
                Text(wallClock(now), color = look.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }

            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 14.dp)) {
                when (tab) {
                    CastStageUi.Tab.NowPlaying -> NowPlayingPage(state, look, Modifier.align(Alignment.BottomStart))
                    CastStageUi.Tab.XRay -> XRayPage(state, look, pictureSync)
                    CastStageUi.Tab.Episodes -> EpisodesPage(state, look)
                    CastStageUi.Tab.UpNext -> UpNextPage(look)
                }
            }

            // Progress.
            val fraction = if (cast.durationMs > 0) (cast.positionMs.toFloat() / cast.durationMs).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.16f))) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(look.accent))
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(clock(cast.positionMs), color = look.text, fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                Text(
                    listOfNotNull(endsAt(cast, now)?.let { "Ends $it" }, if (cast.durationMs > 0) "-" + clock(cast.durationMs - cast.positionMs) else null).joinToString("  ·  "),
                    color = look.muted,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun StatusChip(cast: CastUi, look: CastLook) {
    val (label, dot) = when {
        cast.reconnecting -> "Reconnecting" to Color(0xFFFFB547)
        cast.buffering -> "Buffering" to Color(0xFFFFB547)
        cast.playing -> "Playing" to Color(0xFF5AD27C)
        else -> "Paused" to look.muted
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Icon(Icons.Rounded.Cast, contentDescription = null, tint = look.accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(cast.deviceName ?: "TV", color = look.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(6.dp))
        Text(label, color = look.muted, fontSize = 13.sp)
    }
}

@Composable
private fun NowPlayingPage(state: DualScreenPlayerState, look: CastLook, modifier: Modifier) {
    Column(modifier.fillMaxWidth(0.52f)) {
        val logo = state.logoUrl.takeIf { look.themed }
        if (logo != null) {
            AsyncImage(
                model = logo,
                contentDescription = state.title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                modifier = Modifier.heightIn(max = 96.dp).fillMaxWidth(0.85f),
            )
        } else {
            Text(state.title, color = look.text, fontSize = 34.sp, fontWeight = FontWeight.Bold, lineHeight = 38.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        state.episodeLabel?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = look.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (state.facts.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(state.facts.take(4).joinToString("  ·  "), color = look.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        state.overview?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = look.text.copy(alpha = 0.78f), fontSize = 14.sp, lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        val upNext = state.nextEpisodeLabel
        if (state.skipLabel != null || upNext != null) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                state.skipLabel?.let { label -> Pill(label, Icons.Rounded.FastForward, look, filled = true) { ThorCast.actionsFor(DualScreenBridge.actions)?.skip() } }
                upNext?.let { label -> Pill(label, Icons.Rounded.SkipNext, look) { ThorCast.actionsFor(DualScreenBridge.actions)?.playNextEpisode() } }
            }
        }
    }
}

@Composable
private fun XRayPage(state: DualScreenPlayerState, look: CastLook, pictureSync: Boolean) {
    val livePeople by OnScreenCast.people.collectAsState()
    val liveStatus by OnScreenCast.status.collectAsState()
    val people = if (pictureSync) livePeople else emptyList()
    Column(Modifier.fillMaxSize()) {
        Text(if (people.isNotEmpty()) "On screen now" else "Cast", color = look.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            when {
                !pictureSync -> "Who's on screen needs Picture Sync while casting, because the TV doesn't send its picture back. Turn it on from the remote's More menu."
                people.isEmpty() -> liveStatus.ifBlank { "Looking for faces…" }
                else -> "Matched from the picture on the Thor's synced copy."
            },
            color = look.muted,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(14.dp))
        val cards = if (people.isNotEmpty()) people.map { Triple(it.photo, it.name, it.role) } else state.cast.map { Triple(it.photoUrl, it.name, it.role) }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(cards) { (photo, name, role) ->
                Column(Modifier.width(124.dp)) {
                    AsyncImage(
                        model = photo,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.75f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(look.surface)
                            .then(if (people.isNotEmpty()) Modifier.border(2.dp, look.accent, RoundedCornerShape(14.dp)) else Modifier),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(name, color = look.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    role?.takeIf { it.isNotBlank() }?.let { Text(it, color = look.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
        if (cards.isEmpty()) Text("No cast details for this title.", color = look.muted, fontSize = 14.sp)
    }
}

@Composable
private fun EpisodesPage(state: DualScreenPlayerState, look: CastLook) {
    val seasons = state.episodes.map { it.season }.distinct().sorted()
    var season by remember(state.seasonNumber) { mutableStateOf(state.seasonNumber ?: seasons.firstOrNull() ?: 1) }
    var confirm by remember { mutableStateOf<DualScreenEpisode?>(null) }
    val list = state.episodes.filter { it.season == season }.sortedBy { it.episode }
    val listState = rememberLazyListState()
    LaunchedEffect(season, state.episodeNumber) {
        val index = list.indexOfFirst { it.season == state.seasonNumber && it.episode == state.episodeNumber }
        if (index > 0) listState.scrollToItem((index - 1).coerceAtLeast(0))
    }
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            seasons.forEach { s ->
                Pill(if (s == 0) "Specials" else "Season $s", null, look, filled = s == season) { season = s }
            }
        }
        Spacer(Modifier.height(14.dp))
        LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(list, key = { it.videoId }) { ep ->
                val current = ep.season == state.seasonNumber && ep.episode == state.episodeNumber
                Column(Modifier.width(220.dp).clip(RoundedCornerShape(14.dp)).clickable { if (!current) confirm = ep }) {
                    Box {
                        AsyncImage(
                            model = ep.thumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(look.surface)
                                .then(if (current) Modifier.border(2.dp, look.accent, RoundedCornerShape(14.dp)) else Modifier),
                        )
                        if (current) {
                            Text(
                                "Now",
                                color = look.onAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(8.dp).clip(RoundedCornerShape(50)).background(look.accent).padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("${ep.episode}. ${ep.title}", color = look.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ep.runtimeMin?.let { Text("$it min", color = look.muted, fontSize = 12.sp) }
                }
            }
        }
        confirm?.let { ep ->
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("S${ep.season} E${ep.episode} · ${ep.title}", color = look.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 360.dp))
                Pill("Play on TV now", Icons.Rounded.PlayArrow, look, filled = true) {
                    confirm = null
                    DualScreenBridge.actions?.playEpisode(ep.videoId)
                    NuvioToastController.show("Finding a source for S${ep.season} E${ep.episode}…", 2_500L)
                }
                Pill("Cancel", null, look) { confirm = null }
            }
        }
    }
}

@Composable
private fun UpNextPage(look: CastLook) {
    val data by MyChannels.data.collectAsState()
    val air by MyChannels.onAir.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        air?.let { onAir ->
            Text("On ${onAir.channelName}", color = look.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            onAir.upcoming.take(4).forEach { slot -> Text("· ${slot.label}", color = look.muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(14.dp))
        }
        Text("Up next", color = look.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (data.queue.isEmpty()) {
            Text(
                "Nothing queued. Tap Browse, find something, and choose Play next or Add to queue — the TV keeps playing meanwhile.",
                color = look.muted,
                fontSize = 14.sp,
            )
        }
        data.queue.forEachIndexed { index, item ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                AsyncImage(item.poster, null, contentScale = ContentScale.Crop, modifier = Modifier.size(width = 36.dp, height = 52.dp).clip(RoundedCornerShape(6.dp)).background(look.surface))
                Spacer(Modifier.width(12.dp))
                Text("${index + 1}. ${item.label}", color = look.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (index > 0) IconButtonSmall(Icons.Rounded.KeyboardArrowUp, look) { MyChannels.moveUp(item.key) }
                IconButtonSmall(Icons.Rounded.Close, look) { MyChannels.removeFromQueue(item.key) }
            }
        }
    }
}

/** Battery saver on the top screen: black (the OLED uses almost no power), a dim clock and what's on. */
@Composable
private fun StageSleep(cast: CastUi, state: DualScreenPlayerState, onWake: () -> Unit) {
    val now = rememberNow(15_000L)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures(onPress = { onWake() }) }
            .pointerInput(Unit) { detectDragGestures { change, _ -> change.consume(); onWake() } },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(wallClock(now), color = Color.White.copy(alpha = 0.32f), fontSize = 64.sp, fontWeight = FontWeight.Light)
            Text(
                listOfNotNull(state.title, state.episodeLabel).joinToString(" · ") + if (!cast.playing) " · paused" else "",
                color = Color.White.copy(alpha = 0.22f),
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The stage tucked away while browsing: what's on the TV, play / pause, and back to it. */
@Composable
private fun MiniStage(cast: CastUi, state: DualScreenPlayerState, look: CastLook) {
    Box(Modifier.fillMaxSize().systemBarsPadding().padding(14.dp), contentAlignment = Alignment.BottomEnd) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xF2101318))
                .border(1.dp, look.accent.copy(alpha = 0.7f), RoundedCornerShape(50))
                .clickable { CastStageUi.minimized.value = false }
                .padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        ) {
            AsyncImage(state.artworkUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(36.dp).clip(CircleShape).background(look.surface))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.width(180.dp)) {
                Text(if (cast.reconnecting) "Reconnecting…" else "On ${cast.deviceName ?: "TV"}", color = look.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(state.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                if (cast.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = "Play or pause",
                tint = look.onAccent,
                modifier = Modifier.size(36.dp).clip(CircleShape).background(look.accent).clickable { ThorCast.togglePlayback() }.padding(6.dp),
            )
        }
    }
}

@Composable
private fun Pill(label: String, icon: ImageVector?, look: CastLook, filled: Boolean = false, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) look.accent else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (filled) look.onAccent else look.text, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = if (filled) look.onAccent else look.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun IconButtonSmall(icon: ImageVector, look: CastLook, onClick: () -> Unit) {
    Icon(icon, contentDescription = null, tint = look.muted, modifier = Modifier.clip(CircleShape).clickable(onClick = onClick).padding(8.dp).size(20.dp))
}

// ====================================================================== bottom screen

private enum class PadSheet { None, Tracks, Lights, More, StopConfirm }

/**
 * The bottom screen while casting: a remote. The main controls are always in the same place
 * (find them without looking): previous, −10 s, play / pause, +30 s, next, and the TV's volume
 * on the right edge. Under them a scrub strip, four shortcuts that suit what's on, and More.
 */
@Composable
internal fun CastRemotePad(state: DualScreenPlayerState) {
    val cast by ThorCast.ui.collectAsState()
    val look = rememberCastLook(state)
    val haptic = LocalHapticFeedback.current
    val actions = ThorCast.actionsFor(DualScreenBridge.actions)
    var sheet by remember { mutableStateOf(PadSheet.None) }
    val now = rememberNow()
    val tap: (() -> Unit) -> Unit = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); it() }

    val episodes = state.episodes.sortedWith(compareBy({ it.season }, { it.episode }))
    val currentIndex = episodes.indexOfFirst { it.season == state.seasonNumber && it.episode == state.episodeNumber }
    val previousEpisode = episodes.getOrNull(currentIndex - 1).takeIf { currentIndex > 0 }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(look.background)
            .background(Brush.verticalGradient(listOf(look.accent.copy(alpha = 0.10f), Color.Transparent)))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // Status.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (cast.reconnecting) Color(0xFFFFB547) else if (cast.playing) Color(0xFF5AD27C) else look.muted))
            Spacer(Modifier.width(8.dp))
            Text(
                (cast.deviceName ?: "TV") + " · " + when {
                    cast.reconnecting -> "reconnecting…"
                    cast.buffering -> "buffering"
                    cast.playing -> "playing"
                    else -> "paused"
                },
                color = look.muted,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            Text(wallClock(now), color = look.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            listOfNotNull(state.title, state.episodeLabel).joinToString(" · "),
            color = look.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )

        // Transport, with the volume strip on the right edge.
        Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                RoundKey(Icons.Rounded.SkipPrevious, 44.dp, look, enabled = previousEpisode != null || state.liveChannelKey != null) {
                    tap {
                        when {
                            state.liveChannelKey != null -> LastChannel.previous?.let { actions?.switchLiveChannel(it) }
                            previousEpisode != null -> DualScreenBridge.actions?.playEpisode(previousEpisode.videoId)
                        }
                    }
                }
                RoundKey(Icons.Rounded.Replay10, 56.dp, look) { tap { ThorCast.seekBy(-10_000L) } }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(92.dp).clip(CircleShape).background(look.accent).clickable { tap { ThorCast.togglePlayback() } },
                ) {
                    Icon(if (cast.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play or pause", tint = look.onAccent, modifier = Modifier.size(48.dp))
                }
                RoundKey(Icons.Rounded.Forward30, 56.dp, look) { tap { ThorCast.seekBy(30_000L) } }
                RoundKey(Icons.Rounded.SkipNext, 44.dp, look, enabled = state.nextEpisodeLabel != null) { tap { actions?.playNextEpisode() } }
            }
            Spacer(Modifier.width(10.dp))
            VolumeStrip(cast, look)
        }

        ScrubStrip(cast, look)
        Spacer(Modifier.height(10.dp))

        when (sheet) {
            PadSheet.Tracks -> SheetCard(look, "Audio and subtitles", onClose = { sheet = PadSheet.None }) { TrackChoices(cast, state, actions, look) }
            PadSheet.Lights -> SheetCard(look, "Lights", onClose = { sheet = PadSheet.None }) { LightChoices(look) }
            PadSheet.More -> SheetCard(look, "More", onClose = { sheet = PadSheet.None }) { MoreChoices(cast, look, onStop = { sheet = PadSheet.StopConfirm }) }
            PadSheet.StopConfirm -> SheetCard(look, "Stop playing on ${cast.deviceName ?: "the TV"}?", onClose = { sheet = PadSheet.None }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Continue on Thor", Icons.Rounded.PlayArrow, look, filled = true) { sheet = PadSheet.None; ThorCast.stopCasting(continueOnThor = true) }
                    Pill("Just stop", Icons.Rounded.Stop, look) { sheet = PadSheet.None; ThorCast.stopCasting(continueOnThor = false) }
                }
            }
            PadSheet.None -> {
                // Shortcuts that suit what's on.
                val shortcuts = shortcutsFor(state)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shortcuts.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { shortcut ->
                                ShortcutKey(shortcut.label(state), shortcut.icon, look, Modifier.weight(1f)) {
                                    tap {
                                        when (shortcut) {
                                            Shortcut.Episodes -> CastStageUi.tab.value = CastStageUi.Tab.Episodes
                                            Shortcut.Tracks -> sheet = PadSheet.Tracks
                                            Shortcut.Skip -> actions?.skip()
                                            Shortcut.Lights -> sheet = PadSheet.Lights
                                            Shortcut.XRay -> CastStageUi.tab.value = CastStageUi.Tab.XRay
                                            Shortcut.LastChannel -> LastChannel.previous?.let { actions?.switchLiveChannel(it) }
                                            Shortcut.Guide -> { CastStageUi.minimized.value = true; DualScreenAppBridge.navigator?.openSection(DualScreenSection.LiveTv) }
                                            Shortcut.Speed -> ThorCast.setRate(listOf(0.75f, 1f, 1.25f, 1.5f).let { r -> r[(r.indexOf(cast.rate).coerceAtLeast(0) + 1) % r.size] })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShortcutKey("Browse", Icons.Rounded.Search, look, Modifier.weight(1f)) { tap { CastStageUi.browse() } }
                        ShortcutKey("More", Icons.Rounded.MoreHoriz, look, Modifier.weight(1f)) { tap { sheet = PadSheet.More } }
                    }
                }
            }
        }
    }
}

private enum class Shortcut(val icon: ImageVector) {
    Episodes(Icons.Rounded.VideoLibrary),
    Tracks(Icons.Rounded.ClosedCaption),
    Skip(Icons.Rounded.FastForward),
    Lights(Icons.Rounded.Lightbulb),
    XRay(Icons.Rounded.People),
    LastChannel(Icons.Rounded.SkipPrevious),
    Guide(Icons.Rounded.LiveTv),
    Speed(Icons.Rounded.Speed),
    ;

    fun label(state: DualScreenPlayerState): String = when (this) {
        Episodes -> "Episodes"
        Tracks -> "Audio and subtitles"
        Skip -> state.skipLabel ?: "Skip intro"
        Lights -> "Lights"
        XRay -> "X-Ray"
        LastChannel -> "Last channel"
        Guide -> "Guide"
        Speed -> "Speed"
    }
}

/** Anime: episodes, subtitles, skip intro. Live TV: guide and last channel. Movies: audio, X-Ray, lights. */
private fun shortcutsFor(state: DualScreenPlayerState): List<Shortcut> = when (state.kind) {
    "anime" -> listOf(Shortcut.Episodes, Shortcut.Tracks, Shortcut.Skip, Shortcut.Lights)
    "series" -> listOf(Shortcut.Episodes, Shortcut.Tracks, Shortcut.Skip, Shortcut.XRay)
    "live" -> listOf(Shortcut.Guide, Shortcut.LastChannel, Shortcut.Tracks, Shortcut.Lights)
    else -> listOf(Shortcut.Tracks, Shortcut.XRay, Shortcut.Lights, Shortcut.Speed)
}

@Composable
private fun RoundKey(icon: ImageVector, size: Dp, look: CastLook, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(look.surface.copy(alpha = if (enabled) 1f else 0.4f))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Icon(icon, contentDescription = null, tint = look.text.copy(alpha = if (enabled) 1f else 0.3f), modifier = Modifier.size(size * 0.48f))
    }
}

@Composable
private fun ShortcutKey(label: String, icon: ImageVector, look: CastLook, modifier: Modifier, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(look.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = look.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, color = look.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The TV's volume: drag up and down; tap the speaker to mute. */
@Composable
private fun VolumeStrip(cast: CastUi, look: CastLook) {
    val haptic = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf<Float?>(null) }
    val level = dragging ?: cast.volume.takeIf { it >= 0f } ?: 0.5f
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxHeight().padding(vertical = 6.dp)) {
        Text("${(level * 100).roundToInt()}", color = look.muted, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        BoxWithConstraints(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .weight(1f)
                .width(44.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(look.surface)
                .pointerInput(Unit) {
                    var lastStep = -1
                    var lastSend = 0L
                    detectVerticalDragGestures(
                        onDragStart = { dragging = (1f - it.y / size.height).coerceIn(0f, 1f) },
                        onVerticalDrag = { change, _ ->
                            val v = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                            dragging = v
                            val step = (v * 20).roundToInt()
                            if (step != lastStep) { lastStep = step; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            val t = SystemClock.elapsedRealtime()
                            if (t - lastSend > 90) { lastSend = t; ThorCast.setVolume(v) }
                        },
                        onDragEnd = { dragging?.let { ThorCast.setVolume(it) }; dragging = null },
                        onDragCancel = { dragging = null },
                    )
                },
        ) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(if (cast.muted) 0f else level).background(look.accent.copy(alpha = 0.85f)))
        }
        Spacer(Modifier.height(6.dp))
        Icon(
            if (cast.muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
            contentDescription = "Mute",
            tint = if (cast.muted) look.accent else look.text,
            modifier = Modifier.size(36.dp).clip(CircleShape).background(look.surface).clickable { ThorCast.toggleMute() }.padding(8.dp),
        )
    }
}

/** Slide along to scrub; the time shows while dragging, with a tick every 10 seconds. */
@Composable
private fun ScrubStrip(cast: CastUi, look: CastLook) {
    val haptic = LocalHapticFeedback.current
    var target by remember { mutableStateOf<Long?>(null) }
    val duration = cast.durationMs.coerceAtLeast(1L)
    val shown = target ?: cast.positionMs
    val fraction = (shown.toFloat() / duration).coerceIn(0f, 1f)
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(look.surface)
            .pointerInput(duration) {
                var start = 0L
                var acc = 0L
                var lastTick = 0L
                detectHorizontalDragGestures(
                    onDragStart = { start = ThorCast.currentTvPositionMs(); acc = start; lastTick = acc / 10_000L; target = acc },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        // The strip's width is 4 minutes; a quick flick goes further.
                        val speed = (abs(amount) / 10f).coerceIn(1f, 6f)
                        acc = (acc + (amount * 240_000f / size.width * speed).toLong()).coerceIn(0L, duration)
                        target = acc
                        val tick = acc / 10_000L
                        if (tick != lastTick) { lastTick = tick; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    },
                    onDragEnd = { target?.let { ThorCast.seekTo(it) }; target = null; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                    onDragCancel = { target = null },
                )
            },
    ) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(look.accent.copy(alpha = if (target != null) 0.45f else 0.25f)))
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(clock(shown), color = look.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(
                target?.let { t -> val d = t - cast.positionMs; (if (d >= 0) "+" else "−") + clock(abs(d)) } ?: "Slide to scrub",
                color = look.muted,
                fontSize = 13.sp,
            )
            Spacer(Modifier.weight(1f))
            Text(if (cast.durationMs > 0) clock(cast.durationMs) else "", color = look.muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun SheetCard(look: CastLook, title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(look.surface)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = look.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButtonSmall(Icons.Rounded.Close, look, onClose)
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun ToggleRow(label: String, detail: String?, on: Boolean, look: CastLook, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = look.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            detail?.let { Text(it, color = look.muted, fontSize = 12.sp) }
        }
        Box(
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
            modifier = Modifier.width(44.dp).height(26.dp).clip(RoundedCornerShape(50)).background(if (on) look.accent else Color.White.copy(alpha = 0.18f)).padding(3.dp),
        ) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
private fun TrackChoices(cast: CastUi, state: DualScreenPlayerState, actions: DualScreenPlayerActions?, look: CastLook) {
    val audio = cast.tracks.filter { it.type == "AUDIO" }
    val text = cast.tracks.filter { it.type == "TEXT" }
    if (audio.isEmpty() && text.isEmpty()) {
        Text(
            "The TV's player doesn't offer switchable tracks for this stream (only HLS / DASH streams list them). To change language, pick another source.",
            color = look.muted,
            fontSize = 13.sp,
        )
        if (state.hasSources) {
            Spacer(Modifier.height(8.dp))
            Pill("Other sources", Icons.Rounded.Cast, look) { actions?.openSources(); CastStageUi.minimized.value = true }
        }
        return
    }
    if (audio.isNotEmpty()) {
        Text("Audio", color = look.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
            audio.forEach { track -> Pill(track.name, null, look, filled = track.id in cast.activeTrackIds) { ThorCast.selectTrack("AUDIO", track.id) } }
        }
    }
    if (text.isNotEmpty()) {
        Text("Subtitles", color = look.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
            Pill("Off", null, look, filled = text.none { it.id in cast.activeTrackIds }) { ThorCast.selectTrack("TEXT", null) }
            text.forEach { track -> Pill(track.name, null, look, filled = track.id in cast.activeTrackIds) { ThorCast.selectTrack("TEXT", track.id) } }
        }
    }
}

@Composable
private fun LightChoices(look: CastLook) {
    val ambilight by Ambilight.enabled.collectAsState()
    val features by DualScreenSettings.features.collectAsState()
    val lights by SmartLights.state.collectAsState()
    val rings = DualScreenSettings.Feature.RingEffects in features
    val pictureSync = DualScreenSettings.Feature.CastMirror in features
    ToggleRow("Ambilight", "The Thor's glow and joystick rings follow the picture (needs Picture Sync while casting)", ambilight, look) {
        Ambilight.setEnabled(!ambilight)
    }
    ToggleRow("Ring effects", "Joystick ring animations", rings, look) {
        DualScreenFeatures.toggle(DualScreenSettings.Feature.RingEffects)
        if (rings && !ambilight) JoystickLights.restore()
    }
    ToggleRow(
        "Room lights",
        if (lights.lights.isEmpty()) "Set up WiZ and Smart Life lights" else if (lights.live) "Following the picture now" else "Lights around the TV follow the picture",
        lights.enabled,
        look,
    ) {
        if (lights.lights.isEmpty()) SmartLights.openScreen() else SmartLights.setEnabled(!lights.enabled)
    }
    ToggleRow("Picture Sync", "A hidden low-quality copy on the Thor powers Who's on screen, picture lights and 4D Rumble (uses data and battery)", pictureSync, look) {
        DualScreenFeatures.toggle(DualScreenSettings.Feature.CastMirror)
    }
    Spacer(Modifier.height(4.dp))
    Pill("All lights off", Icons.Rounded.Lightbulb, look) {
        if (ambilight) Ambilight.setEnabled(false)
        if (rings) DualScreenFeatures.toggle(DualScreenSettings.Feature.RingEffects)
        if (lights.enabled) SmartLights.setEnabled(false)
        JoystickLights.restore()
    }
}

@Composable
private fun MoreChoices(cast: CastUi, look: CastLook, onStop: () -> Unit) {
    val sleep by CastSleep.mode.collectAsState()
    val features by DualScreenSettings.features.collectAsState()
    val dim by DualScreenSettings.dimDelaySeconds.collectAsState()
    val themed = DualScreenSettings.Feature.ThemeToContent in features
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        Pill("Speed ${if (cast.rate % 1f == 0f) cast.rate.toInt().toString() else cast.rate.toString()}×", Icons.Rounded.Speed, look) {
            val rates = listOf(0.75f, 1f, 1.25f, 1.5f)
            ThorCast.setRate(rates[(rates.indexOf(cast.rate).coerceAtLeast(0) + 1) % rates.size])
        }
        Pill("Sleep: ${sleep.label}", Icons.Rounded.Bedtime, look, filled = sleep != CastSleep.Mode.Off) { CastSleep.cycle() }
        Pill("Battery saver: ${DualScreenSettings.dimLabel()}", null, look) { DualScreenSettings.cycleDimDelay() }
    }
    Spacer(Modifier.height(6.dp))
    ToggleRow("Theme to what's playing", "Colours and artwork from the title; off uses the universal design", themed, look) {
        DualScreenFeatures.toggle(DualScreenSettings.Feature.ThemeToContent)
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Show remote on top screen", Icons.Rounded.Visibility, look) { CastStageUi.minimized.value = false; CastStageUi.tab.value = CastStageUi.Tab.NowPlaying }
        Pill("Stop casting", Icons.Rounded.Stop, look, onClick = onStop)
    }
    @Suppress("UNUSED_VARIABLE") val unused = dim
}

/** Battery saver on the bottom screen: dark, with a dim reminder of what's on. Touch to wake. */
@Composable
internal fun BoxScope.CastPadAsleep(state: DualScreenPlayerState) {
    val cast by ThorCast.ui.collectAsState()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.align(Alignment.Center)) {
        Icon(if (cast.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White.copy(alpha = 0.18f), modifier = Modifier.size(56.dp))
        Text(state.title, color = Color.White.copy(alpha = 0.2f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Touch or press a button to wake · A plays / pauses", color = Color.White.copy(alpha = 0.14f), fontSize = 11.sp, textAlign = TextAlign.Center)
    }
}
