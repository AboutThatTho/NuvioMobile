/*
 * Copyright (C) 2026 homelessbrian
 * Originally developed for Nuvio + IPTV
 * https://github.com/homelessbrian/NuvioPlusIPTV
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.youtube

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The channel list's width, and its width while the highlight is in the videos (just the pictures). */
private val LIST_WIDTH = 260.dp
private val LIST_WIDTH_SMALL = 60.dp

/** A Short's card is this much of a video card's width. */
private const val SHORT_CARD_SHARE = 0.56f

/** The channel list's "All" line. */
private const val ALL = "all"

/** One line of the channel list: "All" ([channel] null) or a channel. */
private class SubsEntry(val key: String, val channel: YtItem?)

private fun YtItem.channelKey(): String = channelId ?: source.reloadPageKey ?: title

/** Asks for the highlight over the next few frames, until what it's for has been placed. */
private suspend fun FocusRequester.requestSoon() {
    repeat(10) {
        withFrameNanos { }
        if (runCatching { requestFocus() }.getOrDefault(false)) return
    }
}

/**
 * Subscriptions, laid out like YouTube's: your channels down the left (All, the channels YouTube lists first, then
 * A to Z), and beside them what's picked. All shows "Most relevant", the Shorts from your channels and then everything
 * newest first; a channel shows its videos with its Shorts after the first line. The list shrinks to the channels'
 * pictures while the highlight is in the videos, and comes back with Left or Back.
 */
@Composable
internal fun NuTubeSubscriptions(
    state: YtUiState,
    subs: YtSubsPage,
    viewModel: YouTubeViewModel,
    onPlay: (YtItem) -> Unit,
    needsInitialFocus: Boolean,
    firstFocus: FocusRequester?,
    scrollToTopTick: Int,
    upFocus: FocusRequester?,
    onInitialFocus: () -> Unit
) {
    val preview by viewModel.preview.collectAsState()
    val refocusKey by viewModel.refocusKey.collectAsState()
    val entries = remember(subs.topChannels, subs.channels) {
        buildList {
            add(SubsEntry(ALL, null))
            subs.topChannels.forEach { add(SubsEntry("t:" + it.channelKey(), it)) }
            subs.channels.forEach { add(SubsEntry("a:" + it.channelKey(), it)) }
        }.distinctBy { it.key }
    }
    val azStart = entries.indexOfFirst { it.key.startsWith("a:") }
    var pickedKey by rememberSaveable { mutableStateOf(ALL) }
    val pickedIndex = entries.indexOfFirst { it.key == pickedKey }.coerceAtLeast(0)
    val picked = entries[pickedIndex].channel
    var inVideos by remember { mutableStateOf(false) }
    val listWidth by animateDpAsState(if (inVideos) LIST_WIDTH_SMALL else LIST_WIDTH, tween(220), label = "subsList") // theme-check: ok (animation label)
    val pickedFocus = remember { FocusRequester() }
    val videosFocus = remember { FocusRequester() }
    var videosWhenReady by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    suspend fun focusPicked() {
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == pickedIndex }) listState.scrollToItem(pickedIndex)
        pickedFocus.requestSoon()
    }
    // A channel picked before (this page was rebuilt): its videos again.
    LaunchedEffect(pickedKey) {
        picked?.let { if (viewModel.preview.value.title != it.title) viewModel.previewChannel(it) }
    }
    val shown = when {
        picked == null -> subs.relevant + subs.shorts + state.grid
        preview.title == picked.title -> preview.items
        else -> emptyList()
    }
    // The video you came back from, or the card that takes over from one that was removed.
    val returnKey = refocusKey ?: viewModel.lastPlayedVideoId.takeIf { needsInitialFocus }?.let { id -> shown.firstOrNull { it.videoId == id }?.uniqueKey() }
    val returning = returnKey != null && shown.any { it.uniqueKey() == returnKey }
    LaunchedEffect(entries.size > 1 || shown.isNotEmpty()) {
        if (needsInitialFocus && !returning) {
            focusPicked()
            onInitialFocus()
        }
    }
    // Down from the tabs: onto the picked line.
    var handledTick by remember { mutableIntStateOf(scrollToTopTick) }
    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > handledTick) {
            handledTick = scrollToTopTick
            focusPicked()
        }
    }
    // OK on a line: once its videos are there, the highlight moves onto the first one.
    val ready = picked == null || (preview.title == picked.title && preview.items.isNotEmpty())
    LaunchedEffect(videosWhenReady, ready, pickedKey) {
        if (videosWhenReady && ready) {
            videosWhenReady = false
            videosFocus.requestSoon()
        }
    }
    BackHandler(enabled = inVideos) { scope.launch { focusPicked() } }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.width(listWidth).fillMaxHeight().focusProperties {
                onEnter = {
                    if (listState.layoutInfo.visibleItemsInfo.any { it.index == pickedIndex }) pickedFocus.requestFocus()
                }
            },
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
            contentPadding = PaddingValues(bottom = NuvioTheme.spacing.xl)
        ) {
            itemsIndexed(entries, key = { _, e -> e.key }) { i, entry ->
                Column {
                    if (i == azStart && !inVideos) Text(
                        stringResource(R.string.nutube_subs_az),
                        color = NuvioTheme.extendedColors.textSecondary,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.xs)
                    )
                    SubsLine(
                        entry,
                        picked = i == pickedIndex || (entry.channel != null && entry.channel.channelKey() == picked?.channelKey()),
                        small = inVideos,
                        modifier = Modifier
                            .then(if (i == pickedIndex) Modifier.focusRequester(pickedFocus) else Modifier)
                            .then(if (i == pickedIndex && firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier)
                            .then(if (i == 0 && upFocus != null) Modifier.focusProperties { up = upFocus } else Modifier),
                        onPick = {
                            pickedKey = entry.key
                            entry.channel?.let { viewModel.previewChannel(it) }
                            videosWhenReady = true
                        },
                        onHold = { entry.channel?.let { viewModel.openMenu(it) } }
                    )
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight().onFocusChanged { inVideos = it.hasFocus }) {
            SubsVideos(state, subs, picked, preview, viewModel, onPlay, videosFocus, returnKey.takeIf { returning }, upFocus, onInitialFocus)
        }
    }
}

