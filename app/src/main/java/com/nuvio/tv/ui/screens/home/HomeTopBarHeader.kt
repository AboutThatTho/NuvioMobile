@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.home

import androidx.compose.ui.graphics.Shape
import android.content.Context
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import com.nuvio.tv.mobile.MobileTouchDialog as Dialog
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.notification.LauncherNotificationListenerService
import com.nuvio.tv.livetv.home.LiveTvHomeDrawer
import com.nuvio.tv.ui.components.skinControlRing
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/** HDMI/CEC-style inputs only; tuner and app-provided inputs can't be switched to this way. */
internal fun loadPassthroughInputs(context: Context): List<TvInputInfo> = runCatching {
    val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
    manager?.tvInputList.orEmpty().filter { it.isPassthroughInput }
}.getOrDefault(emptyList())

private fun launchPassthroughInput(context: Context, inputId: String): Boolean = runCatching {
    val uri = TvContract.buildChannelUriForPassthroughInput(inputId)
    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)

/**
 * Up from a Home hero that covers the top bar. Grid's carousel takes the focus and spans the bar's
 * height, so a plain Up found the profile button and Right from there went back into the hero: the gear
 * could not be reached by remote (Dec 13). Modern's hero takes no focus, so Up already lands here.
 */
object HomeTopBarFocus {
    internal val requester = FocusRequester()
    internal var attached by mutableStateOf(false)
    /** Where Down from the bar goes when the layout's hero sits under it (set by [downFromHomeTopBar]). */
    internal var below by mutableStateOf<FocusRequester?>(null)

    /** Down from the bar: the Live TV row if it was left open, the full-screen hero, or [below]. */
    internal fun leaveDownward(): Boolean =
        LiveTvHomeDrawer.focusIfOpen() || HeroLanding.focusHero() || below?.tryRequestFocus() == true
}

/**
 * Grid's posters scroll up under the top bar, and the bar was drawn over them (Dec 13). While the page is
 * scrolled away from its top the bar fades out; it comes back at the top, or as soon as it has the focus.
 */
object HomeTopBarScroll {
    internal var contentScrolled by mutableStateOf(false)
}

/** Called by a Home layout whose content scrolls under the top bar. */
@Composable
fun ReportHomeContentScrolled(scrolled: Boolean) {
    androidx.compose.runtime.SideEffect { HomeTopBarScroll.contentScrolled = scrolled }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { HomeTopBarScroll.contentScrolled = false } }
}

/**
 * For a hero that the bar is drawn over (Classic, Grid): Down from the bar goes to it. Without this Down did nothing
 * there, because the hero starts above the bar's bottom edge, so it isn't "below" the bar (Dec 21 report).
 */
fun Modifier.downFromHomeTopBar(): Modifier = composed {
    val target = remember { FocusRequester() }
    androidx.compose.runtime.DisposableEffect(target) {
        HomeTopBarFocus.below = target
        onDispose { if (HomeTopBarFocus.below === target) HomeTopBarFocus.below = null }
    }
    focusRequester(target)
}

/** For the hero: Up goes into the top bar while it is on screen (none in the mobile view). */
fun Modifier.upToHomeTopBar(): Modifier = focusProperties {
    if (HomeTopBarFocus.attached) up = HomeTopBarFocus.requester
}

