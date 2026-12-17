package com.nuvio.tv.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfLayout
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/** New (Revived's New page): new albums and singles, then the charts. Same data as the old Explore tab. */
@Composable
internal fun MusicNewScreen(
    state: MusicExploreState,
    onShelfItemClick: (HomeShelf, Int) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shelves = state.releases + state.charts
    when {
        state.extrasLoading && shelves.isEmpty() -> MusicLoading(modifier.fillMaxSize())
        shelves.isEmpty() && state.error != null -> MusicErrorState(state.error, onRetry, modifier)
        shelves.isEmpty() -> MusicEmptyState(
            title = stringResource(R.string.music_p2_no_music_yet),
            message = stringResource(R.string.music_p2_the_music_service_didn_t),
            modifier = modifier
        )
        else -> LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            item(key = "new-header") {
                MusicPageHeader(
                    title = stringResource(R.string.music_tab_new),
                    subtitle = stringResource(R.string.music_new_subtitle)
                )
            }
            itemsIndexed(shelves, key = { index, shelf -> "new#${shelf.title}#$index" }) { _, shelf ->
                MusicLayoutShelf(shelf = shelf, onItemClick = { index -> onShelfItemClick(shelf, index) })
            }
        }
    }
}

/**
 * A shelf drawn the way its content suits: songs as the two-column compact list, everything else (albums, playlists,
 * music videos in wide cards) as a row of cards.
 */
@Composable
internal fun MusicLayoutShelf(shelf: HomeShelf, onItemClick: (Int) -> Unit) {
    val songs = shelf.layout == ShelfLayout.LIST ||
        shelf.items.all { it.videoId != null && it.browseId == null && !it.isVideo }
    if (songs) {
        MusicCompactGrid(
            title = shelf.title,
            subtitle = shelf.subtitle.withoutMusicServiceBrand(),
            items = shelf.items,
            onClick = onItemClick
        )
    } else {
        MusicShelfRow(shelf = shelf, onItemClick = { _, index -> onItemClick(index) })
    }
}

/** A quiet line under a page while more of it loads. */
@Composable
internal fun MusicLoadingLine(text: String) {
    Text(
        text = text,
        style = NuvioTheme.textStyles.metadata,
        color = MusicLook.textSecondary,
        modifier = Modifier.padding(horizontal = 26.dp)
    )
}
