package com.nuvio.tv.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.nuvio.tv.R
import com.nuvio.tv.core.util.knownText
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.listTopFade

/** The Discover tab: your mixes as large tiles, then new releases by artists you play and artists close to them ([MusicCurator]). */
@Composable
internal fun MusicDiscoverScreen(
    curation: MusicCuration,
    loading: Boolean,
    onPlayMix: (MusicCuratedMix) -> Unit,
    onOpenRelease: (MusicRelease) -> Unit,
    onOpenArtist: (MusicRelatedArtist) -> Unit,
    modifier: Modifier = Modifier
) {
    val mixes = listOfNotNull(curation.discoverWeekly) + curation.dailyMixes
    val listState = rememberLazyListState()
    val columns = if (rememberIsMobileView()) 1 else 3
    when {
        mixes.isEmpty() && curation.releaseRadar.isEmpty() && curation.fansAlsoLike.isEmpty() ->
            if (loading) MusicLoading(modifier.fillMaxSize()) else MusicEmptyState(
                title = stringResource(R.string.music_discover_learning),
                message = stringResource(R.string.music_discover_subtitle),
                modifier = modifier
            )
        else -> LazyColumn(
            state = listState,
            modifier = modifier.fillMaxSize().listTopFade(listState),
            contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            item(key = "discover-title") { MusicTabTitle(stringResource(R.string.music_tab_discover), stringResource(R.string.music_discover_subtitle)) }
            if (mixes.isNotEmpty()) item(key = "mixes") {
                MusicTileGrid(mixes, columns, gap = 14) { _, mix, width ->
                    MusicMixTile(
                        title = knownText(mix.name),
                        subtitle = mix.artists.take(3).joinToString(" · "),
                        imageUrl = mix.tracks.firstOrNull()?.thumbnailUrl,
                        modifier = width,
                        onClick = { onPlayMix(mix) }
                    )
                }
            }
            if (curation.releaseRadar.isNotEmpty()) item(key = "release-radar") {
                MusicShelfRow(
                    HomeShelf(
                        title = stringResource(R.string.music_discover_radar),
                        subtitle = stringResource(R.string.music_discover_radar_sub),
                        items = curation.releaseRadar.map { release ->
                            ShelfItem(
                                title = release.title,
                                subtitle = listOfNotNull(release.artist, release.year?.toString()).joinToString(" · "),
                                thumbnailUrl = release.thumbnailUrl,
                                videoId = release.videoId,
                                browseId = release.browseId
                            )
                        }
                    ),
                    onItemClick = { _, index -> onOpenRelease(curation.releaseRadar[index]) }
                )
            }
            if (curation.fansAlsoLike.isNotEmpty()) item(key = "fans-also-like") {
                val artistLabel = stringResource(R.string.music_p2_artist)
                MusicShelfRow(
                    HomeShelf(
                        title = stringResource(R.string.music_discover_fans),
                        subtitle = stringResource(R.string.music_discover_fans_sub),
                        items = curation.fansAlsoLike.map { artist ->
                            ShelfItem(title = artist.name, subtitle = artistLabel, thumbnailUrl = artist.thumbnailUrl, videoId = null, browseId = artist.browseId)
                        }
                    ),
                    onItemClick = { _, index -> onOpenArtist(curation.fansAlsoLike[index]) }
                )
            }
        }
    }
}
