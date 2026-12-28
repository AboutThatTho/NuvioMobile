package com.nuvio.tv.mobile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.ChapterLine
import com.nuvio.tv.youtube.CommentsOrder
import com.nuvio.tv.youtube.IconAction
import com.nuvio.tv.youtube.NuTubeChatBody
import com.nuvio.tv.youtube.NuTubeCommentsBody
import com.nuvio.tv.youtube.NuTubeQueueMenu
import com.nuvio.tv.youtube.SubscribeButton
import com.nuvio.tv.youtube.YouTubePlayerViewModel
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtKind
import com.nuvio.tv.youtube.YtPlayerState
import com.nuvio.tv.youtube.sendChat
import com.nuvio.tv.youtube.startChat
import com.nuvio.tv.youtube.stopChat
import com.nuvio.tv.youtube.toItem

private enum class NuTubePart(val label: Int) {
    CHAT(R.string.nutube_live_chat), COMMENTS(R.string.nutube_comments), CHAPTERS(R.string.player_chapters), NEXT(R.string.playback_section_up_next)
}

/** The nuTube video on the TV, looked up here with this phone's own nuTube account: its comments first (a live one's chat), its chapters and what comes next. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.TvNuTubePage(tv: PhoneTvState, send: (PhoneSays) -> Unit, viewModel: YouTubePlayerViewModel) {
    val id = tv.now.nuTube
    val loaded by viewModel.state.collectAsState()
    // Until this video's details are in, not those of the one before.
    val state = if (loaded.info == null || loaded.info?.videoId == id) loaded else YtPlayerState(loading = true)
    val info = state.info
    LaunchedEffect(id) { viewModel.load(id) }
    LaunchedEffect(info?.videoId) {
        if (info == null) return@LaunchedEffect
        if (state.comments.isEmpty() && info.liveChatKey == null) viewModel.loadComments()
        viewModel.loadRelated()
    }
    DisposableEffect(info?.liveChatKey) {
        if (info?.liveChatKey != null) viewModel.startChat()
        onDispose { viewModel.stopChat() }
    }
    val parts = listOfNotNull(
        if (info?.liveChatKey != null) NuTubePart.CHAT else NuTubePart.COMMENTS, NuTubePart.CHAPTERS.takeIf { !info?.chapters.isNullOrEmpty() }, NuTubePart.NEXT
    )
    var picked by remember(id) { mutableStateOf<NuTubePart?>(null) }
    val part = picked?.takeIf { it in parts } ?: parts.first()
    // Over the keyboard there is only room for the comments.
    val typing = WindowInsets.isImeVisible
    val seek = { to: Long -> send(PhoneSays.Seek(to)) }
    TvPageParts(
        head = {
            if (!typing) {
                TvTitle(info?.title?.takeIf { it.isNotBlank() } ?: tv.now.title, listOfNotNull(info?.author, info?.viewCount).joinToString("  "), Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg))
                TvTransport(tv, send)
            }
        }
    ) {
        if (!typing) Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.xs), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            parts.forEach { NuvioSubTab(stringResource(it.label), it == part, { picked = it }, lift = false) }
        }
        when (part) {
            NuTubePart.CHAT -> {
                val lines by viewModel.chat.collectAsState()
                NuTubeChatBody(lines, state.posting, viewModel::sendChat)
            }
            NuTubePart.COMMENTS -> NuTubeCommentsBody(viewModel, state, seek) {
                Column {
                    if (info != null) VideoButtons(state, viewModel)
                    CommentsOrder(state, viewModel::loadComments)
                }
            }
            NuTubePart.CHAPTERS -> Chapters(state, rememberTvPosition(tv), seek)
            NuTubePart.NEXT -> Next(tv, state, send)
        }
    }
}

/** Subscribe, like and dislike, as you on this phone. */
@Composable
private fun VideoButtons(state: YtPlayerState, viewModel: YouTubePlayerViewModel) = Row(
    Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.sm), Arrangement.SpaceBetween, Alignment.CenterVertically
) {
    val info = state.info ?: return@Row
    SubscribeButton(info.subscribed, viewModel::toggleSubscribe)
    Row {
        IconAction(
            if (info.liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, stringResource(if (info.liked) R.string.nutube_label_unlike else R.string.nutube_label_like),
            viewModel::toggleLike, on = info.liked
        )
        IconAction(
            if (info.disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, stringResource(if (info.disliked) R.string.nutube_label_undislike else R.string.nutube_label_dislike),
            viewModel::toggleDislike, on = info.disliked
        )
    }
}

@Composable
private fun Chapters(state: YtPlayerState, atMs: Long, onSeekTo: (Long) -> Unit) {
    val info = state.info ?: return
    val on = info.chapters.indexOfLast { it.second <= atMs }
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(on.coerceAtLeast(0)), PaddingValues(vertical = NuvioTheme.spacing.xs)) {
        itemsIndexed(info.chapters) { index, (title, startMs) ->
            ChapterLine(title, startMs, info.chapterThumbnails[startMs], index == on, Modifier.padding(horizontal = NuvioTheme.spacing.lg)) { onSeekTo(startMs) }
        }
    }
}

/** The TV's queue and the rest of its playlist, then related videos. A tap plays one on the TV. */
@Composable
private fun Next(tv: PhoneTvState, state: YtPlayerState, send: (PhoneSays) -> Unit) {
    val waiting = remember(tv.now.videos) { tv.now.videos.map { it.toItem() } }
    val related = remember(state.related, waiting) { state.related.filter { r -> r.kind == YtKind.VIDEO && waiting.none { it.videoId == r.videoId } } }
    var menuFor by remember { mutableStateOf<YtItem?>(null) }
    menuFor?.let { NuTubeQueueMenu(it) { menuFor = null } }
    val line = @Composable { item: YtItem ->
        SmallVideo(
            item, Modifier.padding(horizontal = NuvioTheme.spacing.lg),
            onPlay = { send(PhoneSays.Play(PlayOnTvRequest(PlayOnTvRequest.Kind.NUTUBE, item.videoId.orEmpty(), item.title))) }, onMenu = { menuFor = item }
        )
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)) {
        items(waiting) { line(it) }
        if (related.isNotEmpty()) {
            item { NuvioSectionHeading(stringResource(R.string.nutube_related_videos), Modifier.padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm), small = true) }
            items(related) { line(it) }
        }
        if (state.relatedLoading) item { Box(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.lg), Alignment.Center) { LoadingIndicator() } }
        if (waiting.isEmpty() && related.isEmpty() && !state.relatedLoading && !state.loading) item {
            Text(stringResource(R.string.cloud_library_empty_title), Modifier.padding(NuvioTheme.spacing.lg), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        }
    }
}
