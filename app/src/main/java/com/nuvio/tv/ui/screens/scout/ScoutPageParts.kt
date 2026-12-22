@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.scout

import com.nuvio.tv.ui.components.skinControlRing
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.R
import com.nuvio.tv.core.image.sizedHomeArtworkUrl
import com.nuvio.tv.ui.components.NuvioScrollDefaults
import com.nuvio.tv.ui.screens.home.MODERN_LANDSCAPE_LOGO_GRADIENT
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.launch

internal const val SCOUT_BACKDROP_WIDTH = 1920
internal const val SCOUT_TILE_IMAGE_WIDTH = 780
private const val SCOUT_POSTER_IMAGE_WIDTH = 342

/** The picture behind the whole page, darkened where words sit on it. Wide darkens further across, for charts. */
@Composable
internal fun BoxScope.ScoutBackdrop(picture: String?, wide: Boolean = false) {
    val context = LocalContext.current
    val page = NuvioTheme.colors.Background
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val model = remember(context, picture) {
        picture?.let { ImageRequest.Builder(context).data(sizedHomeArtworkUrl(it, SCOUT_BACKDROP_WIDTH)).crossfade(true).build() }
    }
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = BiasAlignment(0f, -.4f),
        modifier = Modifier.matchParentSize()
    )
    val across = if (wide) {
        listOf(0f to page.copy(alpha = .98f), .56f to page.copy(alpha = .93f), .74f to page.copy(alpha = .55f), .92f to page.copy(alpha = .08f), 1f to page.copy(alpha = .08f))
    } else {
        listOf(0f to page.copy(alpha = .97f), .3f to page.copy(alpha = .8f), .54f to page.copy(alpha = .22f), .68f to Color.Transparent, 1f to Color.Transparent)
    }
    val stops = if (rtl) across.map { (at, colour) -> 1f - at to colour }.reversed() else across
    Box(
        Modifier
            .matchParentSize()
            .background(Brush.horizontalGradient(*stops.toTypedArray()))
            .background(Brush.verticalGradient(0f to page.copy(alpha = .86f), .09f to page.copy(alpha = .5f), .19f to Color.Transparent))
            .background(Brush.verticalGradient(.5f to Color.Transparent, .78f to page.copy(alpha = .88f), 1f to page))
    )
}

/** A word in the row across the top of the page, set straight onto the picture. The one that is on has a line under it. */
@Composable
internal fun ScoutWord(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    onFocused: () -> Unit = {},
    icon: ImageVector? = null
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(NuvioTheme.radii.full)
    val line = if (on && !focused) NuvioTheme.colors.Secondary else Color.Transparent
    Card(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .semantics { selected = on },
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1f),
        colors = scoutCardColors(Color.Transparent, if (on) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary),
        border = scoutCardBorder(shape)
    ) {
        Row(
            // The line is drawn, not laid out, so the words sit in the middle of the pill.
            modifier = Modifier
                .drawBehind {
                    val size = Size(LINE_WIDTH.toPx(), LINE_HEIGHT.toPx())
                    drawRoundRect(line, Offset((this.size.width - size.width) / 2, this.size.height - size.height), size, CornerRadius(size.height))
                }
                .padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
        ) {
            icon?.let { Icon(it, null, Modifier.size(NuvioTheme.spacing.lg)) }
            Text(text = label, style = scoutCentredStyle(MaterialTheme.typography.titleSmall), maxLines = 1)
        }
    }
}

private val LINE_WIDTH = 16.dp
private val LINE_HEIGHT = 2.dp

/** Text without the font's own uneven room above and below, so it sits in the middle of a pill. */
@Composable
@ReadOnlyComposable
internal fun scoutCentredStyle(style: TextStyle): TextStyle = style.copy(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
)

/** The page's highlight: white with dark words, inside the viewer's focus ring ([scoutCardBorder]). */
@Composable
internal fun scoutCardColors(container: Color, content: Color) = CardDefaults.colors(
    containerColor = container,
    contentColor = content,
    focusedContainerColor = NuvioTheme.colors.TextPrimary,
    focusedContentColor = NuvioTheme.colors.Background,
    pressedContainerColor = NuvioTheme.colors.TextPrimary,
    pressedContentColor = NuvioTheme.colors.Background
)

@Composable
internal fun scoutCardBorder(shape: Shape) = CardDefaults.border(
    focusedBorder = Border(skinControlRing(NuvioTheme.spacing.xxs), shape = shape)
)

