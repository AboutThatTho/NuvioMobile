package com.nuvio.tv.youtube

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.textBoxKeys

/*
 * A nuTube video's comments on an upright phone, as the YouTube app has them: a card under the video with the top ones,
 * and the sheet it opens, which rises from the bottom with every comment, their replies and a box to write in.
 */

/** A line of the sheet's list. */
internal sealed interface SheetLine {
    val key: String
    class Comment(override val key: String, val row: CommentRow) : SheetLine
    /** "More replies", or the wait for the first ones, at the end of [of]'s open thread. */
    class More(override val key: String, val of: YtComment, val loading: Boolean) : SheetLine
}

/** The comments with their open threads under them, as the sheet lists them. */
internal fun sheetLines(comments: List<YtComment>, threads: Map<String, YtThread>): List<SheetLine> = buildList {
    // One you just wrote has no id yet.
    val names = uniqueKeys(comments.map { it.id ?: "mine" }) // theme-check: ok: a list key
    comments.forEachIndexed { i, comment ->
        val name = names[i]
        val thread = comment.replyKey?.let(threads::get)
        val open = thread != null && (thread.loading || thread.replies.isNotEmpty())
        add(SheetLine.Comment(name, CommentRow(comment, if (open) CommentRow.Place.ABOVE_REPLIES else CommentRow.Place.COMMENT)))
        if (thread == null || !open) return@forEachIndexed
        val more = thread.loading || thread.nextKey != null
        thread.replies.forEachIndexed { r, reply ->
            val last = r == thread.replies.lastIndex && !more
            add(SheetLine.Comment("$name $r", CommentRow(reply, if (last) CommentRow.Place.LAST_REPLY else CommentRow.Place.REPLY)))
        }
        if (more) add(SheetLine.More("$name more", comment, thread.loading))
    }
}

/** The sheet itself. It fills the room under an upright video; over a Short it leaves the top of it in sight. */
@Composable
internal fun BoxScope.NuTubeCommentsSheet(viewModel: YouTubePlayerViewModel, state: YtPlayerState, onClose: () -> Unit, onSeekTo: (Long) -> Unit) {
    // Opened before the video's details were in: its comments follow them.
    LaunchedEffect(state.info?.videoId) { if (state.info != null) viewModel.loadComments() }
    NuTubeRisingSheet(onClose) {
        val shut = close
        SheetHeader(state, viewModel::loadComments, shut, handle)
        NuTubeCommentsBody(viewModel, state, onSeekTo = { onSeekTo(it); shut() }, pullsSheet)
    }
}

/** The comments with their replies, and the box to write in under them. [onTop] goes above the first one and scrolls with them. */
@Composable
internal fun ColumnScope.NuTubeCommentsBody(
    viewModel: YouTubePlayerViewModel, state: YtPlayerState, onSeekTo: (Long) -> Unit, listModifier: Modifier = Modifier, onTop: (@Composable () -> Unit)? = null
) {
    var answering by remember { mutableStateOf<YtComment?>(null) }
    var menuFor by remember { mutableStateOf<YtComment?>(null) }
    Box(Modifier.weight(1f).fillMaxWidth().then(listModifier)) {
        val list = rememberLazyListState()
        val lines = remember(state.comments, state.threads) { sheetLines(state.comments, state.threads) }
        val more by rememberUpdatedState(state.canLoadMoreComments)
        LaunchedEffect(list, lines.size) {
            snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= lines.size - NEAR_END }
                .collect { near -> if (near && more) viewModel.loadMoreComments() }
        }
        LazyColumn(Modifier.fillMaxSize().listTopFade(list), list, contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs)) {
            onTop?.let { item("top") { it() } }
            items(lines, key = { it.key }, contentType = { it::class }) { line ->
                when (line) {
                    is SheetLine.More -> MoreRepliesRow(line.loading) { viewModel.loadMoreOfThread(line.of) }
                    is SheetLine.Comment -> {
                        val comment = line.row.comment
                        CommentItemRow(
                            line.row, selected = false, onTime = onSeekTo,
                            taps = CommentTaps(
                                onLike = { viewModel.toggleCommentLike(comment) },
                                onDislike = { viewModel.toggleCommentDislike(comment) },
                                onReply = if (comment.id != null) ({ answering = comment }) else null,
                                onMenu = { menuFor = comment },
                                onThread = { viewModel.toggleThread(comment) }
                            )
                        )
                    }
                }
            }
            if (state.commentsLoading || state.loading) item("loading") {
                Box(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.xl), Alignment.Center) { LoadingIndicator() }
            }
        }
        if (state.comments.isEmpty() && !state.commentsLoading && !state.loading && state.message == null) {
            Text(stringResource(R.string.nutube_no_comments), Modifier.align(Alignment.Center), color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
        }
    }
    state.message?.let {
        Text(
            it, style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary,
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.xs)
        )
    }
    // With comments off there is nothing to write under.
    if (state.info?.commentsKey != null) WriteBox(stringResource(R.string.nutube_comment_write), state.posting, answering, { answering = null }) { words, done ->
        viewModel.postComment(words, answering, done)
    }
    menuFor?.let { comment ->
        val context = LocalContext.current
        NuvioMenuDialog(title = comment.author, onDismiss = { menuFor = null }) {
            NuvioMenuRow(stringResource(R.string.nutube_comment_copy), onClick = {
                runCatching { context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(comment.author, comment.text)) }
                menuFor = null
            })
            if (comment.id != null) NuvioMenuRow(stringResource(R.string.nutube_comment_reply), onClick = { answering = comment; menuFor = null })
        }
    }
}

