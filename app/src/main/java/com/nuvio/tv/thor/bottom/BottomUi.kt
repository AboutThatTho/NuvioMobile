package com.nuvio.tv.thor.bottom

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.party.PartyChatMessage
import com.nuvio.tv.core.party.PartyChat
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.livetv.mui.Mui
import com.nuvio.tv.livetv.mui.MuiTheme
import com.nuvio.tv.thor.ThorHub
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.DateFormat
import java.util.Date

/** What the second screen shows and asks for, shared with the top screen's app. */
object BottomState {
    /** The second screen is up. */
    val active = MutableStateFlow(false)
    /** A page the second screen asked the app to open (a route); [BottomNav] opens it. */
    val open = MutableSharedFlow<String>(extraBufferCapacity = 4)
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface BottomDeps {
    fun partyRepository(): PartyRepository
}

/** The app's navigation, following the second screen's shortcuts. NuvioNavHost calls it (one line). */
@Composable
fun BottomNav(nav: NavHostController) {
    LaunchedEffect(nav) {
        BottomState.open.collect { route ->
            runCatching {
                nav.navigate(route) {
                    launchSingleTop = true
                    popUpTo(Screen.Home.route) { inclusive = route == Screen.Home.route }
                }
            }
        }
    }
}

private enum class PlayerTab(val label: String) { Remote("Remote"), Picture("Picture & Sound"), Party("Watch Party") }

/**
 * The second screen's pages: the remote while something plays (with picture and sound, and the watch party's chat
 * when there is one), and a touch pad with shortcuts otherwise. Drawn in Nuvio Launcher's theme.
 */
@Composable
internal fun BottomUi(activity: ComponentActivity) {
    NuvioTheme {
        MuiTheme {
            Box(Modifier.fillMaxSize().background(Mui.Bg)) {
                val player by ThorHub.player.collectAsState()
                val repo = remember { runCatching { EntryPointAccessors.fromApplication(activity.applicationContext, BottomDeps::class.java).partyRepository() }.getOrNull() }
                val live by ThorHub.live.collectAsState()
                val tuned = live?.playbackState?.collectAsState()?.value?.channelKey != null
                val current = player
                val liveVm = live
                when {
                    current != null -> PlayerPages(activity, current, repo)
                    liveVm != null && tuned -> LivePage(activity, liveVm)
                    else -> PadPage(activity, repo)
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ while playing

@Composable
private fun PlayerPages(activity: ComponentActivity, vm: PlayerViewModel, repo: PartyRepository?) {
    val partyState = repo?.state?.collectAsState()
    val inParty = partyState?.value?.party != null
    var tab by remember { mutableStateOf(PlayerTab.Remote) }
    LaunchedEffect(inParty) { if (!inParty && tab == PlayerTab.Party) tab = PlayerTab.Remote }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PlayerTab.entries.filter { it != PlayerTab.Party || inParty }.forEach { t ->
                Pill(t.label, selected = t == tab) { tab = t }
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                PlayerTab.Remote -> RemotePage(activity, vm)
                PlayerTab.Picture -> PicturePage(activity, vm)
                PlayerTab.Party -> if (repo != null) PartyPage(activity, repo, vm)
            }
        }
    }
}

@Composable
private fun RemotePage(activity: ComponentActivity, vm: PlayerViewModel) {
    val ui by vm.uiState.collectAsState()
    val time by vm.controller.playbackTimeline.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (ui.logo != null) {
                AsyncImage(ui.logo, contentDescription = ui.title, contentScale = ContentScale.Fit, alignment = Alignment.CenterStart,
                    modifier = Modifier.height(44.dp).width(220.dp))
            } else {
                Label(ui.contentName ?: ui.title, 22.sp, FontWeight.Bold)
            }
        }
        val episode = listOfNotNull(
            ui.currentSeason?.let { s -> ui.currentEpisode?.let { e -> "S$s · E$e" } },
            ui.title.takeIf { ui.contentName != null && it.isNotBlank() },
        ).joinToString("   ")
        if (episode.isNotBlank()) Label(episode, 15.sp, color = Mui.Dim)
        Spacer(Modifier.height(18.dp))
        Scrubber(time.currentPosition, time.duration, enabled = !time.isLive) { vm.onEvent(PlayerEvent.OnSeekTo(it)) }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.Default.Replay10, 64.dp) { vm.onEvent(PlayerEvent.OnSeekBy(-10_000L)) }
            RoundButton(if (ui.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, 92.dp, primary = true) { vm.onEvent(PlayerEvent.OnPlayPause) }
            RoundButton(Icons.Default.Forward10, 64.dp) { vm.onEvent(PlayerEvent.OnSeekBy(10_000L)) }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ui.currentSeason != null) Pill("Episodes", icon = Icons.Default.ViewList, modifier = Modifier.weight(1f)) { vm.onEvent(PlayerEvent.OnShowEpisodesPanel) }
            Pill("Sources", icon = Icons.Default.VideoLibrary, modifier = Modifier.weight(1f)) { vm.onEvent(PlayerEvent.OnShowSourcesPanel) }
            if (ui.chapters.isNotEmpty()) Pill("Next chapter", icon = Icons.Default.SkipNext, modifier = Modifier.weight(1f)) { vm.onEvent(PlayerEvent.OnSkipChapter(true)) }
            Pill("Close", icon = Icons.AutoMirrored.Filled.ArrowBack, modifier = Modifier.weight(1f)) { press(activity, KeyEvent.KEYCODE_BACK) }
        }
    }
}

