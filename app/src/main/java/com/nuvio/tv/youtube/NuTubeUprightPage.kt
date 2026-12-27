package com.nuvio.tv.youtube

import android.content.Context
import android.content.Intent
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.components.skinCard
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.mobile.mobileHold
import com.nuvio.tv.ui.components.FocusMarqueeText
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

/** What the buttons and cards under the upright video do. */
class NuTubeUprightActions(
    val onLoadRelated: () -> Unit,
    val onLoadComments: () -> Unit,
    val onChannel: () -> Unit,
    val onSubscribe: () -> Unit,
    val onLike: () -> Unit,
    val onDislike: () -> Unit,
    val onComments: () -> Unit,
    val onChat: () -> Unit,
    val onSave: () -> Unit,
    /** Null when the video can't be downloaded (live). */
    val onDownload: (() -> Unit)?,
    val onSeekTo: (Long) -> Unit,
    val onPlay: (YtItem) -> Unit,
    val onOpenChannel: (channelId: String, name: String) -> Unit,
)

/**
 * The page under an upright nuTube video on a phone, as in the YouTube app: the title, one line of
 * facts, the channel and the video's buttons, a stream's live [chat], its comments and chapters, then related videos. [fallbackTitle] shows until the details load.
 */
@Composable
fun NuTubeUprightPage(state: YtPlayerState, fallbackTitle: String, actions: NuTubeUprightActions, chat: () -> List<YtChatLine> = { emptyList() }) {
    val info = state.info
    LaunchedEffect(info?.videoId) { if (info != null) actions.onLoadRelated() }
    LaunchedEffect(info?.videoId, info?.commentsKey) { if (info?.commentsKey != null) actions.onLoadComments() }
    val edge = NuvioTheme.spacing.lg
    val queued = rememberNuTubeQueue()
    var menuFor by remember { mutableStateOf<YtItem?>(null) }
    menuFor?.let { NuTubeQueueMenu(it) { menuFor = null } }
    LazyColumn(
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(vertical = edge),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
    ) {
        item(key = "title") { TitleBlock(info, fallbackTitle, actions.onSeekTo, Modifier.padding(horizontal = edge)) }
        if (info != null) {
            // The last icon, not the room round it, ends at the page's edge.
            item(key = "buttons") { ButtonsLine(info, actions, Modifier.padding(start = edge, end = NuvioTheme.spacing.xs)) }
            if (info.liveChatKey != null) item(key = "chat") {
                NuTubeChatCard(chat().lastOrNull(), actions.onChat, Modifier.padding(horizontal = edge))
            }
            // The only way to the comments, so it's there before the first ones are, and when they couldn't be loaded.
            if (info.commentsKey != null && info.liveChatKey == null) item(key = "comments") {
                NuTubeCommentsCard(info.commentCount, state.comments, state.commentsLoading, actions.onComments, Modifier.padding(horizontal = edge))
            }
            if (info.chapters.isNotEmpty()) {
                item(key = "chapters") { Chapters(info, actions.onSeekTo, edge) }
            }
        }
        if (queued.isNotEmpty()) {
            item(key = "queue") { Heading(stringResource(R.string.iptv_od_queue), Modifier.padding(horizontal = edge)) }
            items(queued) { item -> RelatedLine(item, actions, { menuFor = item }, Modifier.padding(horizontal = edge)) }
        }
        if (state.related.isNotEmpty()) {
            item(key = "related") { Heading(stringResource(R.string.nutube_related_videos), Modifier.padding(horizontal = edge)) }
            items(state.related) { item -> RelatedLine(item, actions, { menuFor = item }.takeIf { NuTubeQueue.canHold(item) }, Modifier.padding(horizontal = edge)) }
        }
        // The details couldn't be loaded: without this the page under the video was blank.
        state.message?.takeIf { info == null && !state.loading }?.let { message ->
            item(key = "message") {
                Text(message, Modifier.padding(horizontal = edge), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
            }
        }
        if (state.loading || state.relatedLoading) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(edge), Alignment.Center) { LoadingIndicator() }
            }
        }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) = NuvioSectionHeading(text, modifier, small = true)

/**
 * The title on one line, which slides by when it's too long, and one line of facts under it. A tap opens the whole title,
 * the rest of the facts and the description; another closes them.
 */
