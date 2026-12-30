package com.nuvio.tv.ui.screens.stream

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.data.local.LastUsedStream
import com.nuvio.tv.data.local.LastUsedStreamStore
import com.nuvio.tv.data.local.lastUsedStreamKey
import com.nuvio.tv.data.local.streamUrlFingerprint
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.screens.player.findCurrentStreamIndex
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** The one of [streams] this film or episode last played from, or -1. */
@Composable
internal fun rememberLastUsedStreamIndex(streams: List<Stream>, contentType: String?, videoId: String?): Int {
    val context = LocalContext.current
    val used by remember(contentType, videoId) {
        lastUsedStreamKey(contentType, videoId)
            ?.let { LastUsedStreamStore.get(context).observe(it) } ?: flowOf(null)
    }.collectAsState(initial = null)
    return remember(streams, used) { findLastUsedStreamIndex(streams, used) }
}

/** Matches like the player's own "Playing" mark, so a source whose link changes on every search is still found. */
internal fun findLastUsedStreamIndex(streams: List<Stream>, used: LastUsedStream?): Int {
    if (used == null) return -1
    // Usenet releases share a name and have no lasting link: the release title is what tells them apart.
    if (used.title != null) {
        streams.indices.filter { streams[it].title == used.title && streams[it].addonName == used.addonName }
            .singleOrNull()?.let { return it }
    }
    val sameUrl = used.urlFingerprint?.let { fingerprint ->
        streams.firstNotNullOfOrNull { stream ->
            stream.getStreamUrl()?.takeIf { streamUrlFingerprint(it) == fingerprint }
        }
    }
    return findCurrentStreamIndex(
        streams = streams,
        currentStreamInfoHash = used.infoHash,
        currentStreamFileIdx = used.fileIdx,
        currentStreamAddonName = used.addonName,
        currentStreamUrl = sameUrl,
        currentStreamName = used.name,
        currentStreamDescription = used.description,
        currentFilename = used.filename
    )
}

/** The "Last Used" pill beside a source's name: solid, so it reads on a highlighted card too. */
@Composable
internal fun LastUsedStreamBadge() = StreamBadge(stringResource(R.string.stream_last_used))

/** A pill beside a source's name ("Last Used", "Playing"). */
@Composable
internal fun StreamBadge(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .clip(CircleShape)
            .background(NuvioTheme.colors.Secondary)
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs),
        style = MaterialTheme.typography.labelSmall,
        color = NuvioTheme.colors.OnSecondary,
        maxLines = 1
    )
}

/** An external player is opened with this source; it can't tell us more than that. */
internal fun StreamScreenViewModel.rememberLastUsedStream(info: StreamPlaybackInfo) {
    val used = LastUsedStream(
        addonName = info.addonName,
        name = info.streamName,
        description = info.streamDescription,
        filename = info.filename,
        infoHash = info.infoHash,
        fileIdx = info.fileIdx,
        urlFingerprint = streamUrlFingerprint(info.url),
        usedAtMs = System.currentTimeMillis()
    )
    viewModelScope.launch { runCatching { LastUsedStreamStore.get(context).save(streamCacheKey, used) } }
}
