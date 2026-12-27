package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.LastUsedStream
import com.nuvio.tv.data.local.LastUsedStreamStore
import com.nuvio.tv.data.local.streamUrlFingerprint
import kotlinx.coroutines.launch

/** The first picture is up: this source gets the "Last Used" badge in the title's source list. */
internal fun PlayerRuntimeController.rememberLastUsedStream() {
    val key = streamCacheKey ?: return
    if (contentType.equals("cloud", ignoreCase = true)) return
    val state = _uiState.value
    val release = streamFallbackSession?.current
    val used = LastUsedStream(
        addonName = release?.addonName ?: currentAddonName,
        name = release?.let { it.name ?: it.addonName } ?: state.currentStreamName,
        description = release?.description ?: currentStreamDescription,
        title = release?.title,
        filename = currentFilename,
        infoHash = state.currentStreamInfoHash ?: currentInfoHash,
        fileIdx = state.currentStreamFileIdx ?: currentFileIdx,
        urlFingerprint = streamUrlFingerprint(currentStreamUrl),
        usedAtMs = System.currentTimeMillis()
    )
    if (used.addonName == null && used.infoHash == null && used.name == null) return
    scope.launch { runCatching { LastUsedStreamStore.get(context).save(key, used) } }
}
