package com.nuvio.tv.livetv.home

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.LiveTvSession
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.home.HeroLanding
import com.nuvio.tv.ui.screens.home.HomeTopBarFocus
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** Opens the channel playing on Home (or in a collection) full screen. */
internal val LocalPreviewFullScreen = compositionLocalOf<() -> Unit> { {} }

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface PreviewSessionEntryPoint {
    fun liveTvSession(): LiveTvSession
}

internal fun openPreviewFullScreen(context: Context, nav: NavHostController) {
    // The guide opens underneath, and knows it's only being passed through.
    EntryPointAccessors.fromApplication(context.applicationContext, PreviewSessionEntryPoint::class.java)
        .liveTvSession().returningFromFullscreen = true
    nav.navigate(Screen.LiveTv.route) {
        popUpTo(nav.graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    nav.navigate(Screen.LiveTvPlayer.route) { launchSingleTop = true }
}

/** Where the remote finds the channel playing on Home: Up from the page's first row. */
internal object HomePreviewFocus {
    val requester = FocusRequester()

    /** Pictures on screen. Counted: a new page's picture comes before the old one leaves. */
    var shown by mutableIntStateOf(0)

    fun focus(): Boolean = shown > 0 && requester.tryRequestFocus()
}

/** Play/Pause and Stop on the remote work on the channel playing on the page. */
internal fun Modifier.homePreviewKeys(preview: HomePreview?): Modifier = if (preview?.active != true) this else onPreviewKeyEvent { event ->
    val action: () -> Unit = when (event.key) {
        Key.MediaStop -> preview::stop
        Key.MediaPlayPause -> preview::togglePause
        Key.MediaPlay -> ({ preview.playback.setPaused(false) })
        Key.MediaPause -> ({ preview.playback.setPaused(true) })
        else -> return@onPreviewKeyEvent false
    }
    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) action()
    true
}

/**
 * The highlight and menu of the channel playing on Home, over its picture: OK (or a tap) offers Full Screen, Pause and
 * Close. Down and Left go back to the page with [onLeave], and so does the highlight when the picture closes under it.
 */
@Composable
internal fun BoxScope.HomePreviewControls(preview: HomePreview, onLeave: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val leave by rememberUpdatedState(onLeave)
    val state by preview.playback.state.collectAsStateWithLifecycle()
    val fullScreen = LocalPreviewFullScreen.current
    val channel = remember(preview.channelKey) { preview.playback.sportsProbeChannel?.name.orEmpty() }
    val shape = RoundedCornerShape(12.dp) // theme-check: ok: the picture's own corners
    DisposableEffect(Unit) {
        HomePreviewFocus.shown++
        onDispose {
            HomePreviewFocus.shown--
            if (focused) leave()
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(HomePreviewFocus.requester)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                val down = event.type == KeyEventType.KeyDown
                when (event.key) {
                    // On the way up, or the menu's first row would get this same press.
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (!down) menu = true; true }
                    Key.DirectionDown, Key.DirectionLeft -> { if (down) leave(); true }
                    Key.DirectionUp -> { if (down && !HeroLanding.focusHero() && HomeTopBarFocus.attached) HomeTopBarFocus.requester.tryRequestFocus(); true }
                    else -> false
                }
            }
            .focusable()
            .mobileTap(onClick = { menu = true })
            .semantics {
                role = Role.Button
                contentDescription = channel
                onClick { menu = true; true }
            }
            .then(if (focused) Modifier.border(NuvioTheme.focusRing.border(3.dp), shape) else Modifier) // theme-check: ok: the ring over a playing picture
    )
    if (state.userPaused) {
        Box(Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(10.dp)) { // theme-check: ok: over a picture
            Icon(Icons.Filled.Pause, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp)) // theme-check: ok: over a picture
        }
    }
    if (menu) {
        NuvioMenuDialog(title = channel, onDismiss = { menu = false }, suppressFirstKeyUp = false) {
            NuvioMenuRow(stringResource(R.string.pip_full_screen), onClick = {
                menu = false
                preview.playback.setPaused(false) // A paused picture is black after the move
                fullScreen()
            })
            NuvioMenuRow(
                stringResource(if (state.userPaused) R.string.cd_play else R.string.cd_pause),
                onClick = { menu = false; preview.togglePause() }
            )
            NuvioMenuRow(stringResource(R.string.pip_close), onClick = { menu = false; preview.stop() })
        }
    }
}