/** The position bar: drag or tap to move through the title; the time under it. */
@Composable
private fun Scrubber(position: Long, duration: Long, enabled: Boolean, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Column {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(36.dp)
                .pointerInput(enabled, duration) {
                    if (!enabled || duration <= 0) return@pointerInput
                    detectTapGestures { o -> onSeek((o.x / size.width * duration).toLong().coerceIn(0, duration)) }
                }
                .pointerInput(enabled, duration) {
                    if (!enabled || duration <= 0) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragging = (o.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { dragging?.let { onSeek((it * duration).toLong()) }; dragging = null },
                        onDragCancel = { dragging = null },
                    ) { change, _ -> dragging = (change.position.x / size.width).coerceIn(0f, 1f) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val w = maxWidth
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Mui.Line))
            Box(Modifier.width(w * fraction).height(6.dp).clip(CircleShape).background(Mui.accent))
            Box(Modifier.padding(start = (w * fraction - 9.dp).coerceAtLeast(0.dp)).size(18.dp).clip(CircleShape).background(Color.White))
        }
        Row(Modifier.fillMaxWidth()) {
            Label(clock(if (dragging != null) (dragging!! * duration).toLong() else position), 14.sp, color = Mui.Dim)
            Spacer(Modifier.weight(1f))
            Label(if (enabled && duration > 0) "-" + clock(duration - (if (dragging != null) (dragging!! * duration).toLong() else position)) else "LIVE", 14.sp, color = Mui.Dim)
        }
    }
}

@Composable
private fun PicturePage(activity: ComponentActivity, vm: PlayerViewModel) {
    val ui by vm.uiState.collectAsState()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item { BrightnessRow(activity) }
        item { VolumeRow() }
        item {
            val rings by com.nuvio.tv.thor.effects.Ambilight.rings.collectAsState()
            Section("Joystick lights", Icons.Default.Brightness6)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Follow the picture", selected = rings) { com.nuvio.tv.thor.effects.Ambilight.setRings(activity, true) }
                Pill("My own colour", selected = !rings) { com.nuvio.tv.thor.effects.Ambilight.setRings(activity, false) }
            }
        }
        item {
            val rumble by com.nuvio.tv.thor.effects.Rumble.strength.collectAsState()
            Section("4D Rumble", Icons.Default.Brightness6)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Off", "Light", "Normal", "Strong").forEachIndexed { index, name ->
                    Pill(name, selected = rumble == index) { com.nuvio.tv.thor.effects.Rumble.setStrength(index) }
                }
            }
        }
        item {
            Section("Subtitles", Icons.Default.ClosedCaption)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Pill("Off", selected = ui.selectedSubtitleTrackIndex < 0 && ui.selectedAddonSubtitle == null) { vm.onEvent(PlayerEvent.OnDisableSubtitles) } }
                items(ui.subtitleTracks, key = { "s${it.index}" }) { t ->
                    Pill(trackName(t.name, t.language), selected = t.index == ui.selectedSubtitleTrackIndex) { vm.onEvent(PlayerEvent.OnSelectSubtitleTrack(t.index)) }
                }
                item { Pill("More…") { vm.onEvent(PlayerEvent.OnShowSubtitleOverlay) } }
            }
        }
        if (ui.audioTracks.size > 1) item {
            Section("Audio", Icons.Default.VolumeUp)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ui.audioTracks, key = { "a${it.index}" }) { t ->
                    Pill(trackName(t.name, t.language), selected = t.index == ui.selectedAudioTrackIndex) { vm.onEvent(PlayerEvent.OnSelectAudioTrack(t.index)) }
                }
            }
        }
    }
}

private fun trackName(name: String, language: String?): String =
    name.ifBlank { language?.uppercase() ?: "Track" }.take(28)