/** What's picked in the list: everything, or one channel's videos. */
@Composable
private fun SubsVideos(
    state: YtUiState,
    subs: YtSubsPage,
    channel: YtItem?,
    preview: YouTubeViewModel.ChannelPreview,
    viewModel: YouTubeViewModel,
    onPlay: (YtItem) -> Unit,
    firstCard: FocusRequester,
    returnKey: String?,
    upFocus: FocusRequester?,
    onInitialFocus: () -> Unit
) {
    val items = if (channel == null) state.grid else preview.items.takeIf { preview.title == channel.title }.orEmpty()
    val shorts = remember(items, subs, channel) { if (channel == null) subs.shorts else items.filter { it.isShorts } }
    val videos = remember(items, channel) { if (channel == null) items else items.filterNot { it.isShorts } }
    val relevant = if (channel == null) subs.relevant else emptyList()
    val gridState = remember(channel?.channelKey()) { LazyGridState() }
    val canLoadMore = if (channel == null) state.canLoadMore else preview.canLoadMore
    LaunchedEffect(gridState, canLoadMore, channel?.channelKey()) {
        snapshotFlow {
            val info = gridState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 8
        }.collect { nearEnd -> if (nearEnd && canLoadMore) { if (channel == null) viewModel.loadMore() else viewModel.previewMore() } }
    }
    val cardWidth = rememberNuTubeCardWidth(LIST_WIDTH_SMALL)
    val shortsTitle = stringResource(R.string.onetube_tab_shorts)
    val latestTitle = stringResource(if (channel == null) R.string.nutube_subs_latest else R.string.nutube_subs_latest_videos)
    val relevantTitle = subs.relevantTitle ?: stringResource(R.string.nutube_subs_most_relevant)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = nuTubeGridColumns(maxWidth - FOCUS_ROOM * 2, cardWidth)
        // Your channels' newest videos come after their Shorts; on a channel its Shorts follow the first line.
        val before = if (channel == null) 0 else minOf(columns, videos.size)
        val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        // Back from a video further down: its line comes into view, so its card can take the highlight.
        LaunchedEffect(returnKey, videos.size) {
            val at = videos.indexOfFirst { it.uniqueKey() == returnKey }
            if (returnKey == null || at < 0) return@LaunchedEffect
            val rowsAbove = (if (relevant.isEmpty()) 0 else 1) + 1 + if (shorts.isEmpty() || (channel != null && at < before)) 0 else 1
            gridState.scrollToItem(rowsAbove + at)
        }
        LazyVerticalGrid(
            state = gridState,
            columns = nuTubeGridCells(columns, cardWidth),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = FOCUS_ROOM, end = FOCUS_ROOM, top = FOCUS_ROOM, bottom = NuvioTheme.spacing.xl),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
            verticalArrangement = Arrangement.spacedBy(CARD_GAP)
        ) {
            fun cards(from: Int, to: Int) {
                for (index in from until to) {
                    val v = videos[index]
                    item(key = "v:" + index + v.uniqueKey()) {
                        ItemCard(
                            v, viewModel, Modifier.width(cardWidth),
                            requestInitialFocus = v.uniqueKey() == returnKey,
                            upFocusRequester = if (relevant.isEmpty() && (shorts.isEmpty() || channel != null) && index < columns) upFocus else null,
                            externalFocusRequester = if (index == 0 && relevant.isEmpty() && (shorts.isEmpty() || channel != null)) firstCard else null,
                            onInitialFocus = onInitialFocus,
                            stopRight = index % columns == columns - 1 || index == videos.size - 1,
                            onFocused = { viewModel.prefetch(v) },
                            onLongClick = { viewModel.openMenu(v) }
                        ) { viewModel.openCard(v, videos, onPlay) }
                    }
                }
            }
            fun row(key: String, title: String, of: List<YtItem>, tall: Boolean, first: Boolean) {
                item(key = key, span = whole) {
                    SubsRow(title, of, viewModel, onPlay, if (tall) cardWidth * SHORT_CARD_SHARE else cardWidth, tall, firstCard.takeIf { first }, returnKey, upFocus.takeIf { first }, onInitialFocus)
                }
            }
            if (relevant.isNotEmpty()) row("relevant", relevantTitle, relevant, tall = false, first = true)
            if (channel == null && shorts.isNotEmpty()) row("shorts", shortsTitle, shorts, tall = true, first = relevant.isEmpty())
            if (videos.isNotEmpty()) item(key = "latest", span = whole) { SubsHeading(channel?.title?.let { "$it  ·  $latestTitle" } ?: latestTitle) }
            cards(0, before)
            if (channel != null && shorts.isNotEmpty()) row("shorts", shortsTitle, shorts, tall = true, first = videos.isEmpty())
            cards(before, videos.size)
        }
        if (channel != null && items.isEmpty()) {
            if (preview.loading || preview.title != channel.title) LoadingIndicator(modifier = Modifier.align(Alignment.Center))
            else Text(
                stringResource(R.string.onetube_nothing_here),
                color = NuvioTheme.extendedColors.textSecondary,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

/** A titled row of cards across the videos (Most relevant, Shorts). */
@Composable
private fun SubsRow(
    title: String,
    items: List<YtItem>,
    viewModel: YouTubeViewModel,
    onPlay: (YtItem) -> Unit,
    cardWidth: Dp,
    tall: Boolean,
    firstCard: FocusRequester?,
    returnKey: String?,
    upFocus: FocusRequester?,
    onInitialFocus: () -> Unit
) {
    val rowState = rememberLazyListState(items.indexOfFirst { it.uniqueKey() == returnKey }.coerceAtLeast(0))
    Column {
        SubsHeading(title)
        LazyRow(
            modifier = Modifier.nuTubeRowEndFade(rowState),
            state = rowState,
            contentPadding = PaddingValues(vertical = FOCUS_ROOM),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP)
        ) {
            itemsIndexed(items, key = { i, v -> "$i${v.uniqueKey()}" }) { i, v ->
                ItemCard(
                    v, viewModel, Modifier.width(cardWidth),
                    requestInitialFocus = v.uniqueKey() == returnKey,
                    upFocusRequester = upFocus,
                    externalFocusRequester = firstCard.takeIf { i == 0 },
                    onInitialFocus = onInitialFocus,
                    stopRight = i == items.size - 1,
                    tall = tall,
                    onFocused = { viewModel.prefetch(v) },
                    onLongClick = { viewModel.openMenu(v) }
                ) { viewModel.openCard(v, items, onPlay) }
            }
        }
    }
}

@Composable
private fun SubsHeading(text: String) = Text(
    nuTubeTitleCase(text),
    style = MaterialTheme.typography.titleMedium,
    color = NuvioTheme.colors.TextPrimary,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.padding(start = CARD_PADDING)
)

/** One line of the channel list. OK picks it; holding OK opens a channel's menu. */
@Composable
private fun SubsLine(entry: SubsEntry, picked: Boolean, small: Boolean, modifier: Modifier, onPick: () -> Unit, onHold: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var held by remember(entry.key) { mutableStateOf(false) }
    var longFired by remember(entry.key) { mutableStateOf(false) }
    LaunchedEffect(held, longFired) {
        if (held && !longFired && entry.channel != null) {
            delay(550)
            longFired = true
            onHold()
        }
    }
    val colors = NuvioTheme.colors
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (picked) colors.FocusBackground else Color.Transparent)
            .border(if (focused) NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs) else BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent), shape)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) {
                    held = false
                    longFired = false
                }
            }
            .onPreviewKeyEvent { e ->
                if (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter) return@onPreviewKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> if (e.nativeKeyEvent.repeatCount == 0) {
                        held = true
                        longFired = false
                    }
                    KeyEventType.KeyUp -> {
                        if (held && !longFired) onPick()
                        held = false
                        longFired = false
                    }
                }
                true
            }
            .clickable(interactionSource = null, indication = null, onClick = onPick)
            .padding(NuvioTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val channel = entry.channel
        Box {
            if (channel == null) {
                Box(Modifier.size(PICTURE).clip(CircleShape).background(colors.BackgroundCard), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.GridView, contentDescription = stringResource(R.string.nutube_subs_all), tint = colors.TextPrimary, modifier = Modifier.size(PICTURE / 2))
                }
            } else {
                AsyncImage(
                    model = channel.thumbnail,
                    contentDescription = channel.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(PICTURE).clip(CircleShape)
                )
            }
            // Videos you haven't seen yet, as YouTube marks them.
            if (channel?.hasNew == true) Box(Modifier.align(Alignment.TopEnd).size(NuvioTheme.spacing.sm).clip(CircleShape).background(colors.Secondary))
        }
        if (!small) Text(
            channel?.title ?: stringResource(R.string.nutube_subs_all),
            color = colors.TextPrimary,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = NuvioTheme.spacing.md)
        )
    }
}

private val PICTURE = 36.dp
