package com.nuvio.tv.mobile

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.MovedVideo
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.launcher.openAsked
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

/** On a phone: the video playing here goes on on the TV, by its button or pulled up off the screen. */
internal object VideoToTv {
    /** How far the video is pulled up, in its own heights. */
    var lift by mutableFloatStateOf(0f)
    /** Waiting for the TV to be connected, or picked first. */
    internal var waiting by mutableStateOf(false)
        private set

    /** Whether a TV is around and it could play this. */
    @Composable
    fun rememberCanGo(): Boolean = rememberIsPhoneDevice() && rememberTvNearby() && TvLinkHost.player?.request() != null

    fun go() {
        if (send()) return
        waiting = true
        PhoneTvPages.open()
    }

    /** Off the top of the screen, and then to the TV. */
    suspend fun flyOff() {
        animate(lift, 1f) { value, _ -> lift = value }
        go()
        lift = 0f
    }

    internal fun notWaiting() { waiting = false }

    /** The player here closes once the TV was asked, and the page about what the TV plays takes its place. */
    internal fun send(): Boolean {
        val player = TvLinkHost.player ?: return false
        if (player.request()?.let(PhoneTvLink::play) != true) return false
        waiting = false
        player.leave()
        PhoneTvPages.open()
        return true
    }
}

/** On a phone: sends the video that waited for the TV, and opens one the TV hands over. */
@Composable
internal fun VideoMovesEffect(state: PhoneTvState, nav: NavHostController) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state.connected, VideoToTv.waiting, PhoneTvPages.isOpen) {
        if (!VideoToTv.waiting) return@LaunchedEffect
        if (state.connected) VideoToTv.send()
        if (!PhoneTvPages.isOpen) VideoToTv.notWaiting()
    }
    val given = state.now.given
    LaunchedEffect(given?.number) {
        // With the app away nothing can open here, and the TV plays on.
        if (given == null || !PhoneTvLink.isMe(given.to) || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        PhoneTvPages.close()
        MovedVideo.comes(given.what)
        openAsked(context, nav, given.what)
        PhoneTvLink.send(PhoneSays.Took(given.number))
        // What the person starts next plays here too.
        delay(LET_GO_MS)
        PhoneTvLink.disconnect()
    }
}

/** Under a video being pulled up: where it goes. */
@Composable
internal fun BoxScope.VideoToTvHint() {
    if (VideoToTv.lift <= 0f) return
    Row(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(NuvioTheme.spacing.lg).graphicsLayer { alpha = (VideoToTv.lift * 4f).coerceIn(0f, 1f) },
        Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Tv, null, tint = NuvioTheme.colors.TextPrimary)
        Text(stringResource(R.string.tv_link_play_on_tv), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
    }
}

private const val LET_GO_MS = 1_500L