/** The top screen's brightness for this app (Android's own setting is left alone). */
@Composable
internal fun BrightnessRow(activity: ComponentActivity) {
    var level by remember {
        mutableFloatStateOf(activity.window.attributes.screenBrightness.takeIf { it >= 0f } ?: ThorBrightness.saved(activity) ?: 0.6f)
    }
    Section("Brightness", Icons.Default.Brightness6)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Slider(level) { v ->
                level = v.coerceIn(0.02f, 1f)
                ThorBrightness.set(activity, level)
            }
        }
        Spacer(Modifier.width(10.dp))
        Pill("Auto") { ThorBrightness.set(activity, null); level = 0.6f }
    }
}

/** Media volume, the one the Thor's own buttons change. */
@Composable
private fun VolumeRow() {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var level by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); level = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max } }
    Section("Volume", Icons.Default.VolumeUp)
    Slider(level) { v ->
        level = v
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).toInt().coerceIn(0, max), 0)
    }
}

/** The top screen's brightness, kept for the next time the app opens. */
internal object ThorBrightness {
    private const val PREFS = "nuvio_thor_bottom"
    fun saved(context: Context): Float? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat("brightness", -1f).takeIf { it >= 0f }
    fun set(activity: ComponentActivity, level: Float?) {
        val attrs = activity.window.attributes
        attrs.screenBrightness = level ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        activity.window.attributes = attrs
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat("brightness", level ?: -1f).apply()
    }
    /** At start: the level chosen last time, if one was. */
    fun restore(activity: ComponentActivity) { saved(activity)?.let { set(activity, it) } }
}

// ------------------------------------------------------------------------------------------------ the watch party

@Composable
private fun PartyPage(activity: ComponentActivity, repo: PartyRepository, vm: PlayerViewModel) {
    var theater by remember { mutableStateOf(true) }
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Theater", selected = theater) { theater = true }
            Pill("Chat", selected = !theater) { theater = false }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (theater) com.nuvio.tv.thor.theater.TheaterPage(activity, repo, vm) else ChatPage(repo)
        }
    }
}

@Composable
private fun ChatPage(repo: PartyRepository) {
    val state by repo.state.collectAsState()
    val party = state.party ?: return
    val messages by repo.chat.messages.collectAsState()
    var text by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) list.animateScrollToItem(messages.size - 1) }
    Column(Modifier.fillMaxSize()) {
        Label(party.members.joinToString("  ·  ") { it.displayName }, 14.sp, color = Mui.Dim)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (messages.isEmpty()) item { Label("No messages yet. Say hi, or send a reaction.", 15.sp, color = Mui.Dim) }
            items(messages, key = { it.key }) { m -> ChatLine(m) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PartyChat.REACTIONS.forEach { emoji ->
                Box(Modifier.size(46.dp).clip(CircleShape).background(Mui.Card).clickable { repo.react(emoji) }, contentAlignment = Alignment.Center) {
                    Text(emoji, fontSize = 22.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(Mui.Card).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Label("Message", 16.sp, color = Mui.Dim)
                BasicTextField(
                    text, { text = it.take(300) }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { repo.chat.send(text.trim()); text = "" } }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(8.dp))
            RoundButton(Icons.AutoMirrored.Filled.Send, 48.dp, primary = true) { if (text.isNotBlank()) { repo.chat.send(text.trim()); text = "" } }
        }
    }
}

@Composable
private fun ChatLine(m: PartyChatMessage) {
    Row {
        Label((m.guest ?: m.name) + "  ", 15.sp, FontWeight.Bold, color = if (m.mine) Mui.accent else Color.White)
        Label(m.body, 15.sp, color = Color.White.copy(alpha = 0.9f), lines = 4)
    }
}

// ------------------------------------------------------------------------------------------------ nothing playing

/** A touch pad for the top screen, and shortcuts to the main pages. */
@Composable
private fun PadPage(activity: ComponentActivity, repo: PartyRepository?) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(now)), 30.sp, FontWeight.Bold)
            Spacer(Modifier.width(12.dp))
            Label(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(now)), 15.sp, color = Mui.Dim)
            Spacer(Modifier.weight(1f))
            val party = repo?.state?.collectAsState()?.value?.party
            if (party != null) Label("Watch Party · ${party.members.size}", 14.sp, FontWeight.SemiBold, color = Mui.accent)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // The arrows and OK, as on a remote.
            Box(Modifier.fillMaxHeight().aspectRatio(1f), contentAlignment = Alignment.Center) { DPad(activity) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Back", icon = Icons.AutoMirrored.Filled.ArrowBack, modifier = Modifier.fillMaxWidth()) { press(activity, KeyEvent.KEYCODE_BACK) }
                Pill("Menu", icon = Icons.Default.Menu, modifier = Modifier.fillMaxWidth()) { press(activity, KeyEvent.KEYCODE_MENU) }
                Pill("Play / Pause", icon = Icons.Default.PlayArrow, modifier = Modifier.fillMaxWidth()) { press(activity, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Home", icon = Icons.Default.Home, modifier = Modifier.weight(1f)) { BottomState.open.tryEmit(Screen.Home.route) }
            Pill("Search", icon = Icons.Default.Search, modifier = Modifier.weight(1f)) { BottomState.open.tryEmit(Screen.Search.route) }
            Pill("Live TV", icon = Icons.Default.LiveTv, modifier = Modifier.weight(1f)) { BottomState.open.tryEmit(Screen.LiveTv.route) }
            Pill("Daily Dose", icon = Icons.Default.Today, modifier = Modifier.weight(1f)) { BottomState.open.tryEmit(com.nuvio.tv.thor.ThorRoutes.DOSE) }
        }
    }
}