/** A round icon button with its name under it. With [quiet] the name only shows while the button has focus. */
@Composable
internal fun ScoutCircle(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = CIRCLE,
    on: Boolean = false,
    enabled: Boolean = true,
    quiet: Boolean = false,
    icon: @Composable () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.alpha(if (enabled) 1f else .45f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
    ) {
        Card(
            onClick = { if (enabled) onClick() },
            modifier = modifier
                .size(size)
                .onFocusChanged { focused = it.isFocused }
                .semantics {
                    contentDescription = label
                    selected = on
                },
            shape = CardDefaults.shape(CircleShape),
            scale = CardDefaults.scale(focusedScale = 1f),
            colors = scoutCardColors(NuvioTheme.colors.TextPrimary.copy(alpha = .08f), NuvioTheme.colors.TextPrimary),
            border = CardDefaults.border(
                border = if (on) Border(BorderStroke(NuvioTheme.spacing.xxs, NuvioTheme.colors.Secondary), shape = CircleShape) else Border.None,
                focusedBorder = Border(skinControlRing(NuvioTheme.spacing.xxs), shape = CircleShape)
            )
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { icon() }
        }
        // Takes no more room than the button, so a long name never pushes the buttons apart.
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (focused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
            textAlign = TextAlign.Center,
            maxLines = if (quiet) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .width(size)
                .wrapContentWidth(Alignment.CenterHorizontally, unbounded = true)
                .then(if (quiet) Modifier else Modifier.widthIn(max = size + NuvioTheme.spacing.lg))
                .alpha(if (quiet && !focused) 0f else 1f)
                .clearAndSetSemantics { }
        )
    }
}

private val CIRCLE = 44.dp

internal data class ScoutTabItem(val key: String, val label: String, val selected: Boolean, val icon: ImageVector? = null)

/** The row of tabs, drawn as the details page draws its Seasons. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ScoutTabs(
    items: List<ScoutTabItem>,
    focus: (String) -> Modifier,
    onFocused: (ScoutTabItem) -> Unit,
    onClick: (ScoutTabItem) -> Unit,
    selected: FocusRequester = FocusRequester.Default,
    entry: (ScoutTabItem) -> FocusRequester? = { null },
    whole: Boolean = false,
    down: FocusRequester? = null
) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val landing = if (selected === FocusRequester.Default) items.getOrNull(list.firstVisibleItemIndex)?.let(entry) ?: selected else selected
    CompositionLocalProvider(LocalBringIntoViewSpec provides if (whole) ScoutNoBringIntoView else NuvioScrollDefaults.smoothScrollSpec) {
        LazyRow(
            state = list,
            modifier = Modifier.fillMaxWidth().scoutRowBounds(down = down).focusRestorer(landing),
            contentPadding = PaddingValues(horizontal = ScoutFocusRoom, vertical = NuvioTheme.spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
                ScoutTab(item, focus(item.key), {
                    onFocused(item)
                    if (whole) scope.launch { list.showWhole(index) }
                }, {
                    if (!com.nuvio.tv.mobile.keyHintsShown) onFocused(item) // A finger has no highlight to rest on a tab
                    onClick(item)
                })
            }
        }
    }
}

/** The strip of tiles along the bottom of a page. It opens on [first], then on the tile that had focus last; Up goes to [up]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ScoutStrip(tileHeight: Dp, up: FocusRequester, first: FocusRequester?, tiles: LazyListScope.() -> Unit) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides NuvioScrollDefaults.smoothScrollSpec) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .height(tileHeight + NuvioTheme.spacing.sm)
                .scoutRowBounds(up = up)
                .then(first?.let { Modifier.focusRestorer(it) } ?: Modifier),
            contentPadding = PaddingValues(horizontal = ScoutFocusRoom, vertical = NuvioTheme.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            content = tiles
        )
    }
}

private object ScoutNoBringIntoView : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/**
 * Scrolls a row that starts part way across the screen so the focused chip and every chip before it on screen are
 * whole: the row always rests with a chip at its start edge, never one cut in half.
 */
internal suspend fun LazyListState.showWhole(index: Int) {
    repeat(2) {
        val info = layoutInfo
        val end = info.viewportEndOffset - info.afterContentPadding
        val visible = info.visibleItemsInfo
        val item = visible.firstOrNull { it.index == index }
        when {
            item == null && visible.isNotEmpty() && index > visible.last().index -> animateScrollBy(end / 2f)
            item == null || item.offset < 0 -> return animateScrollToItem(index)
            item.offset + item.size <= end -> return
            else -> return animateScrollToItem(visible.first { item.offset + item.size - it.offset <= end || it.index == index }.index)
        }
    }
}

