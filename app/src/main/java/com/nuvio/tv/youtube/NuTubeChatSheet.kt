package com.nuvio.tv.youtube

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * A live stream's chat on an upright phone: a card under the video with the newest message, and the sheet it opens with
 * all of them and a box to write in; held sideways it stands beside the video. The TV has it over the video (YouTubeChatOverlay.kt).
 */

/** The chat as it goes on, newest at the bottom. It stays where you are while you read back. */
@Composable
internal fun BoxScope.NuTubeChatSheet(lines: List<YtChatLine>, posting: Boolean, onSend: (String, done: () -> Unit) -> Unit, onClose: () -> Unit) {
    NuTubeRisingSheet(onClose) {
        SheetTitle(stringResource(R.string.nutube_live_chat), null, close, handle)
        NuTubeChatBody(lines, posting, onSend, pullsSheet)
    }
}

/** The messages, and the box to write in under them. */
@Composable
internal fun ColumnScope.NuTubeChatBody(lines: List<YtChatLine>, posting: Boolean, onSend: (String, done: () -> Unit) -> Unit, listModifier: Modifier = Modifier) {
    Box(Modifier.weight(1f).fillMaxWidth().then(listModifier)) {
        val list = rememberLazyListState()
        var follow by remember { mutableStateOf(true) }
        LaunchedEffect(list) { snapshotFlow { list.isScrollInProgress }.collect { moving -> if (!moving) follow = !list.canScrollBackward } }
        LaunchedEffect(lines) { if (follow && !list.isScrollInProgress) list.scrollToItem(0) }
        LazyColumn(
            Modifier.fillMaxSize(), list, reverseLayout = true, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md, Alignment.Bottom),
            contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md)
        ) {
            items(lines.asReversed(), key = { it.id }) { ChatLine(it) }
        }
        if (lines.isEmpty()) Text(
            stringResource(R.string.nutube_waiting_chat), Modifier.align(Alignment.Center),
            color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodyMedium
        )
    }
    WriteBox(stringResource(R.string.nutube_chat_write), posting, maxLength = CHAT_MESSAGE_LENGTH, onPost = onSend)
}

/** Who wrote it, quietly, and what. */
@Composable
private fun ChatLine(line: YtChatLine, maxLines: Int = Int.MAX_VALUE) = Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
    AsyncImage(line.photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(24.dp).skinCard(CircleShape, NuvioTheme.colors.BackgroundElevated))
    val said = buildAnnotatedString {
        withStyle(SpanStyle(color = NuvioTheme.colors.TextSecondary, fontWeight = FontWeight.Medium)) { append(line.author) }
        append("  ")
        append(line.message)
    }
    Text(said, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** Under an upright live stream: the chat's newest message. A tap opens the chat, also while it is still empty. */
@Composable
internal fun NuTubeChatCard(newest: YtChatLine?, onOpen: () -> Unit, modifier: Modifier) = Column(
    modifier.fillMaxWidth().skinCard(RoundedCornerShape(NuvioTheme.radii.lg), NuvioTheme.colors.BackgroundCard)
        .clickable(role = Role.Button, onClick = onOpen).padding(NuvioTheme.spacing.md),
    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
) {
    Text(stringResource(R.string.nutube_live_chat), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = NuvioTheme.colors.TextPrimary)
    // As tall for a short message as for a long one: the page under it stays still.
    Box(Modifier.fillMaxWidth().heightIn(min = 40.dp)) {
        if (newest != null) ChatLine(newest, maxLines = 2)
        else Text(stringResource(R.string.nutube_waiting_chat), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
    }
}
