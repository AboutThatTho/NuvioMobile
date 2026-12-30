package com.nuvio.tv.mobile

import com.nuvio.tv.youtube.retryPage
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.theme.NuvioTheme
import com.liskovsoft.youtubeapi.community.ChannelTab
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtKind
import com.nuvio.tv.youtube.YtUiState
import com.nuvio.tv.youtube.loadMore
import com.nuvio.tv.youtube.openChannel
import com.nuvio.tv.youtube.selectChannelTab

internal data class ShownChannel(val id: String, val name: String, val picture: String?, val subscribers: String?)

/** The channel of the video on the TV: its newest videos, to play there or to queue after that video. */
@Composable
internal fun ColumnScope.TvChannelPage(channel: ShownChannel, viewModel: YouTubeViewModel, send: (PhoneSays) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val state by viewModel.state.collectAsState()
    LaunchedEffect(channel.id) { if (viewModel.state.value.channel?.id != channel.id) viewModel.openChannel(channel.id, channel.name, channel.picture) }
    val page = state.channel?.takeIf { it.id == channel.id }
    // Its front page has only some of them; the tab goes on to the first one ever made.
    val all = page?.tabs?.firstOrNull { it.kind == ChannelTab.Kind.VIDEOS }
    LaunchedEffect(all) { if (all != null) viewModel.selectChannelTab(all) }
    val shown = remember(state, channel.id) { if (page == null) emptyList() else channelVideos(state) }
    // The front page's stay until the tab has some, and are asked for when it has none.
    var front by remember(channel.id) { mutableStateOf(emptyList<YtItem>()) }
    val onFront = page != null && page.tab == null
    LaunchedEffect(onFront, shown) { if (onFront && shown.isNotEmpty()) front = shown }
    val videos = shown.ifEmpty { front }
    var askedFront by remember(channel.id) { mutableStateOf(false) }
    LaunchedEffect(page?.tab, state.loading, videos.isEmpty()) {
        if (page?.tab != null && !state.loading && state.error == null && videos.isEmpty() && !askedFront) { askedFront = true; viewModel.selectChannelTab(null) }
    }
    Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.sm, end = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.sm), Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically) {
        TapButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), onClick = onClose)
        ChannelPicture(channel.picture ?: page?.avatar, channel.name, 48.dp)
        TvTitle(channel.name, page?.factsLine ?: channel.subscribers.orEmpty(), Modifier.weight(1f), large = true, underLines = 2)
    }
    val list = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { list.layoutInfo.run { (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - NEAR_END } } }
    LaunchedEffect(nearEnd, videos.size) { if (nearEnd && page?.tab != null && state.canLoadMore) viewModel.loadMore() }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(vertical = NuvioTheme.spacing.xs)) {
        items(videos) { TvVideoLine(it, send) }
        if (page == null || state.loading || state.loadingMore) item { Box(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.lg), Alignment.Center) { LoadingIndicator() } }
        else if (videos.isEmpty()) item { state.error?.let { TvPageFailed(it, viewModel::retryPage) } ?: NothingHere() }
    }
}

/** What there is to play of a channel's page, without its Shorts; the front page's while its Videos tab loads. */
internal fun channelVideos(state: YtUiState): List<YtItem> =
    state.grid.ifEmpty { (state.channel?.homeRows ?: state.rows).flatMap { it.items } }.filter { it.kind == YtKind.VIDEO && it.videoId != null && !it.isShorts }.distinctBy { it.videoId }

private const val NEAR_END = 6