@Composable
fun HomeTopBarHeader(
    onNotificationsClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Nuvio One's Downloads button: shown first in the bar when set; [downloadsFocusRequester] is its focus target. */
    onDownloadsClick: (() -> Unit)? = null,
    downloadsFocusRequester: FocusRequester? = null
) {
    val context = LocalContext.current
    val notifications by LauncherNotificationListenerService.notifications.collectAsStateWithLifecycle()
    val notificationCount = notifications.size

    // Only real HDMI/CEC inputs get a button; boxes without any (e.g. a Shield) show none.
    val tvInputs = remember { loadPassthroughInputs(context) }
    val hasTvInputs = tvInputs.isNotEmpty()
    var showInputPicker by remember { mutableStateOf(false) }

    if (showInputPicker) {
        Dialog(onDismissRequest = { showInputPicker = false }) {
            Column(
                modifier = Modifier
                    .skinPanel(RoundedCornerShape(NuvioTheme.radii.xl))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.profile_tv_inputs_label),
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
                val firstFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
                tvInputs.forEachIndexed { index, input ->
                    Surface(
                        onClick = {
                            showInputPicker = false
                            if (!launchPassthroughInput(context, input.id)) {
                                Toast.makeText(context, R.string.profile_tv_inputs_unavailable, Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundCard,
                            focusedContainerColor = NuvioTheme.colors.FocusBackground
                        )
                    ) {
                        Text(
                            text = input.loadLabel(context)?.toString().orEmpty().ifBlank { input.id },
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }

    androidx.compose.runtime.DisposableEffect(Unit) {
        HomeTopBarFocus.attached = true
        onDispose { HomeTopBarFocus.attached = false }
    }
    var barFocused by remember { mutableStateOf(false) }
    val barAlpha by androidx.compose.animation.core.animateFloatAsState(
        if (HomeTopBarScroll.contentScrolled && !barFocused) 0f else 1f, label = "topBarAlpha"
    )
    Row(
        modifier = modifier
            .padding(end = com.nuvio.tv.mobile.mobileHomeRowPadding(48.dp), top = 28.dp) // Phone edge
            .graphicsLayer { alpha = barAlpha }
            .onFocusChanged { barFocused = it.hasFocus }
            .focusRequester(HomeTopBarFocus.requester)
            .onKeyEvent { event -> // after the buttons' own keys (Now Playing's Down switches cards)
                event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && HomeTopBarFocus.leaveDownward()
            }
            .focusGroup(), // entered from the hero: focus goes to the bar's first button
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Downloads Button
        if (onDownloadsClick != null) {
            Surface(
                onClick = onDownloadsClick,
                modifier = Modifier
                    .size(36.dp)
                    .then(if (downloadsFocusRequester != null) Modifier.focusRequester(downloadsFocusRequester) else Modifier),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = NuvioTheme.skin.overlayButton,
                    focusedContainerColor = NuvioTheme.colors.FocusBackground,
                    pressedContainerColor = NuvioTheme.colors.FocusBackground
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                border = ClickableSurfaceDefaults.border(
                    border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))),
                    focusedBorder = Border(skinControlRing(2.dp))
                )
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = stringResource(R.string.vod_downloads_title),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        val hidden = rememberHiddenClockSpots()
        val profileAsSettings = LauncherClockVisibility.Spot.PROFILE_AS_SETTINGS !in hidden
        val shown = rememberHomeTopBarOrder().filter { it.hiddenBy !in hidden && (it != HomeTopBarItem.PROFILE || !profileAsSettings) }
        // What ends the row: the clock, the weather, or the clock with the weather after it (ClockWithWeather below).
        val ending = when {
            shown.takeLast(2) == listOf(HomeTopBarItem.CLOCK, HomeTopBarItem.WEATHER) -> shown.takeLast(2)
            shown.last() == HomeTopBarItem.CLOCK || shown.last() == HomeTopBarItem.WEATHER -> shown.takeLast(1)
            else -> emptyList()
        }
        // The ones showing nothing now (nothing playing, no VPN): the gap is measured to the piece before them.
        val empty = remember { androidx.compose.runtime.mutableStateMapOf<HomeTopBarItem, Boolean>() }
        shown.dropLast(ending.size).forEachIndexed { i, item ->
            androidx.compose.runtime.key(item) {
                val before = shown.take(i).lastOrNull { empty[it] != true }
                Box(Modifier.gapBeforeUnlessEmpty(barGap(before, item)).onSizeChanged { empty[item] = it.width == 0 }) {
                    when (item) {
                        // What Spotify (or any other app) is playing, and your teams' score (HomeSportsCard).
                        HomeTopBarItem.NOW_PLAYING -> HomeTopBarPlayingSlot()
                        HomeTopBarItem.VPN -> HomeVpnChip()
                        HomeTopBarItem.TV_INPUTS -> { // TV Inputs Button
                            if (hasTvInputs) {
                                Surface(
                                    onClick = {
                                        if (tvInputs.size == 1) {
                                            if (!launchPassthroughInput(context, tvInputs[0].id)) {
                                                Toast.makeText(context, R.string.profile_tv_inputs_unavailable, Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            showInputPicker = true
                                        }
                                    },
                                    modifier = Modifier.size(36.dp),
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = NuvioTheme.skin.overlayButton,
                                        focusedContainerColor = NuvioTheme.colors.FocusBackground,
                                        pressedContainerColor = NuvioTheme.colors.FocusBackground
                                    ),
                                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                                    border = ClickableSurfaceDefaults.border(
                                        border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))),
                                        focusedBorder = Border(skinControlRing(2.dp))
                                    )
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Tv,
                                            contentDescription = stringResource(R.string.profile_tv_inputs_label),
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        HomeTopBarItem.NOTIFICATIONS -> { // Notifications Button (switched off, the notifications live in the gear panel: Settings > Launcher)
                            Surface(
                                onClick = onNotificationsClick,
                                modifier = Modifier
                                    .height(36.dp)
                                    .wrapContentWidth(),
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = NuvioTheme.skin.overlayButton,
                                    focusedContainerColor = NuvioTheme.colors.FocusBackground,
                                        pressedContainerColor = NuvioTheme.colors.FocusBackground
                                ),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                                border = ClickableSurfaceDefaults.border(
                                    border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))),
                                    focusedBorder = Border(skinControlRing(2.dp))
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .wrapContentWidth()
                                        .fillMaxHeight()
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Notifications,
                                        contentDescription = stringResource(R.string.top_bar_notifications),
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    if (notificationCount > 0) {
                                        Box(
                                            modifier = Modifier
                                                .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                                                .clip(CircleShape)
                                                .background(NuvioTheme.colors.Secondary)
                                                .padding(horizontal = 5.dp, vertical = 1.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (notificationCount > 99) "99+" else notificationCount.toString(),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    lineHeight = 11.sp
                                                ),
                                                color = NuvioTheme.colors.OnSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        // The profile, apart from the settings button: goes to the profile picker.
                        HomeTopBarItem.PROFILE -> LocalHomeProfile.current?.let { profile ->
                            BarRoundButton(profile.name, CircleShape, profile.onSwitch) {
                                ProfileAvatarCircle(profile.name, profile.colorHex, size = 36.dp, avatarImageUrl = profile.avatarImageUrl, imageCrossfade = false)
                            }
                        }
                        HomeTopBarItem.SETTINGS -> { // Settings Button: the profile's picture, or a gear with only one profile or the two apart. Opens the gear panel.
                            val profile = LocalHomeProfile.current.takeIf { profileAsSettings }
                            val settingsLabel = stringResource(R.string.top_bar_settings)
                            val settingsShape = if (profile != null) CircleShape else RoundedCornerShape(10.dp)
                            BarRoundButton(settingsLabel, settingsShape, onSettingsClick) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (profile != null) {
                                        ProfileAvatarCircle(
                                            name = profile.name,
                                            colorHex = profile.colorHex,
                                            size = 36.dp,
                                            avatarImageUrl = profile.avatarImageUrl,
                                            imageCrossfade = false
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Settings,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    // With the bell hidden the notifications live in the gear panel: a dot says some are waiting there.
                                    if (notificationCount > 0 && LauncherClockVisibility.Spot.NOTIFICATIONS_BUTTON in hidden) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(NuvioTheme.spacing.xs)
                                                .size(NuvioTheme.spacing.sm)
                                                .clip(CircleShape)
                                                .background(NuvioTheme.colors.Secondary)
                                        )
                                    }
                                }
                            }
                        }
                        HomeTopBarItem.CLOCK -> HomeTopBarClock()
                        HomeTopBarItem.WEATHER -> HomeTopBarWeather()
                    }
                }
            }
        }

        // The time keeps its place as the row's last item; the weather hangs off its right into the bar's end padding
        // (up to WEATHER_OVERHANG), so it doesn't push the row left. Only a reading wider than that moves the row,
        // and only by the extra. Both sit a little tighter to what's before them (drawn shifted, so nothing else
        // moves), which also keeps the weather further from the screen's edge.
        if (ending.isNotEmpty()) ClockWithWeather(
            showClock = HomeTopBarItem.CLOCK in ending,
            showWeather = HomeTopBarItem.WEATHER in ending,
            modifier = Modifier.padding(start = BAR_GAP).offset(x = TEXT_GAP - BAR_GAP)
        )
        // Ambient Mode shows the weather this bar fetches, so it keeps fetching for it when Home's own is off.
        if (HomeTopBarItem.WEATHER in shown || LauncherClockVisibility.Spot.AMBIENT_WEATHER !in hidden) HomeWeatherRefresher()
    }
}

/** The settings button and the profile's own. */
@Composable
private fun BarRoundButton(label: String, shape: Shape, onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(36.dp).semantics { contentDescription = label },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NuvioTheme.skin.overlayButton,
            focusedContainerColor = NuvioTheme.colors.FocusBackground,
            pressedContainerColor = NuvioTheme.colors.FocusBackground
        ),
        // Grows a little too: a ring alone was easy to miss around a colourful picture.
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)), shape = shape),
            focusedBorder = Border(skinControlRing(3.dp, filled = true), shape = shape)
        )
    ) { content() }
}

