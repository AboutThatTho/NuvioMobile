package com.nuvio.tv.livetv.mui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.livetv.ui.channelsInGroup
import com.nuvio.tv.livetv.ui.saveFavorites

/** Favorites can be picked in any list but Favorites itself, Recently Watched and a search. */
internal fun canPickFavorites(groupId: String): Boolean =
    groupId.isNotEmpty() && groupId !in setOf(ChannelGroup.FAVORITES, ChannelGroup.RECENT, ChannelGroup.SEARCH)

/** Ticks which of a category's channels are favorites, from its own menu or one of its channels'. */
@Composable
internal fun MuiPickFavorites(vm: LiveTvViewModel, groupId: String, onBack: () -> Unit, onDone: () -> Unit) {
    val all = remember(groupId) { vm.channelsInGroup(groupId) }
    val title = remember(groupId) { vm.uiState.value.groups.firstOrNull { it.id == groupId }?.title }
    MuiPickFavorites(vm, title, all, onBack, onDone)
}

@Composable
internal fun MuiPickFavorites(vm: LiveTvViewModel, title: String?, all: List<LiveChannel>, onBack: () -> Unit, onDone: () -> Unit) {
    val favorites = vm.userState.value.favorites
    MuiChecklist(
        title = stringResource(R.string.mui7_pick_favs), subtitle = title,
        rows = all.map { it.key to "${it.number}  ${it.name}" },
        checked0 = all.map { it.key }.filter { it in favorites }.toSet(),
        onLabel = stringResource(R.string.mui7_favorite), offLabel = stringResource(R.string.mui7_not_favorite),
        onIcon = Icons.Filled.Star, offIcon = Icons.Filled.StarBorder,
        onSave = { chosen -> vm.saveFavorites(all, chosen) },
        onClose = onDone, onBack = onBack,
    )
}