@Composable
private fun TitleBlock(info: YtVideoInfo?, fallbackTitle: String, onSeekTo: (Long) -> Unit, modifier: Modifier) {
    var open by remember(info?.videoId) { mutableStateOf(false) }
    val title = info?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
    val titleStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    val colors = NuvioTheme.colors
    Column(
        modifier.fillMaxWidth().clickable(enabled = info != null, role = Role.Button) { open = !open },
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
    ) {
        if (!open) {
            FocusMarqueeText(title, focused = true, titleStyle, Modifier.fillMaxWidth(), colors.TextPrimary, fadeEnd = true)
            if (info != null) FactsLine(info)
        } else if (info != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                Text(title, Modifier.weight(1f), style = titleStyle, color = colors.TextPrimary)
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, tint = colors.TextSecondary)
            }
            val subscribers = info.subscribers?.let { subscriberCountOnly(it) }?.let { stringResource(R.string.nutube_channel_subscriber_count, it) }
            val likes = info.likeCount?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.nutube_n_likes, it) }
            listOf(listOfNotNull(info.author, subscribers), listOfNotNull(info.viewCount, likes, info.publishedDate)).forEach { facts ->
                val line = facts.filter { it.isNotBlank() }.joinToString("  ·  ")
                if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodyMedium, color = colors.TextSecondary)
            }
            info.description?.let {
                Text(
                    withTappableTimes(it, colors.Secondary, onSeekTo),
                    Modifier.padding(top = NuvioTheme.spacing.sm),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.TextSecondary,
                )
            }
        }
    }
}

/** Who made it, its views, how long ago, and "More", which always shows whole. */
@Composable
private fun FactsLine(info: YtVideoInfo) = Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
    val colors = NuvioTheme.colors
    val style = MaterialTheme.typography.bodySmall
    val facts = buildAnnotatedString {
        withStyle(SpanStyle(color = colors.TextPrimary, fontWeight = FontWeight.Medium)) { append(info.author) }
        listOfNotNull(info.viewCount, info.publishedAgo ?: info.publishedDate).forEach { append("  $it") }
    }
    Text(facts, Modifier.weight(1f, fill = false), style = style, color = colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(stringResource(R.string.mobile_more), style = style, fontWeight = FontWeight.Medium, color = colors.TextPrimary, maxLines = 1)
}

/** The channel's picture and Subscribe, then the video's buttons; these go to a line of their own where they don't fit beside it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ButtonsLine(info: YtVideoInfo, actions: NuTubeUprightActions, modifier: Modifier) {
    val context = LocalContext.current
    var more by remember(info.videoId) { mutableStateOf(false) }
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(PICTURE_SIZE).clip(CircleShape)
                    .clickable(role = Role.Button, enabled = info.channelId != null, onClick = actions.onChannel),
            ) {
                val picture = Modifier.fillMaxSize()
                if (info.authorImage != null) {
                    AsyncImage(info.authorImage, contentDescription = info.author, modifier = picture, contentScale = ContentScale.Crop)
                } else {
                    Icon(Icons.Default.AccountCircle, contentDescription = info.author, modifier = picture, tint = NuvioTheme.colors.TextSecondary)
                }
            }
            SubscribeButton(info.subscribed, actions.onSubscribe)
        }
        Row {
            IconAction(
                if (info.liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                stringResource(if (info.liked) R.string.nutube_label_unlike else R.string.nutube_label_like), actions.onLike, on = info.liked,
            )
            IconAction(
                if (info.disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                stringResource(if (info.disliked) R.string.nutube_label_undislike else R.string.nutube_label_dislike), actions.onDislike, on = info.disliked,
            )
            IconAction(Icons.Outlined.Share, stringResource(R.string.nutube_share), { shareVideo(context, info) })
            IconAction(Icons.Default.MoreHoriz, stringResource(R.string.mobile_more), { more = true })
        }
    }
    if (more) NuvioMenuDialog(title = info.title, onDismiss = { more = false }, suppressFirstKeyUp = false) {
        actions.onDownload?.let { NuvioMenuRow(stringResource(R.string.nutube_download), onClick = { more = false; it() }) }
        NuvioMenuRow(stringResource(R.string.nutube_save_to_playlist), onClick = { more = false; actions.onSave() })
    }
}

/** The phone's own share sheet, with the video's address. */
private fun shareVideo(context: Context, info: YtVideoInfo) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, info.title).putExtra(Intent.EXTRA_TEXT, "https://youtu.be/${info.videoId}")
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

