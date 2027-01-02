package com.nuvio.tv.quest

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.PlayerScrubRates
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import com.nuvio.tv.ui.screens.player.SUBTITLE_BASE_TEXT_SP
import com.nuvio.tv.ui.screens.player.StyledSubtitleBlock
import com.nuvio.tv.ui.screens.player.StyledSubtitleCues
import com.nuvio.tv.ui.screens.player.StyledSubtitleOverlay
import com.nuvio.tv.ui.screens.player.handleRemoteMediaKey
import com.nuvio.tv.ui.util.languageCodeToName
import kotlinx.coroutines.delay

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
        val captions = object : QuestVr.CaptionPlayer {
            override fun now() = viewModel.uiState.value.run {
                val own = subtitleTracks.getOrNull(selectedSubtitleTrackIndex)
                val codec = own?.codec?.lowercase().orEmpty()
                QuestVr.Captions(
                    on = own != null || selectedAddonSubtitle != null,
                    name = selectedAddonSubtitle?.getDisplayLanguage() ?: own?.run { language?.takeIf { it.isNotBlank() }?.let(::languageCodeToName) ?: name }.orEmpty(),
                    size = editableSubtitleStyle.size,
                    height = editableSubtitleStyle.verticalOffset,
                    pictures = selectedAddonSubtitle == null && listOf("pgs", "hdmv", "vobsub", "dvb", "dvd").any { it in codec },
                )
            }
            override fun toggle() = viewModel.onEvent(PlayerEvent.OnToggleSubtitles)
            override fun list() = viewModel.onEvent(PlayerEvent.OnShowSubtitleOverlay)
            override fun timing() = viewModel.onEvent(PlayerEvent.OnShowSubtitleDelayOverlay)
            override fun keep(look: QuestVr.Look) {
                viewModel.onEvent(PlayerEvent.OnSetSubtitleSize(look.size))
                viewModel.onEvent(PlayerEvent.OnSetSubtitleVerticalOffset(look.height))
            }
        }
        val fromNext: () -> Unit = { if (viewModel.uiState.value.postPlayMode != null) viewModel.onEvent(PlayerEvent.OnDismissNextEpisodeCard) }
        QuestVr.keepFromNext = fromNext
        QuestVr.captions = captions
        QuestVr.panelOpen = panel
        QuestVr.film = film
        QuestVr.seekTo = seek
        QuestVr.playerKeys = keys
        QuestVr.startParty = start
        onDispose {
            if (QuestVr.captions === captions) { QuestVr.captions = null; QuestVr.trying = null }
            if (QuestVr.keepFromNext === fromNext) QuestVr.keepFromNext = null
            if (QuestVr.panelOpen === panel) QuestVr.panelOpen = null
            if (QuestVr.film === film) QuestVr.film = null
            if (QuestVr.seekTo === seek) QuestVr.seekTo = null
            if (QuestVr.playerKeys === keys) QuestVr.playerKeys = null
            if (QuestVr.startParty === start) QuestVr.startParty = null
        }
    }
}

/** Two lines over the film while the viewer chooses a size and a height, for when nobody is speaking just then. */
@Composable
internal fun QuestCaptionSample(viewModel: PlayerViewModel) {
    if (!QuestVr.on || QuestVr.trying == null) return
    val ui by viewModel.uiState.collectAsState()
    val style = QuestVr.tried(ui.editableSubtitleStyle)
    val chosen = ui.selectedSubtitleTrackIndex >= 0 || ui.selectedAddonSubtitle != null
    var quiet by remember { mutableStateOf(false) }
    LaunchedEffect(chosen) {
        while (true) {
            // The player's own line is the better sample
            quiet = !chosen || viewModel.exoPlayer?.currentCues?.cues?.isEmpty() == true
            delay(300)
        }
    }
    if (!quiet) return
    val px = with(LocalDensity.current) { (SUBTITLE_BASE_TEXT_SP * style.size / 100f).sp.toPx() }
    StyledSubtitleOverlay(StyledSubtitleCues(listOf(StyledSubtitleBlock(AnnotatedString(stringResource(R.string.quest_captions_sample))))), style, px, 0f)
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
