package com.nuvio.tv.youtube

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.NuvioTheme

/** Gap between a header chip and the ring that shows the remote is on it. */
internal val CHIP_FOCUS_GAP = 3.dp

/** How wide the tab strip's faded edges are; a focused tab is kept clear of them. */
internal val TAB_FADE_WIDTH = 48.dp

/** A focused header chip's ring: Nuvio's focus ring, in the appearance colour, a small gap outside the chip. */
@Composable
private fun Modifier.chipFocusRing(focused: Boolean, shape: androidx.compose.ui.graphics.Shape): Modifier =
    border(
        if (focused) NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs) else BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent),
        shape
    ).padding(CHIP_FOCUS_GAP)

/**
 * A header tab, drawn as Nuvio's tab (ui/components/NuvioTabs.kt) with nuTube's focus wiring on top.
 */
@Composable
internal fun TabChip(
    label: String,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onDownKey: (() -> Unit)? = null,
    /** Holding OK; a plain press still runs [onClick]. */
    onLongClick: (() -> Unit)? = null,
    /** Goes first, so a tab being moved (YouTubeTabMenu.kt) gets the keys before the hold-to-open handling. */
    modifier: Modifier = Modifier,
    /** False for a strip of long names (suggestions, Pinned): see [com.nuvio.tv.ui.components.NuvioTab]. */
    lift: Boolean = true,
    /** A row under the tabs (Pinned, suggestions): the smaller tab every page uses there. */
    second: Boolean = false,
    onClick: () -> Unit
) {
    // A hold is the OK key's long-press repeat; its release must not also select the tab.
    var held by remember { mutableStateOf(false) }
    var longFired by remember { mutableStateOf(false) }
    val wired = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusProperties {
                if (upFocusRequester != null) up = upFocusRequester
                if (downFocusRequester != null) down = downFocusRequester
            }
            .onFocusChanged { if (!it.isFocused) { held = false; longFired = false } }
            .onPreviewKeyEvent { event ->
                val isOk = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (onLongClick != null && isOk) {
                    when (event.type) {
                        KeyEventType.KeyDown -> when {
                            event.nativeKeyEvent.flags and android.view.KeyEvent.FLAG_LONG_PRESS != 0 -> {
                                longFired = true
                                onLongClick()
                            }
                            event.nativeKeyEvent.repeatCount == 0 -> { held = true; longFired = false }
                        }
                        KeyEventType.KeyUp -> {
                            if (held && !longFired) onClick()
                            held = false
                            longFired = false
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (onDownKey != null && event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                    onDownKey()
                    true
                } else {
                    false
                }
            }
    if (second) com.nuvio.tv.ui.components.NuvioSubTab(label, selected, onClick, wired, onLongClick = onLongClick, lift = lift)
    else com.nuvio.tv.ui.components.NuvioTab(text = label, selected = selected, onClick = onClick, onLongClick = onLongClick, modifier = wired, lift = lift)
}

/** A round, focusable icon button, for the remote's header actions. A [pictureUrl] fills the circle in place of the icon. */
@Composable
internal fun IconChip(
    icon: ImageVector,
    label: String,
    focusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    pictureUrl: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusProperties { if (downFocusRequester != null) down = downFocusRequester }
            .onFocusChanged { focused = it.isFocused; onFocusChange?.invoke(it.isFocused) }
            .clickable(role = Role.Button, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .chipFocusRing(focused, CircleShape)
            .size(com.nuvio.tv.ui.components.NUVIO_TAB_ROUND)
            .clip(CircleShape)
            .background(CardBg),
        contentAlignment = Alignment.Center
    ) {
        if (pictureUrl != null) {
            coil3.compose.AsyncImage(
                model = pictureUrl,
                contentDescription = label,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(icon, contentDescription = label, tint = NuvioTheme.colors.TextPrimary, modifier = Modifier.size(22.dp))
        }
    }
}

/** Fades the tab strip's edge on each side that has more tabs beyond it, by how far it can still scroll that way. */
internal fun Modifier.tabStripEdgeFade(state: ScrollState): Modifier =
    tabStripEdgeFade(before = { state.value.toFloat() }, after = { (state.maxValue - state.value).toFloat() })

/** The same fade for a lazy row. */
internal fun Modifier.tabStripEdgeFade(state: LazyListState): Modifier = tabStripEdgeFade(
    before = {
        val first = state.layoutInfo.visibleItemsInfo.firstOrNull()
        if (first == null) 0f else if (first.index > 0) Float.MAX_VALUE else -first.offset.toFloat()
    },
    after = {
        val info = state.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull()
        when {
            last == null -> 0f
            last.index < info.totalItemsCount - 1 -> Float.MAX_VALUE
            else -> (last.offset + last.size + info.afterContentPadding - info.viewportEndOffset).toFloat()
        }
    }
)

/** [before] and [after]: how far the strip can still scroll each way, in pixels. */
private fun Modifier.tabStripEdgeFade(before: () -> Float, after: () -> Float): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val width = TAB_FADE_WIDTH.toPx()
            val start = (before() / width).coerceIn(0f, 1f)
            val end = (after() / width).coerceIn(0f, 1f)
            if (start <= 0f && end <= 0f) return@drawWithContent
            val edge = (width / size.width).coerceAtMost(0.5f)
            val opaque = OneTubeColors.Shade // theme-check: ok (a mask, not a colour on screen)
            drawRect(
                Brush.horizontalGradient(
                    0f to opaque.copy(alpha = 1f - start),
                    edge to opaque,
                    1f - edge to opaque,
                    1f to opaque.copy(alpha = 1f - end)
                ),
                blendMode = BlendMode.DstIn
            )
        }