/** "Comments" with how many there are, and Top or Newest. */
@Composable
private fun SheetHeader(state: YtPlayerState, onSort: (Boolean) -> Unit, onClose: () -> Unit, modifier: Modifier) = Column(modifier.fillMaxWidth()) {
    SheetTitle(stringResource(R.string.nutube_comments), state.info?.commentCount, onClose)
    CommentsOrder(state, onSort)
}

@Composable
internal fun CommentsOrder(state: YtPlayerState, onSort: (Boolean) -> Unit) {
    if (state.info?.newestCommentsKey != null) Box(Modifier.padding(horizontal = NuvioTheme.spacing.lg)) {
        CommentsSortBar(state.commentsSort, focused = false) { onSort(it == 1) }
    }
}

/** The box at the bottom, saying [hint] while empty: a comment, the reply to [answering], or a chat message. What was typed stays until YouTube took it. */
@Composable
internal fun WriteBox(
    hint: String, posting: Boolean, answering: YtComment? = null, onStopAnswering: () -> Unit = {},
    maxLength: Int = Int.MAX_VALUE, onPost: (String, done: () -> Unit) -> Unit
) {
    var words by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(answering) {
        val to = answering ?: return@LaunchedEffect
        if (words.text.isBlank() || words.text.startsWith("@")) replyStart(to).let { words = TextFieldValue(it, TextRange(it.length)) }
        runCatching { focus.requestFocus() }
        keyboard?.show() // The box may have the focus already, with the keyboard put away
    }
    Column(Modifier.fillMaxWidth().background(NuvioTheme.colors.BackgroundElevated)) {
        if (answering != null) Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.nutube_comment_replying, answering.author), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Box(Modifier.size(40.dp).clickable(role = Role.Button) { words = TextFieldValue(); onStopAnswering() }, Alignment.Center) {
                Icon(Icons.Default.Close, stringResource(R.string.action_cancel), tint = NuvioTheme.colors.TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            val said = words.text.isNotBlank()
            BasicTextField(
                words, { words = if (it.text.length <= maxLength) it else TextFieldValue(it.text.take(maxLength), TextRange(maxLength)) }, enabled = !posting,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = NuvioTheme.colors.TextPrimary),
                cursorBrush = SolidColor(NuvioTheme.colors.Secondary), maxLines = 5,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.weight(1f).focusRequester(focus).textBoxKeys(),
                decorationBox = { field ->
                    Box(
                        Modifier.skinCard(RoundedCornerShape(NuvioTheme.radii.xl), NuvioTheme.colors.BackgroundCard).heightIn(min = 44.dp)
                            .padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
                        Alignment.CenterStart
                    ) {
                        if (words.text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextTertiary)
                        field()
                    }
                }
            )
            if (posting) Box(Modifier.size(44.dp), Alignment.Center) { LoadingIndicator(size = 24.dp) }
            else if (said) Box(
                Modifier.size(44.dp).clickable(role = Role.Button) {
                    onPost(words.text) { words = TextFieldValue(); focusManager.clearFocus(); onStopAnswering() }
                },
                Alignment.Center
            ) { Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.nutube_comment_send), tint = NuvioTheme.colors.Secondary) }
        }
    }
}

/** Under an upright video: the top comments, one at a time, swiped sideways. A tap opens them all, also while there are none here yet. */
@Composable
internal fun NuTubeCommentsCard(count: String?, comments: List<YtComment>, loading: Boolean, onOpen: () -> Unit, modifier: Modifier) {
    val top = comments.take(CARD_COMMENTS)
    val pager = rememberPagerState { top.size }
    Column(
        modifier.fillMaxWidth().skinCard(RoundedCornerShape(NuvioTheme.radii.lg), NuvioTheme.colors.BackgroundCard)
            .clickable(role = Role.Button, onClick = onOpen).padding(vertical = NuvioTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        Row(Modifier.padding(horizontal = NuvioTheme.spacing.md), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.nutube_comments), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = NuvioTheme.colors.TextPrimary)
            Text(count.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
            if (top.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                top.indices.forEach { Box(Modifier.size(6.dp).background(if (it == pager.currentPage) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextTertiary, CircleShape)) }
            }
        }
        if (top.isEmpty()) Box(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = NuvioTheme.spacing.md), Alignment.CenterStart) {
            if (loading) LoadingIndicator(size = 24.dp)
            else Text(stringResource(R.string.nutube_comment_write), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        } else HorizontalPager(pager, contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.md), pageSpacing = NuvioTheme.spacing.md) { page ->
            val comment = top[page]
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                AsyncImage(comment.photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(28.dp).skinCard(CircleShape, NuvioTheme.colors.BackgroundElevated))
                Text(
                    comment.text.replace('\n', ' '), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary,
                    minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** This many lines from the end, the next comments are asked for. */
private const val NEAR_END = 6
/** How many of the top comments the card goes through. */
private const val CARD_COMMENTS = 3
