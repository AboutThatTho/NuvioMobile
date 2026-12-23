package com.nuvio.tv.youtube

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.ui.spokenTap
import com.nuvio.tv.mobile.mobileTap
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * nuTube's comments, laid out like YouTube's phone app on black: the writer's picture, a quiet line with who and when,
 * the comment, its likes, and a thin line running down from the picture to its replies.
 */

/** The comments sheet's background. */
internal val CommentsBackground = Color.Black // theme-check: ok (black, whatever the theme: owner, Dec 22)

/** A comment in the sheet's list, and where it hangs. */
internal class CommentRow(val comment: YtComment, val place: Place) {
    enum class Place {
        /** In the list of comments. */
        COMMENT,
        /** On top of its replies, joined to them. */
        ABOVE_REPLIES,
        REPLY,
        LAST_REPLY
    }
}

private val AVATAR = 36.dp
private val AVATAR_SMALL = 28.dp
private val GAP = 12.dp
private val PADDING = 8.dp
private val REPLIES_LINE = 28.dp
private val CURVE = 12.dp
private val THREAD_WIDTH = 1.5.dp

/** From the row's start to the middle of a comment's picture, where the line runs. */
private val THREAD_AT = PADDING + AVATAR / 2

/** One comment or reply. [selected] when the remote is on it. */
@Composable
internal fun CommentItemRow(row: CommentRow, selected: Boolean, modifier: Modifier = Modifier) {
    val c = row.comment
    val colors = NuvioTheme.colors
    val reply = row.place == CommentRow.Place.REPLY || row.place == CommentRow.Place.LAST_REPLY
    val replies = c.replyCount?.takeIf { row.place == CommentRow.Place.COMMENT && c.replyKey != null }
    val avatar = if (reply) AVATAR_SMALL else AVATAR
    val thread = colors.TextSecondary.copy(alpha = 0.45f)
    val shape = RoundedCornerShape(NuvioTheme.radii.lg)
    Box(
        modifier.fillMaxWidth().drawBehind {
            val x = THREAD_AT.toPx()
            val middle = PADDING.toPx() + avatar.toPx() / 2
            when (row.place) {
                CommentRow.Place.COMMENT -> if (replies != null) {
                    threadTo(thread, x, middle + avatar.toPx() / 2 + PADDING.toPx() / 2, size.height - PADDING.toPx() - REPLIES_LINE.toPx() / 2, (PADDING + AVATAR + GAP).toPx() - PADDING.toPx() / 2)
                }
                CommentRow.Place.ABOVE_REPLIES -> threadDown(thread, x, middle + avatar.toPx() / 2 + PADDING.toPx() / 2, size.height)
                CommentRow.Place.REPLY, CommentRow.Place.LAST_REPLY -> {
                    threadTo(thread, x, 0f, middle, (PADDING + AVATAR + GAP).toPx())
                    if (row.place == CommentRow.Place.REPLY) threadDown(thread, x, 0f, size.height)
                }
            }
        }
    ) {
        Row(
            Modifier
                .padding(start = if (reply) AVATAR + GAP else 0.dp)
                .fillMaxWidth()
                .border(if (selected) NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs) else BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent), shape)
                .padding(PADDING)
        ) {
            AsyncImage(
                model = c.photo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(avatar).clip(CircleShape).background(colors.BackgroundCard)
            )
            Spacer(Modifier.width(GAP))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                Text(
                    listOfNotNull(c.author.takeIf { it.isNotBlank() }, c.published).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    c.text,
                    style = MaterialTheme.typography.bodyLarge, color = colors.TextPrimary,
                    maxLines = if (row.place == CommentRow.Place.ABOVE_REPLIES) 12 else 6, overflow = TextOverflow.Ellipsis
                )
                if (c.liked || !c.likes.isNullOrBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                    Icon(
                        if (c.liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                        contentDescription = stringResource(if (c.liked) R.string.nutube_comment_liked else R.string.nutube_comment_likes),
                        tint = colors.TextPrimary,
                        modifier = Modifier.size(NuvioTheme.spacing.lg)
                    )
                    Text(c.likes.orEmpty(), style = MaterialTheme.typography.labelMedium, color = colors.TextSecondary)
                }
                if (replies != null) Row(Modifier.height(REPLIES_LINE), verticalAlignment = Alignment.CenterVertically) {
                    Text(repliesLabel(replies), style = MaterialTheme.typography.labelLarge, color = colors.TextPrimary)
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = colors.TextPrimary, modifier = Modifier.size(NuvioTheme.spacing.lg))
                }
            }
        }
    }
}

/** "16 replies". YouTube sends the number alone, or already worded. */
@Composable
private fun repliesLabel(count: String): String =
    if (count.any { it.isLetter() } && ' ' in count.trim()) count
    else pluralStringResource(R.plurals.nutube_comment_replies, count.trim().toIntOrNull() ?: 2, count.trim())

/** The line straight down from [from] to [to]. */
private fun DrawScope.threadDown(color: Color, x: Float, from: Float, to: Float) {
    val at = mirrored(x)
    drawLine(color, Offset(at, from), Offset(at, to), THREAD_WIDTH.toPx())
}

/** The line down from [from], bending at [y] towards [end]. */
private fun DrawScope.threadTo(color: Color, x: Float, from: Float, y: Float, end: Float) {
    val curve = CURVE.toPx().coerceAtMost((y - from).coerceAtLeast(0f))
    val side = if (layoutDirection == LayoutDirection.Rtl) -1 else 1
    drawPath(
        Path().apply {
            moveTo(mirrored(x), from)
            lineTo(mirrored(x), y - curve)
            quadraticTo(mirrored(x), y, mirrored(x) + side * curve, y)
            lineTo(mirrored(end), y)
        },
        color, style = Stroke(THREAD_WIDTH.toPx())
    )
}

private fun DrawScope.mirrored(x: Float) = if (layoutDirection == LayoutDirection.Rtl) size.width - x else x

/** The "Top / Newest" choice above the comments: the picked one in a highlighted tab's white. */
@Composable
internal fun CommentsSortBar(sort: Int, focused: Boolean, onTap: (Int) -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(vertical = NuvioTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.onetube_sort_by), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
        listOf(R.string.onetube_top, R.string.onetube_newest).forEachIndexed { index, label ->
            val picked = index == sort
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelLarge,
                color = if (picked) scheme.inverseOnSurface else NuvioTheme.colors.TextPrimary,
                modifier = Modifier
                    .border(if (picked && focused) NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs) else BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent), CircleShape)
                    .padding(CHIP_FOCUS_GAP)
                    .clip(CircleShape)
                    .background(if (picked) scheme.onSurface else NuvioTheme.colors.BackgroundCard)
                    .padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm)
                    .mobileTap(onClick = { onTap(index) })
                    .spokenTap(Role.Tab, chosen = picked) { onTap(index) }
            )
        }
        if (focused && com.nuvio.tv.mobile.keyHintsShown) Text(stringResource(R.string.onetube_switch_hint), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
    }
}