@Composable
private fun DPad(activity: ComponentActivity) {
    BoxWithConstraints(Modifier.fillMaxSize().clip(CircleShape).background(Mui.Card).border(1.dp, Mui.Line, CircleShape)) {
        val s = maxWidth
        val key = s * 0.3f
        Box(Modifier.align(Alignment.TopCenter).padding(top = s * 0.04f)) { PadKey(Icons.Default.KeyboardArrowUp, key) { press(activity, KeyEvent.KEYCODE_DPAD_UP) } }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = s * 0.04f)) { PadKey(Icons.Default.KeyboardArrowDown, key) { press(activity, KeyEvent.KEYCODE_DPAD_DOWN) } }
        Box(Modifier.align(Alignment.CenterStart).padding(start = s * 0.04f)) { PadKey(Icons.Default.KeyboardArrowLeft, key) { press(activity, KeyEvent.KEYCODE_DPAD_LEFT) } }
        Box(Modifier.align(Alignment.CenterEnd).padding(end = s * 0.04f)) { PadKey(Icons.Default.KeyboardArrowRight, key) { press(activity, KeyEvent.KEYCODE_DPAD_RIGHT) } }
        Box(Modifier.align(Alignment.Center).size(s * 0.36f).clip(CircleShape).background(Mui.accent.copy(alpha = 0.9f))
            .clickable { press(activity, KeyEvent.KEYCODE_DPAD_CENTER) }, contentAlignment = Alignment.Center) {
            Label("OK", 18.sp, FontWeight.Bold, color = Color.Black)
        }
    }
}

@Composable
private fun PadKey(icon: ImageVector, size: Dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.6f))
    }
}

/** A key press for the top screen's app, as from the remote. */
private fun press(activity: ComponentActivity, code: Int) {
    val t = SystemClock.uptimeMillis()
    activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
    activity.dispatchKeyEvent(KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0))
}

// ------------------------------------------------------------------------------------------------ pieces

@Composable
internal fun Label(text: String, size: TextUnit, weight: FontWeight = FontWeight.Medium, color: Color = Color.White, lines: Int = 1) {
    Text(text, color = color, fontSize = size, fontWeight = weight, maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun Section(title: String, icon: ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
        Icon(icon, contentDescription = null, tint = Mui.Dim, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Label(title, 15.sp, FontWeight.SemiBold, color = Mui.Dim)
    }
}

@Composable
internal fun Pill(text: String, modifier: Modifier = Modifier, selected: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.height(48.dp).clip(RoundedCornerShape(24.dp))
            .background(if (selected) Mui.ButtonFocus else Mui.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        val fg = if (selected) Mui.OnButtonFocus else Color.White
        if (icon != null) { Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Label(text, 15.sp, FontWeight.SemiBold, color = fg)
    }
}

@Composable
internal fun RoundButton(icon: ImageVector, size: Dp, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (primary) Mui.ButtonFocus else Mui.Card)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = if (primary) Mui.OnButtonFocus else Color.White, modifier = Modifier.size(size * 0.5f)) }
}

@Composable
internal fun Slider(value: Float, onChange: (Float) -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(40.dp)
            .pointerInput(Unit) { detectTapGestures { o -> onChange((o.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> onChange((change.position.x / size.width).coerceIn(0f, 1f)) } },
        contentAlignment = Alignment.CenterStart,
    ) {
        val w = maxWidth
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Mui.Line))
        Box(Modifier.width(w * value.coerceIn(0f, 1f)).height(8.dp).clip(CircleShape).background(Mui.accent))
        Box(Modifier.padding(start = (w * value.coerceIn(0f, 1f) - 11.dp).coerceAtLeast(0.dp)).size(22.dp).clip(CircleShape).background(Color.White))
    }
}

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
