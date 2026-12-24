package com.nuvio.tv.radio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicButton
import com.nuvio.tv.music.MusicCollectionCover
import com.nuvio.tv.music.MusicCollectionHeader
import com.nuvio.tv.music.MusicPageArt
import com.nuvio.tv.music.MusicPalette
import com.nuvio.tv.music.Show
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.youtube.focusSoon

/** One of your radio collections opened from Music's Library, laid out like a playlist. */
@Composable
internal fun RadioCollectionPage(
    collection: RadioCollection,
    onBack: () -> Unit,
    onPlayed: () -> Unit,
    pageArt: MusicPageArt,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val stations = collection.stations
    val tint = MusicPalette.accent
    val playFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    BackHandler(onBack = onBack)
    pageArt.Show(photo = null, tint = tint, list = listState)
    LaunchedEffect(Unit) { focusSoon(if (stations.isEmpty()) backFocus else playFocus) }
    LazyColumn(
        modifier.fillMaxSize().listTopFade(listState),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        item(key = "header") {
            MusicCollectionHeader(
                kind = stringResource(R.string.radio_nav_label),
                title = collection.name,
                line = pluralStringResource(R.plurals.radio_collection_station_count, stations.size, stations.size),
                description = "",
                glow = tint,
                onBack = onBack,
                backFocus = backFocus,
                cover = { size -> MusicCollectionCover(size, collection.name, url = null, icon = Icons.Filled.Radio, tint = tint) }
            ) {
                if (stations.isNotEmpty()) MusicButton(
                    stringResource(R.string.music_action_play),
                    onClick = { RadioPlayback.play(context, stations, 0); onPlayed() },
                    modifier = Modifier.focusRequester(playFocus),
                    icon = Icons.Filled.PlayArrow
                )
            }
        }
        itemsIndexed(stations, key = { _, s -> s.id }) { index, _ ->
            Box(Modifier.padding(horizontal = 26.dp)) { RadioStationRow(stations, index, onPlayed) }
        }
    }
}
