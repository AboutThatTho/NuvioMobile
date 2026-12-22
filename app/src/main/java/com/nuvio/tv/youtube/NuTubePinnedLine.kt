package com.nuvio.tv.youtube

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NUVIO_SUB_TAB_TEXT_LIFT
import com.nuvio.tv.ui.theme.NuvioTheme

/** The Pinned line, between the tabs and the cards: channels pinned from their page, playlists from their card's menu. */
@Composable
internal fun NuTubePinnedLine(
    channels: List<NuTubePinnedChannels.Pin>,
    playlists: List<Pair<String, String>>,
    /** On the line's first chip. */
    firstFocus: FocusRequester,
    upFocus: FocusRequester?,
    downFocus: FocusRequester?,
    onDown: () -> Unit,
    onUnpinChannel: (NuTubePinnedChannels.Pin) -> Unit,
    onOpenChannel: (NuTubePinnedChannels.Pin) -> Unit,
    onOpenPlaylist: (id: String, title: String) -> Unit
) {
    LazyRow(
        Modifier.padding(start = CARD_EDGE - CHIP_FOCUS_GAP, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item {
            // Level with the pinned names, which sit above their tab's accent line.
            Text(
                stringResource(R.string.onetube_pinned),
                color = NuvioTheme.colors.TextSecondary,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(bottom = NUVIO_SUB_TAB_TEXT_LIFT * 2)
            )
        }
        items(channels, key = { "c:" + it.id }) { pin ->
            TabChip(
                pin.name,
                selected = false,
                focusRequester = if (pin == channels.first()) firstFocus else null,
                upFocusRequester = upFocus,
                downFocusRequester = downFocus,
                onDownKey = onDown,
                onLongClick = { onUnpinChannel(pin) },
                sub = true
            ) { onOpenChannel(pin) }
        }
        items(playlists) { (id, title) ->
            TabChip(
                title,
                selected = false,
                focusRequester = if (channels.isEmpty() && id == playlists.first().first) firstFocus else null,
                upFocusRequester = upFocus,
                downFocusRequester = downFocus,
                onDownKey = onDown,
                sub = true
            ) { onOpenPlaylist(id, title) }
        }
    }
}
