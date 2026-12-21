package com.nuvio.tv.youtube

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A channel's page header, as YouTube's TV app has one: its round picture, name and subscribers over a still of its
 * newest video, with Play and Subscribe. The engine's channel feed carries only the rows, so the picture, count and
 * whether you're subscribed come from the newest video's details, looked up once the rows are in.
 */
data class NuTubeChannel(
    val id: String,
    val name: String,
    val avatar: String? = null,
    val subscribers: String? = null,
    val subscribed: Boolean? = null,
    val busy: Boolean = false,
)

/** Called as a channel page opens: shows its name straight away, then fills in the rest. */
internal fun YouTubeViewModel.loadChannelDetails(channelId: String, name: String, avatar: String? = null, subscribers: String? = null) {
    _state.update { it.copy(channel = NuTubeChannel(channelId, name, avatar = avatar, subscribers = subscribers)) }
    viewModelScope.launch {
        // The rows arrive first; the page may also be left before they do.
        val rows = runCatching {
            _state.first { it.channel?.id != channelId || it.rows.isNotEmpty() || (!it.loading && it.isEmpty) }
        }.getOrNull() ?: return@launch
        if (rows.channel?.id != channelId) return@launch
        val newest = channelNewestVideo(rows) ?: return@launch
        val videoId = newest.videoId ?: return@launch
        val meta = withContext(Dispatchers.IO) {
            runCatching { service.mediaItemService.getMetadata(videoId) }.getOrNull()
        } ?: return@launch
        _state.update { s ->
            val c = s.channel?.takeIf { it.id == channelId } ?: return@update s
            s.copy(
                channel = c.copy(
                    avatar = meta.authorImageUrl?.takeIf { it.isNotBlank() } ?: c.avatar,
                    subscribers = meta.subscriberCount?.let(::subscriberCountOnly) ?: c.subscribers,
                    subscribed = if (service.signInService.isSigned) meta.isSubscribed else null
                )
            )
        }
    }
}

/** The video the header's Play starts and whose still sits behind it: the first in the page's first row of videos. */
internal fun channelNewestVideo(state: YtUiState): YtItem? =
    state.rows.firstNotNullOfOrNull { row -> row.items.firstOrNull { it.kind == YtKind.VIDEO && it.videoId != null } }

/** Subscribe to the open channel, or leave it. */
internal fun YouTubeViewModel.toggleChannelSubscribe() {
    val channel = _state.value.channel ?: return
    val was = channel.subscribed ?: return
    if (channel.busy) return
    _state.update { s -> s.copy(channel = s.channel?.copy(busy = true)) }
    viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val media = service.mediaItemService
                (if (was) media.unsubscribeObserve(channel.id) else media.subscribeObserve(channel.id))
                    .ignoreElements().blockingAwait()
            }.isSuccess
        }
        _state.update { s ->
            val c = s.channel?.takeIf { it.id == channel.id } ?: return@update s
            s.copy(channel = c.copy(busy = false, subscribed = if (ok) !was else c.subscribed))
        }
    }
}

/**
 * A channel's feed often has the same videos twice ("Videos" and "New Uploads"); the second copy is dropped. Two rows
 * are the same when they start with the same videos.
 */
internal fun dedupeChannelRows(rows: List<YtRow>): List<YtRow> {
    val seen = HashSet<List<String>>()
    return rows.filter { row ->
        val head = row.items.take(6).map { it.videoId ?: it.title }
        head.isEmpty() || seen.add(head)
    }
}

/**
 * Laid out like YouTube's TV channel page (not a copy): the newest video's still fills the right of the screen and
 * fades into the page, with the channel's picture, name and subscribers at the bottom left, the newest video's title
 * under them, and Play, Subscribe and Pin. The engine gives no banner or channel description, so those are left out.
 */
