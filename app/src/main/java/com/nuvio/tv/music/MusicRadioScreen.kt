package com.nuvio.tv.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R

private const val MIX_COLUMNS = 3
private const val MIX_TILES = 6

/**
 * Radio (Revived's Radio page): the listener's mixes as large tiles, then Release Radar and artists fans also like.
 * Built by [MusicCurator] from local history, as the old Discover tab was.
 */
@Composable
internal fun MusicRadioScreen(
    curation: MusicCuration,
    loading: Boolean,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onOpenRelease: (MusicRelease) -> Unit,
    onOpenArtist: (MusicRelatedArtist) -> Unit,
    modifier: Modifier = Modifier
) {
    val mixes = listOfNotNull(curation.discoverWeekly) + curation.dailyMixes
    when {
        loading && curation.isEmpty -> MusicLoading(modifier.fillMaxSize())
        curation.isEmpty -> MusicEmptyState(
            title = stringResource(R.string.music_discover_learning),
            message = stringResource(R.string.music_discover_empty),
            modifier = modifier
        )
        else -> LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            item(key = "radio-header") {
                MusicPageHeader(
                    title = stringResource(R.string.music_tab_radio),
                    subtitle = stringResource(R.string.music_radio_subtitle)
                )
            }
            if (mixes.isNotEmpty()) {
                item(key = "radio-mixes") {
                    MixTiles(mixes = mixes.take(MIX_TILES), onPlay = { mix -> onPlaySongs(mix.tracks, 0) })
                }
            }
            if (curation.releaseRadar.isNotEmpty()) {
                item(key = "radio-release-radar") {
                    CardRow(
                        title = stringResource(R.string.music_discover_radar),
                        subtitle = stringResource(R.string.music_discover_radar_sub),
                        items = curation.releaseRadar.map { release ->
                            ShelfItem(
                                title = release.title,
                                subtitle = listOfNotNull(release.artist, release.year?.toString()).joinToString(" · "),
                                thumbnailUrl = release.thumbnailUrl,
                                videoId = release.videoId,
                                browseId = release.browseId,
                                isVideo = false
                            )
                        },
                        onClick = { index -> onOpenRelease(curation.releaseRadar[index]) }
                    )
                }
            }
            if (curation.fansAlsoLike.isNotEmpty()) {
                item(key = "radio-fans") {
                    val artistLabel = stringResource(R.string.music_p2_artist)
                    CardRow(
                        title = stringResource(R.string.music_discover_fans),
                        subtitle = stringResource(R.string.music_discover_fans_sub),
                        items = curation.fansAlsoLike.map { artist ->
                            ShelfItem(
                                title = artist.name,
                                subtitle = artistLabel,
                                thumbnailUrl = artist.thumbnailUrl,
                                videoId = null,
                                browseId = artist.browseId,
                                isVideo = false
                            )
                        },
                        onClick = { index -> onOpenArtist(curation.fansAlsoLike[index]) }
                    )
                }
            }
            if (loading) {
                item(key = "radio-building") { MusicLoadingLine(stringResource(R.string.music_home_building)) }
            }
        }
    }
}

@Composable
private fun MixTiles(mixes: List<MusicCuratedMix>, onPlay: (MusicCuratedMix) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(title = stringResource(R.string.music_radio_your_mixes))
        Spacer(Modifier.height(10.dp))
        Column(Modifier.padding(horizontal = 26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            mixes.chunked(MIX_COLUMNS).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { mix ->
                        MusicMixTile(
                            title = mix.name,
                            subtitle = mix.artists.take(3).joinToString(" · "),
                            imageUrl = mix.tracks.firstOrNull()?.thumbnailUrl,
                            modifier = Modifier.weight(1f),
                            onClick = { onPlay(mix) }
                        )
                    }
                    repeat(MIX_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CardRow(title: String, subtitle: String, items: List<ShelfItem>, onClick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(title = title, subtitle = subtitle)
        Spacer(Modifier.height(10.dp))
        val first = remember { FocusRequester() }
        LazyRow(
            modifier = Modifier.musicRowEntry(first),
            contentPadding = PaddingValues(horizontal = 27.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(items, key = { index, item -> "${item.browseId ?: item.title}#$index" }) { index, item ->
                MusicCard(item = item, modifier = Modifier.musicFirstTile(first, index), onClick = { onClick(index) })
            }
        }
    }
}
