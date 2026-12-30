package com.nuvio.tv.launcher

import android.content.Context
import android.view.LayoutInflater
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.navigation.NavHostController
import androidx.navigation.navOptions
import com.nuvio.tv.R
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.livetv.ui.KeepScreenAwake
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.music.InAppMusic
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import com.nuvio.tv.ui.screens.player.TvLinkPlayerHook
import com.nuvio.tv.youtube.NuTubeBackground
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * What Nuvio's player shows, carried on in the small window ([PipWindowHost]): a film, show, On Demand title or
 * recording on a phone, a nuTube video on a TV. The player isn't closed for it: its page is put aside with everything
 * it has (Navigation keeps a page's view model while its state is saved), only its picture moves, and full screen brings
 * the same page back. So nothing loads again, the place is kept, and a torrent or a debrid link goes on over the one
 * connection it has.
 *
 * Play Audio in Background keeps a nuTube video's player the same way, without a window, until the background sound has
 * taken over from it ([com.nuvio.tv.youtube.NuTubeBackground]).
 *
 * Everything here runs on the main thread.
 */
internal object PlayerWindow {
    /** The player that goes on without its page. */
    var session by mutableStateOf<Session?>(null)
        private set

    /** [picture]: it is in the window; otherwise only its sound goes on. */
    class Session(val player: PlayerViewModel, val picture: Boolean, private val nav: NavHostController, private val destination: Int) : NuTubeBackground.StillSounding {
        override val on: Boolean get() = session === this

        fun togglePause() = player.onEvent(PlayerEvent.OnPlayPause)

        /** How far it is, 0 to 1. */
        fun progress(): Float? = player.playbackTimeline.value.let { if (it.isLive || it.duration <= 0L) null else (it.currentPosition.toFloat() / it.duration).coerceIn(0f, 1f) }

        /** Where it is right now; the timeline only follows about twice a second. */
        override fun positionMs(): Long = (player.exoPlayer?.currentPosition ?: player.playbackTimeline.value.currentPosition).coerceAtLeast(0L)

        override fun sounds(): Boolean = player.exoPlayer?.isPlaying == true

        /** Back into the player's own page. */
        fun expand() {
            if (session !== this) return
            session = null
            nav.navigate(destination, null, navOptions { restoreState = true; launchSingleTop = true })
        }

        /** Stops it, and lets go of the page. */
        override fun close() {
            if (session !== this) return
            session = null
            player.stopAndRelease()
            runCatching { nav.clearBackStack(destination) } // The pages themselves may be gone
        }

        fun isOver(pages: NavHostController) = nav === pages
    }

    /** The player's page is going away but it goes on, so leaving it doesn't pause it. */
    fun keeps(player: PlayerViewModel): Boolean = session?.player === player

    /** [player] is in the window, so nothing else has to carry its video on. */
    fun shows(player: PlayerViewModel): Boolean = session?.let { it.player === player && it.picture } == true

    /**
     * Whether this player can go on in the window: films on a phone, nuTube on a TV. A phone's nuTube has its own way
     * there, pulled down over the page it came from ([com.nuvio.tv.youtube.NuTubeHandoff]).
     */
    fun canShrink(player: PlayerViewModel): Boolean = MobileMode.phoneDevice != player.isYouTubePlayback() && canGoOn(player)

    /** Started, not on MPV (its picture can't move) and not tunneled (that needs the player's own surface). */
    private fun canGoOn(player: PlayerViewModel): Boolean {
        val state = player.uiState.value
        val timeline = player.playbackTimeline.value
        return player.exoPlayer != null && state.error == null && state.internalPlayerEngine != InternalPlayerEngine.MVP_PLAYER &&
            !state.tunnelingEnabled && (timeline.duration > 0L || timeline.isLive)
    }

    /** From the player's page to the window, over the page it was opened from. False when it can't. */
    fun shrink(context: Context, player: PlayerViewModel): Boolean {
        if (!canShrink(player) || !leavePage(player, picture = true)) return false
        if (MobileMode.phoneDevice) PipWindow.toCorner(context)
        return true
    }

    /** From the player's page to its sound alone, until the background sound takes over. False when it can't. */
    fun keepSound(player: PlayerViewModel): Boolean = canGoOn(player) && leavePage(player, picture = false)

    private fun leavePage(player: PlayerViewModel, picture: Boolean): Boolean {
        val nav = navController ?: return false
        val entry = nav.currentBackStackEntry ?: return false
        if (entry.destination.route != Screen.Player.route) return false
        session?.close()
        player.hideControls()
        val destination = entry.destination.id
        session = Session(player, picture, nav, destination)
        nav.popBackStack(destination, inclusive = true, saveState = true)
        // The list of sources would start it again.
        while (nav.currentDestination?.route == Screen.Stream.route && nav.popBackStack()) Unit
        return true
    }

    private var navController: NavHostController? = null

    /** Knows the way between the pages, and makes way for whatever plays next (LauncherNavEffects). */
    @Composable
    fun NavEffect(nav: NavHostController) {
        DisposableEffect(nav) {
            navController = nav
            // Another profile's pages: what the last one watched doesn't carry over. A phone's pages also move when it turns.
            if (session?.isOver(nav) == false) session?.close()
            onDispose {
                if (navController === nav) navController = null
                if (!MobileMode.phoneDevice) session?.close()
            }
        }
        LaunchedEffect(nav) {
            nav.currentBackStackEntryFlow.collect { if (it.destination.route == Screen.Player.route) session?.close() }
        }
        // A song picked in Music takes over from a nuTube video, as it does from one carried on as audio.
        LaunchedEffect(Unit) {
            InAppMusic.state.map { it.isPlaying }.distinctUntilChanged().collect { plays ->
                if (plays) session?.takeIf { it.picture && it.player.isYouTubePlayback() }?.close()
            }
        }
        LaunchedEffect(Unit) { com.nuvio.tv.livetv.ui.LiveTvFullscreen.active.collect { if (it) session?.close() } }
    }
}

/** The player's picture, filling the window. It pauses with the app, and the window closes at the video's end. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun PlayerWindowPicture(session: PlayerWindow.Session) {
    val state by session.player.uiState.collectAsState()
    KeepScreenAwake(state.isPlaying || state.isBuffering)
    LaunchedEffect(session, state.playbackEnded, state.error) { if (state.playbackEnded || state.error != null) session.close() }
    TvLinkPlayerHook(session.player)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, session) {
        var stopped = false
        // As the player's own page does: paused, its decoder free for the other app when that is asked for, and ready again after.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                stopped = true
                session.player.pauseForLifecycle()
                session.player.releaseForBackground()
            } else if (event == Lifecycle.Event.ON_START && stopped) {
                stopped = false
                session.player.resumeForLifecycle()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val exo = session.player.exoPlayer
    AndroidView(
        // A texture, not a surface: it sits over other pages and has round corners.
        factory = { LayoutInflater.from(it).inflate(R.layout.live_tv_texture_player_view, null) as PlayerView },
        modifier = Modifier.fillMaxSize(),
        update = { it.player = exo },
        onRelease = { it.player = null }
    )
}