@Composable
internal fun NuTubeChannelHeader(
    channel: NuTubeChannel,
    state: YtUiState,
    viewModel: YouTubeViewModel,
    /** On the first button: Up from the rows comes here. */
    firstButton: FocusRequester,
    onPlay: (YtItem) -> Unit
) {
    val context = LocalContext.current
    val newest = channelNewestVideo(state)
    val page = NuvioTheme.colors.Background
    val pinned = androidx.compose.runtime.remember(NuTubePinnedChannels.changes, channel.id) {
        NuTubePinnedChannels.isPinned(context, channel.id)
    }
    Box(Modifier.fillMaxWidth().height(320.dp)) {
        if (newest?.thumbnail != null) {
            val fallback = coil3.compose.rememberAsyncImagePainter(newest.thumbnail)
            AsyncImage(
                // The biggest still YouTube keeps; older videos may not have it, then the card's own picture.
                model = newest.videoId?.let { "https://i.ytimg.com/vi/$it/maxresdefault.jpg" } ?: newest.thumbnail,
                error = fallback,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(0.7f).fillMaxHeight()
            )
        }
        // The picture fades into the page to the left, where the text is, and at the bottom, where the rows start.
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(0f to page, 0.3f to page, 0.55f to page.copy(alpha = 0.6f), 1f to Color.Transparent)
            )
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to page)))
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = CARD_EDGE, bottom = 6.dp).fillMaxWidth(0.62f),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Box(Modifier.size(92.dp).clip(CircleShape).background(NuvioTheme.colors.BackgroundCard)) {
                    if (channel.avatar != null) {
                        AsyncImage(
                            model = channel.avatar,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        channel.name,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    channel.subscribers?.let {
                        Text(
                            stringResource(R.string.nutube_channel_subscriber_count, it),
                            style = MaterialTheme.typography.bodyLarge,
                            color = NuvioTheme.colors.TextSecondary
                        )
                    }
                }
            }
            if (newest != null) {
                Text(
                    stringResource(R.string.nutube_channel_newest, newest.title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = NuvioTheme.colors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                if (newest != null) {
                    ChannelPill(Icons.Default.PlayArrow, stringResource(R.string.nutube_channel_play_newest), primary = true, focus = firstButton) {
                        viewModel.start(newest, state.rows.first { newest in it.items }.items, onPlay)
                    }
                }
                channel.subscribed?.let { subscribed ->
                    ChannelPill(
                        if (subscribed) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        stringResource(if (subscribed) R.string.nutube_channel_subscribed else R.string.nutube_channel_subscribe),
                        enabled = !channel.busy
                    ) { viewModel.toggleChannelSubscribe() }
                }
                ChannelPill(
                    if (pinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                    stringResource(if (pinned) R.string.nutube_channel_pinned else R.string.nutube_channel_pin),
                    focus = if (newest == null) firstButton else null // Pin is always there
                ) {
                    val now = NuTubePinnedChannels.toggle(context, channel.id, channel.name)
                    android.widget.Toast.makeText(
                        context,
                        if (now) R.string.nutube_channel_pinned_toast else R.string.nutube_channel_unpinned_toast,
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }
}

/** The header's buttons: a pill with an icon, in the player dialogs' colours (DialogButton). */
@Composable
private fun ChannelPill(
    icon: ImageVector,
    text: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    focus: FocusRequester? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(percent = 50)
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .mobileTap(onClick = { if (enabled) onClick() }),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) NuvioTheme.colors.Secondary else NuvioTheme.colors.BackgroundCard,
            contentColor = if (primary) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextPrimary,
            focusedContainerColor = if (primary) NuvioTheme.colors.SecondaryVariant else NuvioTheme.colors.FocusBackground,
            focusedContentColor = if (primary) NuvioTheme.colors.OnSecondaryVariant else NuvioTheme.colors.Primary
        ),
        border = ButtonDefaults.border(
            focusedBorder = Border(border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = shape)
        ),
        shape = ButtonDefaults.shape(shape),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}