internal val BAR_GAP = 14.dp
/** Beside the clock or the weather, which have no button around them: the same on either side of a button. */
private val TEXT_GAP = 8.dp

/** The gap between two neighbours in the bar. */
internal fun barGap(before: HomeTopBarItem?, item: HomeTopBarItem) = if (before?.isText == true || item.isText) TEXT_GAP else BAR_GAP

/** The gap before an item in the bar; none for one that shows nothing now, so it leaves no hole wherever it is in the order. */
private fun Modifier.gapBeforeUnlessEmpty(gap: androidx.compose.ui.unit.Dp): Modifier = layout { measurable, constraints ->
    val item = measurable.measure(constraints)
    val before = if (item.width == 0) 0 else gap.roundToPx()
    layout(item.width + before, item.height) { item.placeRelative(before, 0) }
}

/** How far the weather may reach into the bar's 48 dp end padding, keeping 8 dp from the screen's edge. */
private val WEATHER_OVERHANG = 40.dp

@Composable
private fun ClockWithWeather(showClock: Boolean, showWeather: Boolean, modifier: Modifier = Modifier) {
    androidx.compose.ui.layout.Layout(
        modifier = modifier,
        content = {
            if (showClock) HomeTopBarClock()
            if (showWeather) HomeTopBarWeather()
        }
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        // The weather draws nothing until it has a reading, so it may be missing from the list.
        val clock = if (showClock) measurables.getOrNull(0)?.measure(loose) else null
        val weather = measurables.getOrNull(if (showClock) 1 else 0)?.measure(loose)
        val gap = if (clock != null) TEXT_GAP.roundToPx() else 0
        val reach = if (weather == null || weather.width == 0) 0 else gap + weather.width
        val extra = (reach - WEATHER_OVERHANG.roundToPx()).coerceAtLeast(0)
        val clockWidth = clock?.width ?: 0
        val height = maxOf(clock?.height ?: 0, weather?.height ?: 0)
        layout(clockWidth + extra, height) {
            clock?.place(0, (height - clock.height) / 2)
            weather?.place(clockWidth + gap, (height - weather.height) / 2)
        }
    }
}

