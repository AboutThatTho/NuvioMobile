package com.nuvio.tv.youtube

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import kotlinx.coroutines.delay

/*
 * TV: the page of related videos, over the video that plays on. Down from the row under the player's buttons
 * (NuTubePlayerRow.kt) opens it, Up from its first row or Back closes it. YouTube sends its videos in lists of any length,
 * which left gaps as rows of their own, so they run on here as one grid.
 */
@Composable
internal fun NuTubeRelatedPage(source: NuTubePlayerRowSource, keepControls: () -> Unit, onClose: () -> Unit) {
    val density = LocalDensity.current
    val keep by rememberUpdatedState(keepControls)
    // The page belongs to the controls, so they may not hide under it.
    LaunchedEffect(Unit) { while (true) { keep(); delay(KEEP_EVERY_MS) } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        CompositionLocalProvider(LocalDensity provides density, com.nuvio.tv.mobile.touchSizeAt(density)) {
            RelatedGrid(source, onClose)
        }
    }
}

/** The page itself, without its window. */
@Composable
internal fun RelatedGrid(source: NuTubePlayerRowSource, onClose: () -> Unit) {
    var menuFor by remember { mutableStateOf<YtItem?>(null) }
    menuFor?.let { NuTubeQueueMenu(it) { menuFor = null } }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(20) {
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(30)
        }
    }
    val videos = remember(source.rows) { source.rows.flatMap { it.items } }
    LazyVerticalGrid(
        GridCells.Fixed(ACROSS),
        Modifier.fillMaxSize().background(NuvioTheme.colors.Background.copy(alpha = 0.86f)),
        contentPadding = PaddingValues(start = SIDE, end = SIDE, top = NuvioTheme.spacing.xxl, bottom = NuvioTheme.spacing.xxxl),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                stringResource(R.string.nutube_related_videos), style = MaterialTheme.typography.titleMedium,
                color = NuvioTheme.colors.TextPrimary, maxLines = 1, modifier = Modifier.spokenHeading()
            )
        }
        itemsIndexed(videos, key = { _, it -> it.uniqueKey() }) { i, item ->
            Box(
                Modifier.then(if (i < ACROSS) Modifier.onUpKey(onClose) else Modifier)
                    .onFocusChanged { if (it.hasFocus && i >= videos.size - LOAD_BEFORE_END) source.rows.firstOrNull { row -> row.canLoadMore }?.let(source.onLoadMore) }
            ) {
                RecommendationCard(
                    title = item.title,
                    detail = cardInfoLines(item).toList().filterNot { it.isNullOrBlank() }.joinToString("  ·  "),
                    thumbnail = item.thumbnail, badge = item.badge,
                    onHold = { menuFor = item }.takeIf { NuTubeQueue.canHold(item) },
                    focusRequester = first.takeIf { i == 0 },
                    width = CARD_WIDTH,
                    onClick = { onClose(); source.onPlay(item) }
                )
            }
        }
    }
}

/** The page's rows: videos only, each once, and no empty rows. */
internal fun relatedPageRows(groups: List<YtRow>): List<YtRow> {
    val seen = HashSet<String>()
    return groups.map { row -> row.copy(items = playerRowVideos(row.items).filter { seen.add(it.uniqueKey()) }) }.filter { it.items.isNotEmpty() }
}

/** These rows with [more], which followed [group], after the last: videos in view stay where they are. [next] is where it goes on from. */
internal fun List<YtRow>.withMore(group: MediaGroup, more: List<YtItem>, next: MediaGroup?): List<YtRow> {
    val from = firstOrNull { it.group === group } ?: return this
    val shown = flatMapTo(HashSet()) { row -> row.items.map { it.uniqueKey() } }
    val added = playerRowVideos(more).filter { shown.add(it.uniqueKey()) }
    val goesOn = next?.nextPageKey != null && more.isNotEmpty()
    val asked = map { if (it === from) it.copy(canLoadMore = false) else it }
    return if (added.isEmpty() && !goesOn) asked else asked + from.copy(items = added, group = next ?: group, canLoadMore = goesOn)
}

internal fun Modifier.onDownKey(action: () -> Unit): Modifier = onArrow(Key.DirectionDown, action)
private fun Modifier.onUpKey(action: () -> Unit): Modifier = onArrow(Key.DirectionUp, action)

/** A fresh press only: a held arrow that ran up to here stops here. */
private fun Modifier.onArrow(key: Key, action: () -> Unit): Modifier = onPreviewKeyEvent { e ->
    if (e.key != key) return@onPreviewKeyEvent false
    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) action()
    true
}

private const val ACROSS = 3
/** The next page is asked for with the highlight this close to the end: two lines of cards. */
private const val LOAD_BEFORE_END = ACROSS * 2
private val CARD_WIDTH = 277.dp
private val SIDE = 48.dp
private const val KEEP_EVERY_MS = 2_000L
