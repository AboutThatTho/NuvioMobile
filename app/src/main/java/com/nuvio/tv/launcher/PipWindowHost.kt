package com.nuvio.tv.launcher

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.cameras.CameraFullScreen
import com.nuvio.tv.cameras.CameraPicture
import com.nuvio.tv.cameras.CameraPlayer
import com.nuvio.tv.cameras.CameraView
import com.nuvio.tv.cameras.rememberCameraPlayer
import com.nuvio.tv.livetv.calendar.CalendarNav
import com.nuvio.tv.livetv.ui.KeepScreenAwake
import com.nuvio.tv.livetv.ui.LiveTvPipPicture
import com.nuvio.tv.livetv.ui.rememberLiveTvPip
import com.nuvio.tv.livetv.ui.spokenTap
import com.nuvio.tv.mobile.keyHintsShown
import com.nuvio.tv.mobile.mobilePipDrag
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.music.InAppMusic
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.NuTubeWindowPicture
import com.nuvio.tv.youtube.NuTubeBackground
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * The picture-in-picture window, drawn once over Nuvio's pages (NuvioNavHost): a nuTube video or a Live TV channel
 * left with the player's Picture-in-Picture button, or a camera (which also shows over a player). Holding Back puts the highlight on it: a ring, and its buttons
 * slide up (play/pause, expand, move, close). Moving shows an arrow at each edge, and the window slides across.
 */
@Composable
fun BoxScope.PipWindowHost() {
    val context = LocalContext.current
    val live = rememberLiveTvPip()
    val carried by NuTubeBackground.videoId.collectAsState()
    val route by NuTubeBackground.route.collectAsState()
    // Out of the way over a player: the video opening full screen again, say.
    val overPlayer = route?.startsWith("player") == true
    val videoId = carried?.takeIf { NuTubeBackground.inWindow && live == null && !overPlayer }
    val camera = rememberCameraPlayer(filmPlaying = overPlayer)
    val closeOther = {
        if (live != null) live.close() else if (videoId != null) {
            NuTubeBackground.stop()
            InAppMusic.stopAndClear(context)
        }
    }
    // One window: the one opened last has it.
    LaunchedEffect(live != null, videoId) { if (live != null || videoId != null) CameraView.close() }
    LaunchedEffect(camera != null) { if (camera != null) closeOther() }
    if (camera != null && CameraView.fullScreen) { CameraFullScreen(camera); return }
    if (live == null && videoId == null && camera == null) return

    // Before anything is drawn, so the window starts at its place instead of sliding there.
    remember { PipWindow.load(context) }
    val sound by InAppMusic.state.collectAsState()
    val cameraState = camera?.state?.collectAsState()?.value
    val playing = when {
        camera != null -> cameraState != CameraPlayer.State.PAUSED && cameraState != CameraPlayer.State.FAILED
        live != null -> !live.state.userPaused
        else -> sound.isPlaying || sound.isBuffering
    }
    val onControl by rememberUpdatedState<(PipControl) -> Unit> { control ->
        when (control) {
            PipControl.PLAY_PAUSE -> if (camera != null) { if (playing) camera.pause() else camera.start() } else if (live != null) live.togglePause() else InAppMusic.toggle()
            PipControl.EXPAND -> {
                PipWindow.leave()
                if (camera != null) CameraView.toFullScreen() else if (videoId != null) NuTubeBackground.requestReopen(videoId) else CalendarNav.openLiveTv()
            }
            PipControl.CLOSE -> if (camera != null) CameraView.close() else closeOther()
            PipControl.MOVE -> Unit
        }
    }
    DisposableEffect(Unit) {
        PipWindow.onControl = { onControl(it) }
        PipWindow.onShowing(true)
        onDispose {
            PipWindow.onShowing(false)
            PipWindow.onControl = {}
        }
    }
    // A Back meant for the window must not also go back a page (Android 16 sends that apart from the key). Added
    // last, so it comes before the page's own.
    if (PipWindow.focused) BackHandler { if (!keyHintsShown) PipWindow.leave() } // A swipe back isn't a key
    LaunchedEffect(PipWindow.spot) { PipWindow.saveSpot(context) }

    PipFrame(playing, com.nuvio.tv.classicSidebarRoom()) {
        if (camera != null) {
            CameraPicture(camera)
        } else if (live != null) {
            LiveTvPipPicture(live)
        } else if (videoId != null) {
            KeepScreenAwake(sound.isPlaying)
            NuTubeWindowPicture(videoId)
        }
    }
}

