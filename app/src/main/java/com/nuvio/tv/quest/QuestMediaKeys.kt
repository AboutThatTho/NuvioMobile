package com.nuvio.tv.quest

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.PlayerScrubRates
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import com.nuvio.tv.ui.screens.player.handleRemoteMediaKey

/**
 * Play, pause and skip from the controllers and the tablet go straight to the film. As keys they only reach the player
 * while something in it has the focus, which nothing has when everything is pointed at.
 */
@Composable
internal fun QuestMediaKeys(viewModel: PlayerViewModel) {
    if (!QuestVr.on) return
    DisposableEffect(viewModel) {
        val keys: (KeyEvent) -> Boolean = { event ->
            val skip = event.keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || event.keyCode == KeyEvent.KEYCODE_MEDIA_REWIND
            if (skip) {
                val forward = event.keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                if (event.action == KeyEvent.ACTION_DOWN) viewModel.onEvent(PlayerEvent.OnSeekBy(PlayerScrubRates.deltaMsForKeyRepeat(repeatCount = event.repeatCount, forward = forward)))
                true
            } else viewModel.handleRemoteMediaKey(event, viewModel.uiState.value.showPauseOverlay)
        }
        val start: () -> Unit = { viewModel.startParty() }
        val id: () -> String = { viewModel.uiState.value.run { "${System.identityHashCode(viewModel)} $currentVideoId $currentSeason $currentEpisode $currentStreamUrl" } }
        val film: () -> QuestVr.Film? = { viewModel.playbackTimeline.value.let { if (it.isLive || it.duration <= 0) null else QuestVr.Film(it.currentPosition, it.duration, id()) } }
        val seek: (Long) -> Unit = { viewModel.onEvent(PlayerEvent.OnSeekTo(it)) }
        val panel: () -> Boolean = {
            viewModel.uiState.value.run {
                showYouTubePanel || showAudioOverlay || showSubtitleOverlay || showSubtitleStylePanel || showSubtitleDelayOverlay || showSubtitleTimingDialog ||
                    showChaptersPanel || showStreamInfoOverlay || showEpisodesPanel || showSourcesPanel || showSpeedDialog || showZoomDialog || showDiscTitlesDialog
            }
        }
        val captions: () -> Unit = { viewModel.onEvent(PlayerEvent.OnShowSubtitleOverlay) }
        QuestVr.captions = captions
        QuestVr.panelOpen = panel
        QuestVr.film = film
        QuestVr.seekTo = seek
        QuestVr.playerKeys = keys
        QuestVr.startParty = start
        onDispose {
            if (QuestVr.captions === captions) QuestVr.captions = null
            if (QuestVr.panelOpen === panel) QuestVr.panelOpen = null
            if (QuestVr.film === film) QuestVr.film = null
            if (QuestVr.seekTo === seek) QuestVr.seekTo = null
            if (QuestVr.playerKeys === keys) QuestVr.playerKeys = null
            if (QuestVr.startParty === start) QuestVr.startParty = null
        }
    }
}

/** The thumbstick changes the channel, as the TV remote's up and down do. */
@Composable
internal fun QuestChannelKeys(zap: (Int) -> Unit) {
    if (!QuestVr.on) return
    val now = androidx.compose.runtime.rememberUpdatedState(zap)
    DisposableEffect(Unit) {
        val change: (Int) -> Unit = { now.value(it) }
        QuestVr.channel = change
        onDispose { if (QuestVr.channel === change) QuestVr.channel = null }
    }
}