@Composable
private fun SubscribeButton(subscribed: Boolean, onClick: () -> Unit) {
    val colors = NuvioTheme.colors
    Text(
        stringResource(if (subscribed) R.string.nutube_channel_subscribed else R.string.nutube_channel_subscribe),
        Modifier
            .skinCard(CircleShape, if (subscribed) colors.BackgroundCard else colors.Secondary)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
        style = MaterialTheme.typography.labelLarge,
        color = if (subscribed) colors.TextPrimary else colors.OnSecondary,
        maxLines = 1,
    )
}

/** One of the video's buttons: only its icon, in room enough for a finger. */
@Composable
private fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit, on: Boolean = false) {
    Box(Modifier.size(width = ACTION_WIDTH, height = NuvioTheme.spacing.xxxl).clip(CircleShape).clickable(role = Role.Button, onClick = onClick), Alignment.Center) {
        Icon(icon, contentDescription = label, tint = if (on) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextPrimary, modifier = Modifier.size(NuvioTheme.spacing.xl))
    }
}

@Composable
private fun Chapters(info: YtVideoInfo, onSeekTo: (Long) -> Unit, edge: androidx.compose.ui.unit.Dp) {
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        Heading(stringResource(R.string.nutube_chapters_label), Modifier.padding(horizontal = edge))
        LazyRow(
            contentPadding = PaddingValues(horizontal = edge),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
        ) {
            items(info.chapters) { (title, startMs) ->
                Column(
                    Modifier.fillParentMaxWidth(CHAPTER_WIDTH).clickable(role = Role.Button) { onSeekTo(startMs) },
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
                ) {
                    Picture(info.chapterThumbnails[startMs], formatChapterTime(startMs), Modifier.fillMaxWidth())
                    Text(
                        title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** A related video or channel: its picture on the left, what it is on the right. */
@Composable
private fun RelatedLine(item: YtItem, actions: NuTubeUprightActions, onHold: (() -> Unit)?, modifier: Modifier) {
    val channelId = item.channelId.takeIf { item.kind == YtKind.CHANNEL }
    Row(
        modifier.fillMaxWidth().mobileHold(onHold).clickable(role = Role.Button) { if (channelId != null) actions.onOpenChannel(channelId, item.title) else actions.onPlay(item) },
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
    ) {
        Picture(item.thumbnail, item.badge, Modifier.weight(RELATED_PICTURE))
        Column(Modifier.weight(1f - RELATED_PICTURE), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleSmall,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = listOfNotNull(item.author, item.meta, item.postTime).filter { it.isNotBlank() }.distinct().joinToString("  ·  ")
            if (detail.isNotBlank()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A 16:9 picture with the length or start time on its corner. */
@Composable
private fun Picture(url: String?, badge: String?, modifier: Modifier) {
    Box(modifier.aspectRatio(16f / 9f).skinCard(RoundedCornerShape(NuvioTheme.radii.md), NuvioTheme.colors.SurfaceVariant)) {
        if (!url.isNullOrBlank()) AsyncImage(url, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (!badge.isNullOrBlank()) {
            Text(
                badge,
                style = MaterialTheme.typography.labelSmall,
                color = NuvioTheme.colors.TextPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(NuvioTheme.spacing.xs)
                    .clip(RoundedCornerShape(NuvioTheme.radii.sm))
                    .background(NuvioTheme.colors.Background.copy(alpha = 0.8f))
                    .padding(horizontal = NuvioTheme.spacing.xs),
            )
        }
    }
}

/** How much of the screen's width a chapter card takes, and a related video's picture of its line. */
private const val CHAPTER_WIDTH = 0.42f
private const val RELATED_PICTURE = 0.42f

/** The channel's round picture, and the room of each icon: four of them fit beside "Subscribed" on a 360 dp phone. */
private val PICTURE_SIZE = 40.dp
private val ACTION_WIDTH = 44.dp
