package com.nuvio.tv.livetv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.R
import com.nuvio.tv.livetv.sports.swallowPressFromBefore
import com.nuvio.tv.livetv.player.playListSource
import com.nuvio.tv.livetv.lists.ListChannels
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.ui.screens.player.PlayerUiState
import com.nuvio.tv.ui.screens.player.StreamSourcesSidePanel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The Live TV player's Sources list, for a channel that plays titles from add-ons. */
@Composable
internal fun PlayerSourcesPanel(
    channel: LiveChannel?,
    state: PlayerUiState,
    focus: FocusRequester,
    playback: LiveTvPlaybackController,
    /** The player's own scope: the switch carries on after this list closes. */
    scope: CoroutineScope,
    onClose: () -> Unit,
    onReload: () -> Unit,
    onFilter: (String?) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    BackHandler(onBack = onClose)
    // Fork: the bar's Sources button opens this on OK going down; letting go of OK (or holding it) mustn't
    // also pick the first source, which gets the highlight.
    Box(Modifier.fillMaxSize().swallowPressFromBefore()) {
        StreamSourcesSidePanel(
            uiState = state,
            currentFilename = null,
            streamsFocusRequester = focus,
            onClose = onClose,
            onReload = onReload,
            onAddonFilterSelected = onFilter,
            onStreamSelected = { stream ->
                onClose()
                if (channel != null) {
                    onMessage(context.getString(R.string.iptv_pl_switching_source))
                    scope.launch {
                        try {
                            playback.playListSource(channel, ListChannels.resolveSource(channel, stream))
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (error: Exception) {
                            onMessage(plainError(context, error, context.getString(R.string.iptv_pl_source_failed)))
                        }
                    }
                }
            },
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}
