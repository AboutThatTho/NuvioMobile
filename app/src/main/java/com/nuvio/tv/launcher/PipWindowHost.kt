package com.nuvio.tv.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.calendar.CalendarNav
import com.nuvio.tv.livetv.ui.KeepScreenAwake
import com.nuvio.tv.livetv.ui.LiveTvPipPicture
import com.nuvio.tv.livetv.ui.rememberLiveTvPip
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.music.MusicPlaybackService
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.NuTubeWindowPicture
import com.nuvio.tv.youtube.OneTubeBackground

/**
 * The picture-in-picture window, drawn once over Nuvio's pages (NuvioNavHost): a nuTube video or a Live TV channel
 * left with the player's Picture-in-Picture button. Holding Back opens its menu: Full Screen, Move Window, Close.
 */
@Composable
fun BoxScope.PipWindowHost() {
    val context = LocalContext.current
    val live = rememberLiveTvPip()
    val carried by OneTubeBackground.videoId.collectAsState()
    val route by OneTubeBackground.route.collectAsState()
    // Out of the way over a player: the video opening full screen again, say.
    val videoId = carried?.takeIf { OneTubeBackground.inWindow && live == null && route?.startsWith("player") != true }
    if (live == null && videoId == null) return

    DisposableEffect(Unit) {
        PipWindow.load(context)
        PipWindow.onShowing(true)
        onDispose { PipWindow.onShowing(false) }
    }
    // A Back held for the window, or one that ends a move, must not also go back a page (Android 16 sends that
    // apart from the key). Added last, so it comes before the page's own.
    if (PipWindow.held || PipWindow.moving) BackHandler {}
    LaunchedEffect(PipWindow.moving) { if (!PipWindow.moving) PipWindow.saveSpot(context) }

    val shape = RoundedCornerShape(NuvioTheme.radii.lg)
    val lit = PipWindow.held || PipWindow.menuOpen || PipWindow.moving
    Box(
        Modifier
            .align(BiasAbsoluteAlignment(PipWindow.spot.column - 1f, PipWindow.spot.row - 1f))
            .padding(NuvioTheme.spacing.xl)
            .fillMaxWidth(PipWindow.size.fraction)
            .aspectRatio(16f / 9f)
            .clip(shape)
            .background(NuvioTheme.colors.Background)
            .mobileTap(onClick = PipWindow::openMenu)
    ) {
        if (live != null) {
            LiveTvPipPicture(live)
        } else if (videoId != null) {
            val sound by MusicPlayer.state.collectAsState()
            KeepScreenAwake(sound.isPlaying)
            NuTubeWindowPicture(videoId)
        }
        if (PipWindow.moving) {
            Text(
                stringResource(R.string.pip_move_hint),
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(NuvioTheme.colors.VideoControlsScrim)
                    .padding(NuvioTheme.spacing.sm)
            )
        }
        // Over the picture, so its corners can't cover the outline.
        Box(
            Modifier
                .matchParentSize()
                .border(
                    if (lit) NuvioTheme.spacing.xxs else NuvioTheme.spacing.hairline,
                    if (lit) NuvioTheme.colors.FocusRing else NuvioTheme.colors.Border,
                    shape
                )
        )
    }

    if (PipWindow.menuOpen) {
        NuvioMenuDialog(
            title = live?.channelName ?: MusicPlayer.state.collectAsState().value.song?.title.orEmpty(),
            onDismiss = PipWindow::closeMenu,
            suppressFirstKeyUp = false
        ) {
            NuvioMenuRow(stringResource(R.string.pip_full_screen), onClick = {
                PipWindow.closeMenu()
                if (videoId != null) OneTubeBackground.requestReopen(videoId) else CalendarNav.openLiveTv()
            })
            // The arrows move it: a phone has none.
            if (!MobileMode.scaffoldShown) {
                NuvioMenuRow(stringResource(R.string.pip_move), onClick = PipWindow::startMoving)
            }
            NuvioMenuRow(stringResource(R.string.pip_close), onClick = {
                PipWindow.closeMenu()
                if (live != null) live.close() else {
                    OneTubeBackground.stop()
                    MusicPlaybackService.stopAndClear(context)
                }
            })
        }
    }
}

/** Settings → nuTube: how big the window is. Each press steps to the next size. */
@Composable
internal fun PipSizeSettingRow() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { PipWindow.load(context) }
    SettingsActionRow(
        title = stringResource(R.string.pip_size_title),
        subtitle = stringResource(R.string.pip_size_sub),
        value = stringResource(PipWindow.size.label),
        onClick = { PipWindow.saveSize(context, PipSize.entries[(PipWindow.size.ordinal + 1) % PipSize.entries.size]) }
    )
}
