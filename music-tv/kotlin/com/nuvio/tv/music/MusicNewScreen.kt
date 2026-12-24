package com.nuvio.tv.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.HomeShelf
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.listTopFade

/** The New tab: new albums and singles, then the charts. */
@Composable
internal fun MusicNewScreen(
    state: MusicExploreState,
    onShelfItemClick: (HomeShelf, Int) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shelves = (state.releases + state.charts).filter { it.items.isNotEmpty() }
    val listState = rememberLazyListState()
    when {
        shelves.isEmpty() && (state.loading || state.extrasLoading) -> MusicLoading(modifier.fillMaxSize())
        shelves.isEmpty() && state.error != null -> MusicErrorState(state.error, onRetry, modifier)
        shelves.isEmpty() -> MusicEmptyState(
            title = stringResource(R.string.music_p2_no_music_yet),
            message = stringResource(R.string.music_p2_the_music_service_didn_t),
            modifier = modifier,
            onRetry = onRetry
        )
        else -> LazyColumn(
            state = listState,
            modifier = modifier.fillMaxSize().listTopFade(listState),
            contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            item(key = "new-title") { MusicTabTitle(stringResource(R.string.music_tab_new), stringResource(R.string.music_new_subtitle)) }
            itemsIndexed(shelves, key = { index, shelf -> "${shelf.title}#$index" }) { _, shelf ->
                MusicLayoutShelf(shelf) { index -> onShelfItemClick(shelf, index) }
            }
        }
    }
}