/** The time, to the right of Settings. Follows the TV's 12/24-hour setting and updates on the minute. */
/** The screensaver's clock, top right and kept small (Google TV's style): the time, then the date and weather on one line. */
@Composable
internal fun ScreensaverClock(modifier: Modifier = Modifier) {
    val hidden = rememberHiddenClockSpots()
    val showClock = LauncherClockVisibility.Spot.AMBIENT_CLOCK !in hidden
    val showWeather = LauncherClockVisibility.Spot.AMBIENT_WEATHER !in hidden
    if (!showClock && !showWeather) return
    val context = LocalContext.current
    val clockMode by LauncherClockFormat.mode.collectAsState()
    val time by produceState(initialValue = formatClock(context), clockMode) {
        while (true) {
            value = formatClock(context)
            val now = System.currentTimeMillis()
            kotlinx.coroutines.delay(60_000L - now % 60_000L)
        }
    }
    val date = remember(time) { java.text.SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(java.util.Date()) }
    val shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.5f), androidx.compose.ui.geometry.Offset(0f, 2f), 8f)
    val line = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, shadow = shadow)
    val dim = Color.White.copy(alpha = 0.8f)
    // The AM/PM is its own smaller text, centred on the digits (as a span on the light face it went missing). The date
    // and weather sit centred under the time, split by a faint line as in the gear panel.
    val marker = remember(time) {
        java.text.DateFormatSymbols.getInstance(Locale.getDefault()).amPmStrings.firstOrNull { it.isNotBlank() && time.contains(it) }
    }
    val digits = marker?.let { time.replace(it, "").trim() } ?: time
    val markerFirst = marker != null && time.trimStart().startsWith(marker)
    androidx.compose.foundation.layout.Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (showClock) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val amPm: @Composable () -> Unit = {
                if (marker != null) Text(marker, color = Color.White, maxLines = 1, style = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, shadow = shadow))
            }
            if (markerFirst) amPm()
            Text(
                digits, color = Color.White, maxLines = 1,
                style = androidx.compose.ui.text.TextStyle(fontFamily = ClockFamily, fontWeight = FontWeight.Light, fontSize = 44.sp, lineHeight = 44.sp, shadow = shadow)
            )
            if (!markerFirst) amPm()
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (showClock) Text(date, color = dim, style = line)
            (if (showWeather) HomeWeather.now.collectAsState().value else null)?.let { weather ->
                if (showClock) Box(Modifier.width(1.dp).height(14.dp).background(Color.White.copy(alpha = 0.35f)))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(weather.icon, contentDescription = null, tint = dim, modifier = Modifier.size(16.dp))
                    Text("${weather.degrees}°", color = dim, style = line)
                }
            }
        }
    }
}