@Composable
private fun ScoutTab(item: ScoutTabItem, modifier: Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(NuvioTheme.radii.full)
    Card(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { if (it.isFocused) onFocused() }
            .semantics { selected = item.selected },
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1f),
        colors = scoutCardColors(
            if (item.selected) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.BackgroundCard,
            if (item.selected) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary
        ),
        border = scoutCardBorder(shape)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
        ) {
            item.icon?.let { Icon(it, null, Modifier.size(NuvioTheme.spacing.lg)) }
            Text(text = item.label, style = scoutCentredStyle(MaterialTheme.typography.labelLarge), maxLines = 1)
        }
    }
}

/** A poster in the strip along the bottom. The page above says what it is, so the tile is only the picture. */
@Composable
internal fun ScoutPosterTile(
    picture: String?,
    title: String,
    height: Dp,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    rank: Int? = null,
    watched: Boolean = false
) {
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    val seen = stringResource(R.string.episodes_cd_watched)
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .size(width = height * 2f / 3f, height = height)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .semantics { contentDescription = if (watched) "$title, $seen" else title },
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1f),
        colors = CardDefaults.colors(containerColor = NuvioTheme.colors.BackgroundCard, focusedContainerColor = NuvioTheme.colors.BackgroundCard),
        border = scoutCardBorder(shape)
    ) {
        Box(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            // Under the picture, so it only shows for a title with no poster or one that is still loading.
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = NuvioTheme.colors.TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(NuvioTheme.spacing.xs)
            )
            AsyncImage(
                model = picture?.let { sizedHomeArtworkUrl(it, SCOUT_POSTER_IMAGE_WIDTH) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            rank?.let {
                Text(
                    text = String.format(java.util.Locale.getDefault(), "%d", it),
                    style = scoutCentredStyle(MaterialTheme.typography.labelMedium).copy(fontWeight = FontWeight.Bold),
                    color = NuvioTheme.colors.TextPrimary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(NuvioTheme.spacing.xs)
                        .background(NuvioTheme.colors.Background.copy(alpha = .8f), RoundedCornerShape(NuvioTheme.radii.xs))
                        .padding(horizontal = NuvioTheme.spacing.xs, vertical = NuvioTheme.spacing.xxs)
                )
            }
            if (watched) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(NuvioTheme.spacing.xs).size(NuvioTheme.spacing.lg).background(NuvioTheme.colors.Secondary, CircleShape),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Check, null, Modifier.size(NuvioTheme.spacing.md), tint = NuvioTheme.colors.OnSecondary) }
            }
        }
    }
}

/** A wide tile with the title's picture, its name and a short line under it. Without a line the name may take two. */
@Composable
internal fun ScoutWideTile(
    picture: String?,
    title: String,
    line: String?,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFocused: () -> Unit = {},
    badge: String? = null
) {
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .size(width = height * 16f / 9f, height = height)
            .onFocusChanged { if (it.isFocused) onFocused() },
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1f),
        colors = CardDefaults.colors(containerColor = NuvioTheme.colors.BackgroundCard, focusedContainerColor = NuvioTheme.colors.BackgroundCard),
        border = CardDefaults.border(
            focusedBorder = Border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = shape)
        )
    ) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = picture?.let { sizedHomeArtworkUrl(it, SCOUT_TILE_IMAGE_WIDTH) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(MODERN_LANDSCAPE_LOGO_GRADIENT))
            badge?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = NuvioTheme.colors.TextPrimary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(NuvioTheme.spacing.xs)
                        .background(NuvioTheme.colors.Background.copy(alpha = .72f), RoundedCornerShape(NuvioTheme.radii.xs))
                        .padding(horizontal = NuvioTheme.spacing.xs, vertical = NuvioTheme.spacing.xxs)
                )
            }
            Column(Modifier.align(Alignment.BottomStart).padding(NuvioTheme.spacing.md)) {
                Text(
                    text = title,
                    style = if (line == null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = if (line == null) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!line.isNullOrBlank()) {
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = NuvioTheme.colors.TextPrimary.copy(alpha = .85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** One line in a choosing list: what it is, an optional note, and a tick when it is on. */
@Composable
internal fun ScoutOptionRow(
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    leading: (@Composable () -> Unit)? = null
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(NuvioTheme.radii.full)
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1f),
        colors = scoutCardColors(NuvioTheme.colors.BackgroundCard, NuvioTheme.colors.TextPrimary),
        border = scoutCardBorder(shape)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            leading?.invoke()
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            note?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = if (focused) NuvioTheme.colors.Background else NuvioTheme.colors.TextSecondary, maxLines = 1)
            }
            if (on) {
                Box(Modifier.size(NuvioTheme.spacing.xl).background(NuvioTheme.colors.Secondary, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, null, Modifier.size(NuvioTheme.spacing.lg), tint = NuvioTheme.colors.OnSecondary)
                }
            } else {
                Spacer(Modifier.size(NuvioTheme.spacing.xl))
            }
        }
    }
}