/**
 * The window itself, at its spot: [picture] with the ring, buttons and arrows over it. It keeps clear of [startRoom],
 * the classic side menu, which is drawn over the page.
 */
@Composable
internal fun BoxScope.PipFrame(playing: Boolean, startRoom: Dp = 0.dp, picture: @Composable () -> Unit) {
    val focused = PipWindow.focused
    val moving = PipWindow.moving
    // The page dims while the window has the highlight, so it's clear where the remote is.
    AnimatedVisibility(focused, Modifier.matchParentSize(), enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(NuvioTheme.colors.FocusScrim).mobileTap(onClick = { PipWindow.leave() }))
    }

    // Quick, no bounce; pressed again mid-slide, it carries on from where it is.
    val slide = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = SLIDE_STIFFNESS)
    val across = animateFloatAsState(PipWindow.spot.column / 2f, slide)
    val down = animateFloatAsState(PipWindow.spot.row / 2f, slide)
    val ring by animateColorAsState(if (focused) NuvioTheme.colors.FocusRing else NuvioTheme.colors.Border)
    val shape = RoundedCornerShape(NuvioTheme.radii.lg)
    // How to get to the window, for its first seconds, or until it's been done.
    var hint by remember { mutableStateOf(keyHintsShown) }
    LaunchedEffect(focused) {
        if (!focused) delay(HINT_MS)
        hint = false
    }
    val windowName = stringResource(R.string.camera_picture_in_picture)
    Box(Modifier.matchParentSize().padding(start = startRoom, bottom = com.nuvio.tv.mobile.LocalMobileBarRoom.current?.height ?: 0.dp).padding(NuvioTheme.spacing.xl)) {
        Box(
            Modifier
                // Read while placing only: a slide moves the picture without drawing anything again.
                .layout { measurable, constraints ->
                    val window = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        window.place(
                            ((constraints.maxWidth - window.width) * across.value).roundToInt(),
                            ((constraints.maxHeight - window.height) * down.value).roundToInt()
                        )
                    }
                }
                .fillMaxWidth(com.nuvio.tv.mobile.mobilePipFraction(PipWindow.size.fraction))
                .aspectRatio(16f / 9f)
                .mobilePipDrag(PipWindow.spot.column, PipWindow.spot.row, close = { PipWindow.press(PipControl.CLOSE) }, move = PipWindow::move)
                .clip(shape)
                .background(NuvioTheme.colors.Background)
                .mobileTap(onClick = { if (PipWindow.focused) PipWindow.leave() else PipWindow.focus() })
                .then(if (focused || !com.nuvio.tv.mobile.rememberIsPhoneDevice()) Modifier else Modifier.semantics { contentDescription = windowName }.spokenTap(Role.Button) { PipWindow.focus() })
        ) {
            picture()
            AnimatedVisibility(hint && !focused, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut(tween(if (focused) HINT_CUT_MS else HINT_FADE_MS, easing = LinearEasing))) {
                Text(
                    AnnotatedString.fromHtml(stringResource(R.string.pip_hold_back_hint)),
                    style = MaterialTheme.typography.labelLarge,
                    color = NuvioTheme.colors.TextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, NuvioTheme.colors.VideoControlsScrim)))
                        .padding(top = NuvioTheme.spacing.xl, bottom = NuvioTheme.spacing.md)
                )
            }
            AnimatedVisibility(
                visible = focused && !moving,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                PipControls(playing)
            }
            AnimatedVisibility(moving, Modifier.matchParentSize(), enter = fadeIn(), exit = fadeOut()) {
                PipArrows()
            }
            // Over the picture, so its corners can't cover the outline.
            Box(
                Modifier
                    .matchParentSize()
                    .border(if (focused) RING_WIDTH else NuvioTheme.spacing.hairline, ring, shape)
            )
        }
    }
}

/** Between Compose's "medium low" and "medium": about a quarter of a second. */
private const val SLIDE_STIFFNESS = 600f
private val RING_WIDTH = 3.dp

