package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyChatMessage
import com.nuvio.tv.core.party.PartyLook
import com.nuvio.tv.core.party.PartyLookStore
import com.nuvio.tv.core.party.PartyNotice
import com.nuvio.tv.core.party.PartyReaction
import com.nuvio.tv.core.party.PartySync
import com.nuvio.tv.core.party.upTo
import com.nuvio.tv.ui.screens.party.PartyChatOnTv
import com.nuvio.tv.ui.screens.party.PartyStatusPill
import com.nuvio.tv.ui.screens.detail.formatPlaybackTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The watch party over the picture: who is in it and what they do, and on a TV its chat. [raised]: a button shows at the bottom. */
@Composable
internal fun BoxScope.PlayerPartyLayer(viewModel: PlayerViewModel, party: ActiveParty, ui: PlayerUiState, onTv: Boolean, raised: Boolean, dim: Modifier) {
    if (onTv && ui.error == null && !ui.showLoadingOverlay) {
        val look by PartyLookStore.of(LocalContext.current).look.collectAsStateWithLifecycle()
        val subtitles = ui.selectedSubtitleTrackIndex >= 0 || ui.selectedAddonSubtitle != null
        PartyChatOnTv(
            party, readable(viewModel, look, ui.partyBehind), remember(viewModel) { inTheirMoment(viewModel) }, look,
            PaddingValues(start = 34.dp, end = 34.dp, top = if (ui.showControls) 104.dp else 30.dp, bottom = if (ui.showControls) 220.dp else if (subtitles || raised) 140.dp else 30.dp)
        )
    }
    val playback by viewModel.party.playback.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<PartyNotice?>(null) }
    LaunchedEffect(Unit) {
        viewModel.party.notices.collectLatest { next ->
            notice = next
            delay(3000)
            notice = null
        }
    }
    val waitingNames = if (playback?.paused == true && playback?.waiting == true) {
        PartySync.waitingMemberIds(party, emptySet())
            .filter { it != party.memberId }
            .mapNotNull { id -> party.member(id)?.displayName }
    } else {
        emptyList()
    }
    val noticeText = notice?.let { partyNoticeText(it) }
    val pausedBehind = ui.partyBehind && !ui.isPlaying && !ui.isBuffering
    PartyStatusPill(
        visible = (ui.showControls || waitingNames.isNotEmpty() || !party.connected || noticeText != null || pausedBehind) &&
            !ui.showPartyPanel && ui.error == null,
        members = party.members,
        message = when {
            !party.connected -> stringResource(R.string.party_reconnecting)
            waitingNames.isNotEmpty() -> stringResource(R.string.party_waiting_for, waitingNames.joinToString())
            playback?.waiting == true -> stringResource(R.string.party_waiting)
            noticeText != null -> noticeText
            pausedBehind -> stringResource(R.string.party_paused_for_you)
            ui.partyBehind -> ui.partyBehindMs?.let { stringResource(R.string.party_behind, formatPlaybackTime(it)) }
            else -> null
        },
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 28.dp).then(dim)
    )
}

/** With No Spoilers and [behind] the party, a message shows once this TV is at its moment. */
@Composable
private fun readable(viewModel: PlayerViewModel, look: PartyLook, behind: Boolean): List<PartyChatMessage> {
    val all by viewModel.party.chat.messages.collectAsStateWithLifecycle()
    val waits by rememberUpdatedState(look.noSpoilers && behind)
    val seconds by produceState(0L, waits) { if (waits) viewModel.playbackTimeline.map { it.currentPosition / 1000 }.distinctUntilChanged().collect { value = it } }
    val key = viewModel.partyMedia.key
    return remember(all, waits, seconds, key) { if (waits) all.upTo(seconds * 1000, key, behind = true) else all }
}

/** Reactions as they come; with No Spoilers, one to something this TV hasn't got to waits until it has, or has caught up. */
private fun inTheirMoment(viewModel: PlayerViewModel): Flow<PartyReaction> = channelFlow {
    viewModel.party.chat.reactions.collect { reaction ->
        val ui = viewModel.uiState.value
        val moment = viewModel.playbackTimeline.value.currentPosition + (ui.partyBehindMs ?: 0L)
        if (!ui.partyBehind || !PartyLookStore.of(viewModel.controller.context).look.value.noSpoilers) send(reaction)
        else launch {
            viewModel.playbackTimeline.first { !viewModel.uiState.value.partyBehind || it.currentPosition >= moment }
            send(reaction)
        }
    }
}