@Composable
internal fun HomeTopBarClock() {
    val context = LocalContext.current
    val clockMode by LauncherClockFormat.mode.collectAsState()
    val time by produceState(initialValue = formatClock(context), clockMode) {
        while (true) {
            value = formatClock(context)
            val now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L + 50L)
        }
    }
    Text(
        text = withSmallAmPm(time),
        style = topBarTextStyle().copy(
            fontFamily = ClockFamily,
            fontWeight = FontWeight.Light,
            fontSize = 20.sp,
            lineHeight = 20.sp,
            letterSpacing = (-0.02).em
        ),
        color = Color.White,
        maxLines = 1
    )
}

/** Inter's variable font at a light weight for the clock (the app's InterFamily stops at Normal). */
private val ClockFamily = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(R.font.inter_variable, FontWeight.Light)
)

/**
 * The AM/PM marker at half size, and raised so it sits centred on the digits rather than on their baseline. Works
 * wherever the locale puts it (before or after the time) and does nothing on a 24-hour clock.
 */
private fun withSmallAmPm(time: String): androidx.compose.ui.text.AnnotatedString {
    val markers = java.text.DateFormatSymbols.getInstance(Locale.getDefault()).amPmStrings
    val marker = markers.firstOrNull { it.isNotBlank() && time.contains(it) }
        ?: return androidx.compose.ui.text.AnnotatedString(time)
    val start = time.indexOf(marker)
    return androidx.compose.ui.text.buildAnnotatedString {
        append(time)
        addStyle(
            androidx.compose.ui.text.SpanStyle(
                fontSize = 0.5.em,
                letterSpacing = 0.02.em,
                // Android scales this by the clock's full-size ascent (Inter ~0.97 em), not the half-size marker's:
                // 0.19 raises it ~0.18 em, which centres its capitals (0.36 em at half size) on the digits (0.73 em).
                baselineShift = androidx.compose.ui.text.style.BaselineShift(0.19f)
            ),
            start,
            start + marker.length
        )
    }
}

/**
 * The clock and weather's text: Inter at a light weight (already in the app, like beacon's Manrope), with a soft dark
 * shadow so it reads on bright artwork without a box behind it.
 */
@Composable
internal fun topBarTextStyle() = MaterialTheme.typography.titleMedium.copy(
    fontFamily = com.nuvio.tv.ui.theme.InterFamily,
    fontWeight = FontWeight.Normal,
    // Dark and tight enough to read on white artwork.
    shadow = androidx.compose.ui.graphics.Shadow(
        color = Color.Black.copy(alpha = 0.9f),
        offset = androidx.compose.ui.geometry.Offset(0f, 2f),
        blurRadius = 6f
    )
)

/** 12 or 24-hour for the launcher's clocks (Home, the gear panel, the screensaver): the TV's setting unless changed. */
internal object LauncherClockFormat {
    enum class Mode { AUTO, H12, H24 }
    private const val PREFS = "launcher_clock"
    private val _mode = kotlinx.coroutines.flow.MutableStateFlow<Mode?>(null)
    val mode: kotlinx.coroutines.flow.StateFlow<Mode?> = _mode

    fun get(context: Context): Mode = _mode.value ?: runCatching {
        Mode.valueOf(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("mode", null) ?: "AUTO")
    }.getOrDefault(Mode.AUTO).also { _mode.value = it }

    fun set(context: Context, mode: Mode) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("mode", mode.name).apply()
        _mode.value = mode
    }

    /** Settings Sync wrote this from another TV: read it again. */
    fun reload(context: Context) { _mode.value = null; get(context) }

    fun is24(context: Context): Boolean = when (get(context)) {
        Mode.AUTO -> DateFormat.is24HourFormat(context)
        Mode.H12 -> false
        Mode.H24 -> true
    }
}

private fun formatClock(context: Context): String {
    val pattern = DateFormat.getBestDateTimePattern(
        Locale.getDefault(),
        if (LauncherClockFormat.is24(context)) "Hm" else "hmm"
    )
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
}