/** How long the window says how to get to it. */
private const val HINT_MS = 10_000L
/** Slow enough to be seen fading. */
private const val HINT_FADE_MS = 1_200
/** Out of the way of the buttons sliding up in its place. */
private const val HINT_CUT_MS = 200

/** The window's buttons on a dark fade along its bottom edge. */
@Composable
private fun PipControls(playing: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, NuvioTheme.colors.VideoControlsScrim)))
            .padding(top = NuvioTheme.spacing.xl, bottom = NuvioTheme.spacing.md),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md, Alignment.CenterHorizontally)
    ) {
        PipButton(
            PipControl.PLAY_PAUSE,
            if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
            if (playing) R.string.cd_pause else R.string.cd_play
        )
        PipButton(PipControl.EXPAND, Icons.AutoMirrored.Filled.OpenInNew, R.string.pip_full_screen)
        PipButton(PipControl.MOVE, Icons.Default.OpenWith, R.string.pip_move)
        PipButton(PipControl.CLOSE, Icons.Default.Close, R.string.pip_close)
    }
}

/** One round button, white when highlighted, as the player's own. */
@Composable
private fun PipButton(control: PipControl, icon: ImageVector, @StringRes label: Int) {
    val on = PipWindow.control == control
    val name = stringResource(label)
    val fill by animateColorAsState(if (on) Color.White else Color.Transparent) // theme-check: ok: the player's button colours
    val tint by animateColorAsState(if (on) Color.Black else Color.White) // theme-check: ok: the player's button colours
    Box(
        Modifier
            .size(NuvioTheme.spacing.xxl)
            .clip(CircleShape)
            .background(fill)
            .mobileTap(onClick = { PipWindow.press(control) })
            .spokenTap(Role.Button) { PipWindow.press(control) }
            .semantics {
                contentDescription = name
                selected = on
                // The highlight isn't Compose's focus, so the screen reader is told when it moves here.
                if (on) liveRegion = LiveRegionMode.Polite
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(NuvioTheme.spacing.lg + NuvioTheme.spacing.xs))
    }
}

/** An arrow at each edge while the window is being moved; one that has nowhere to go fades back. */
@Composable
private fun PipArrows() {
    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.FocusScrim).padding(NuvioTheme.spacing.sm)) {
        PipArrow(Icons.Default.KeyboardArrowUp, 0, -1, Alignment.TopCenter)
        PipArrow(Icons.Default.KeyboardArrowDown, 0, 1, Alignment.BottomCenter)
        PipArrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, -1, 0, AbsoluteAlignment.CenterLeft)
        PipArrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, 1, 0, AbsoluteAlignment.CenterRight)
    }
}

@Composable
private fun BoxScope.PipArrow(icon: ImageVector, dx: Int, dy: Int, edge: Alignment) {
    val canMove = PipWindow.spot.moved(dx, dy) != PipWindow.spot
    val alpha by animateFloatAsState(if (canMove) 1f else 0.25f)
    Box(
        Modifier
            .align(edge)
            .graphicsLayer { this.alpha = alpha }
            .size(NuvioTheme.spacing.xxl)
            .clip(CircleShape)
            .background(NuvioTheme.colors.VideoControlsScrim)
            .border(NuvioTheme.spacing.hairline, NuvioTheme.colors.FocusRing, CircleShape)
            .mobileTap(onClick = { PipWindow.move(dx, dy) }),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = stringResource(
            when { dy < 0 -> R.string.cd_move_up; dy > 0 -> R.string.cd_move_down; dx < 0 -> R.string.mui_move_left; else -> R.string.mui_move_right }
        ), tint = NuvioTheme.colors.TextPrimary, modifier = Modifier.size(NuvioTheme.spacing.xl))
    }
}

/** Settings → nuTube: how big the window is. Each press steps to the next size. */
@Composable
internal fun PipSizeSettingRow() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { PipWindow.load(context) }
    SettingsActionRow(
        title = stringResource(R.string.pip_size_title),
        subtitle = stringResource(com.nuvio.tv.mobile.touchHint(R.string.pip_size_sub, R.string.pip_size_sub_touch)),
        value = stringResource(PipWindow.size.label),
        onClick = { PipWindow.saveSize(context, PipSize.entries[(PipWindow.size.ordinal + 1) % PipSize.entries.size]) }
    )
}
