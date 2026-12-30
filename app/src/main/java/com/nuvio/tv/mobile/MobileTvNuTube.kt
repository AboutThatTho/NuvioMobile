package com.nuvio.tv.mobile

import com.nuvio.tv.ui.components.NuvioActionButton
import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.core.tvlink.QueuePlace
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.ChapterLine
import com.nuvio.tv.youtube.IconAction
import com.nuvio.tv.youtube.NuTubeChatBody
import com.nuvio.tv.youtube.NuTubeCommentsBody
import com.nuvio.tv.youtube.NuTubeQueue
import com.nuvio.tv.youtube.NuTubeQueueMenu
import com.nuvio.tv.youtube.SubscribeButton
import com.nuvio.tv.youtube.YouTubePlayerViewModel
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtKind
import com.nuvio.tv.youtube.YtPlayerState
import com.nuvio.tv.youtube.sendChat
import com.nuvio.tv.youtube.startChat
import com.nuvio.tv.youtube.stopChat
import com.nuvio.tv.youtube.rememberNuTubeQueue
import com.nuvio.tv.youtube.toItem
import com.nuvio.tv.youtube.toWaiting

private enum class NuTubePart(val label: Int) {
    CHAT(R.string.nutube_live_chat), COMMENTS(R.string.nutube_comments), CHAPTERS(R.string.player_chapters), NEXT(R.string.playback_section_up_next)
}

/** The nuTube video on the TV, looked up here with this phone's own nuTube account: its comments first (a live one's chat), its chapters and what comes next. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.TvNuTubePage(tv: PhoneTvState, send: (PhoneSays) -> Unit, viewModel: YouTubePlayerViewModel, browse: @Composable () -> YouTubeViewModel) {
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
    val context = LocalContext.current
    LaunchedEffect(state.message) { state.message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    // Stays open while the TV goes on to another video.
    var channel by remember { mutableStateOf<ShownChannel?>(null) }
    channel?.let { return TvChannelPage(it, browse(), send) { channel = null } }
    TvPageParts(
        head = {
            if (!typing) {
                val open = info?.channelId?.let { id -> { channel = ShownChannel(id, info.author, info.authorImage, info.subscribers) } }
                Row(
                    Modifier.fillMaxWidth().then(open?.let { Modifier.clickable(onClickLabel = stringResource(R.string.nutube_open_channel), role = Role.Button, onClick = it) } ?: Modifier)
                        .padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.xs),
                    Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically
                ) {
                    if (info != null) ChannelPicture(info.authorImage, info.author, 48.dp)
                    TvTitle(info?.title?.takeIf { it.isNotBlank() } ?: tv.now.title, listOfNotNull(info?.author, info?.viewCount).joinToString("  "), Modifier.weight(1f), large = true)
                }
                TvTransport(tv, send)
                if (info != null) VideoButtons(state, viewModel)
            }
        }
    ) {
        if (info == null && !state.loading) return@TvPageParts TvPageFailed(stringResource(R.string.nutube_details_failed), viewModel::retry)
        if (!typing) Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = NuvioTheme.spacing.lg), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            parts.forEach { TvChip(stringResource(it.label), it == part) { picked = it } }
        }
        when (part) {
            NuTubePart.CHAT -> {
                val lines by viewModel.chat.collectAsState()
                NuTubeChatBody(lines, state.posting, viewModel::sendChat)
            }
            // What a button did is said in a toast, not over the box to write in.
            NuTubePart.COMMENTS -> NuTubeCommentsBody(viewModel, if (state.comments.isEmpty()) state else state.copy(message = null), seek)
            NuTubePart.CHAPTERS -> Chapters(state, rememberTvPosition(tv), seek)
            NuTubePart.NEXT -> Next(tv, state, send)
        }
    }
}

/** Subscribe, like and dislike, as you on this phone. */
@Composable
private fun VideoButtons(state: YtPlayerState, viewModel: YouTubePlayerViewModel) = Row(
    Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.sm), Arrangement.SpaceBetween, Alignment.CenterVertically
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

/** The TV's queue and the rest of its playlist, then related videos. A tap plays one on the TV, its button puts it in the queue or takes it off. */
@Composable
private fun Next(tv: PhoneTvState, state: YtPlayerState, send: (PhoneSays) -> Unit) {
    val waiting = remember(tv.now.videos) { tv.now.videos.map { it.toItem() } }
    val related = remember(state.related, waiting) { state.related.filter { r -> r.kind == YtKind.VIDEO && waiting.none { it.videoId == r.videoId } } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)) {
        items(waiting) { TvVideoLine(it, send) }
        if (related.isNotEmpty()) {
            item { NuvioSectionHeading(stringResource(R.string.nutube_related_videos), Modifier.padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm), small = true) }
            items(related) { TvVideoLine(it, send) }
        }
        if (state.relatedLoading) item { Box(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.lg), Alignment.Center) { LoadingIndicator() } }
        if (waiting.isEmpty() && related.isEmpty() && !state.relatedLoading && !state.loading) item { NothingHere() }
    }
}

@Composable
internal fun NothingHere() =
    Text(stringResource(R.string.cloud_library_empty_title), Modifier.padding(NuvioTheme.spacing.lg), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)

/** What a page is about didn't come: [message], and a button to ask again. */
@Composable
internal fun TvPageFailed(message: String, onRetry: () -> Unit) = Column(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.lg), Arrangement.spacedBy(NuvioTheme.spacing.md)) {
    Text(message, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
    NuvioActionButton(stringResource(R.string.nutube_try_again), onRetry, lift = false)
}

/** A video to play on the TV, or with its button, after what plays there now. Holding it has the same and Play Next. */
@Composable
internal fun TvVideoLine(item: YtItem, send: (PhoneSays) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    if (menu) NuTubeQueueMenu(item) { menu = false }
    val queued = rememberNuTubeQueue().any { it.videoId == item.videoId }
    SmallVideo(
        item, Modifier.padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.xs),
        onPlay = { send(PhoneSays.Play(PlayOnTvRequest(PlayOnTvRequest.Kind.NUTUBE, item.videoId.orEmpty(), item.title))) }, onMenu = { menu = true }
    ) {
        if (queued) TapButton(Icons.Default.Close, stringResource(R.string.nutube_queue_remove)) { send(PhoneSays.Video(item.toWaiting(), QueuePlace.OUT)) }
        else if (NuTubeQueue.canHold(item)) TapButton(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.nutube_queue_add)) { send(PhoneSays.Video(item.toWaiting(), QueuePlace.LAST)) }
    }
}
