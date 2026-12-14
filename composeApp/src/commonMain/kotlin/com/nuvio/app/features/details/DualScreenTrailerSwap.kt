package com.nuvio.app.features.details

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.nuvio.app.features.player.FullscreenPlayerDialog
import com.nuvio.app.features.player.dualscreen.DualScreenAppBridge
import com.nuvio.app.features.player.dualscreen.DualScreenDetailActions
import com.nuvio.app.features.player.dualscreen.DualScreenDetailBridge
import com.nuvio.app.features.player.dualscreen.DualScreenDetailState
import com.nuvio.app.features.trailer.TrailerPlaybackResolver
import com.nuvio.app.features.trailer.TrailerPlaybackSource
import com.nuvio.app.features.trailer.TrailerPlaybackState
import com.nuvio.app.features.trailer.TrailerPlayer
import kotlinx.coroutines.delay

private const val IDLE_BEFORE_TRAILER_MS = 5_000L

/**
 * On a device with a second screen: after a few idle seconds on a title's page, its trailer
 * plays full screen on the main screen while the title, its details and Play move to the
 * second screen. A tap on the main screen, Back, or the trailer ending brings the page back.
 * Plays once per visit to the page.
 */
@Composable
internal fun DualScreenTrailerSwap(
    meta: MetaDetails,
    trailer: MetaTrailer?,
    playLabel: String,
    onPlay: () -> Unit,
    blocked: Boolean,
) {
    // The title open on the main screen, for the second screen's "Add to channel" / "Up Next".
    androidx.compose.runtime.DisposableEffect(meta.id) {
        val open = com.nuvio.app.features.player.dualscreen.OpenTitle(
            type = meta.type,
            id = meta.id,
            name = meta.name,
            poster = meta.poster ?: meta.background,
        )
        DualScreenAppBridge.setOpenTitle(open)
        onDispose { DualScreenAppBridge.clearOpenTitle(open) }
    }
    val secondScreen by DualScreenAppBridge.secondScreenActive.collectAsState()
    val autoTrailers by DualScreenAppBridge.autoTrailers.collectAsState()
    if (!secondScreen || !autoTrailers || trailer == null) return

    val latestOnPlay by rememberUpdatedState(onPlay)
    var source by remember(meta.id, trailer.id) { mutableStateOf<TrailerPlaybackSource?>(null) }
    var showing by remember(meta.id) { mutableStateOf(false) }
    var playedThisVisit by remember(meta.id) { mutableStateOf(false) }
    val playback = remember(meta.id, trailer.id) { TrailerPlaybackState() }
    val lastInteraction by DualScreenAppBridge.lastMainInteraction.collectAsState()

    LaunchedEffect(trailer.id, trailer.key) {
        source = trailer.url?.let { url -> TrailerPlaybackSource(videoUrl = url) }
            ?: runCatching { TrailerPlaybackResolver.resolveFromYouTubeUrl(trailer.youtubePlaybackUrl()) }.getOrNull()
    }
    LaunchedEffect(source, lastInteraction, blocked, showing, playedThisVisit) {
        if (source == null || blocked || showing || playedThisVisit) return@LaunchedEffect
        delay(IDLE_BEFORE_TRAILER_MS)
        playedThisVisit = true
        showing = true
    }
    LaunchedEffect(blocked) {
        if (blocked) showing = false
    }
    LaunchedEffect(playback.snapshot.isEnded) {
        if (playback.snapshot.isEnded) showing = false
    }

    val currentSource = source
    if (!showing || currentSource == null) return

    val owner = remember { Any() }
    val facts = buildList {
        meta.releaseInfo?.takeIf { it.isNotBlank() }?.let(::add)
        meta.runtime?.takeIf { it.isNotBlank() }?.let(::add)
        meta.imdbRating?.takeIf { it.isNotBlank() }?.let { add("IMDb $it") }
        meta.ageRating?.takeIf { it.isNotBlank() }?.let(::add)
        addAll(meta.genres.take(3))
    }
    val detailState = DualScreenDetailState(
        title = meta.name,
        logoUrl = meta.logo,
        backgroundUrl = meta.background ?: meta.poster,
        overview = meta.description,
        facts = facts,
        playLabel = playLabel,
        trailerPlaying = playback.playWhenReady && !playback.snapshot.isEnded,
        positionMs = playback.snapshot.positionMs,
        durationMs = playback.snapshot.durationMs,
    )
    val actions = remember(owner) {
        object : DualScreenDetailActions {
            override fun play() {
                showing = false
                latestOnPlay()
            }

            override fun toggleTrailer() = playback.togglePlayback()

            override fun closeTrailer() {
                showing = false
            }
        }
    }
    SideEffect { DualScreenDetailBridge.publish(owner, detailState, actions) }
    DisposableEffect(owner) {
        onDispose {
            playback.controller?.pause()
            DualScreenDetailBridge.clear(owner)
        }
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    FullscreenPlayerDialog(onDismiss = { showing = false }) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusRequester(focus)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        // Controller: A plays the title, X pauses or resumes the trailer.
                        Key.ButtonA, Key.ButtonStart, Key.DirectionCenter, Key.Enter -> {
                            actions.play()
                            true
                        }
                        Key.ButtonX, Key.MediaPlayPause -> {
                            actions.toggleTrailer()
                            true
                        }
                        else -> false
                    }
                },
        ) {
            TrailerPlayer(
                source = currentSource,
                state = playback,
                isLoading = false,
                errorMessage = null,
                onRetry = null,
                modifier = Modifier.fillMaxSize(),
                title = meta.name,
            )
            // Any tap on the main screen brings the page back.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { showing = false } },
            )
        }
    }
}
