package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonColors
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Nuvio's tab, the look of Library's Saved / Cloud / Servers tabs (LibraryViewModeRow): a TV button, the selected
 * tab in the focus-background colour, the others on the card colour, and the TV button's own focus (it lifts and
 * lights up). Every page's tab strip uses this, so they all look and move the same (docs/THEME.md, "Tabs").
 *
 * [modifier] carries a page's own focus wiring (focus requesters, key handling); [leading] and [trailing] hold an
 * icon, logo or count beside the name.
 */
@Composable
fun NuvioTab(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** An unselected tab's fill in place of the card colour (tabs sharing one bubble: clear). */
    restColor: Color? = null,
    /** False keeps a focused tab its own size (it still lights up): 10% of a long name covers the tab beside it. */
    lift: Boolean = true
) {
    NuvioTabSurface(selected, onClick, modifier, onLongClick = onLongClick, enabled = enabled, restColor = restColor, lift = lift) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(NuvioTheme.spacing.sm))
        }
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailing != null) {
            Spacer(Modifier.width(NuvioTheme.spacing.sm))
            trailing()
        }
    }
}

/**
 * [NuvioTab] with its inside left to the caller: an icon-only filter, a logo, a count. [contentPadding] null keeps
 * the TV button's own padding (what [NuvioTab] uses).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NuvioTabSurface(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues? = null,
    restColor: Color? = null,
    lift: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    Button(
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        modifier = modifier
            .mobileTap(onClick = onClick, onLongPress = onLongClick) // A finger tap in the mobile view
            .semantics {
                role = Role.Tab
                this.selected = selected
            },
        colors = if (restColor != null) NuvioTabDefaults.colors(selected, restColor) else NuvioTabDefaults.colors(selected),
        border = ButtonDefaults.border(border = skinControlBorder(androidx.compose.foundation.shape.CircleShape)),
        contentPadding = contentPadding ?: ButtonDefaults.ContentPadding,
        scale = if (lift) ButtonDefaults.scale() else ButtonDefaults.scale(focusedScale = 1f),
        content = content
    )
}

/**
 * A [NuvioTab] that is only drawn, for a strip whose focus is moved by its page (the Sports game panel): the same
 * colours, shape, size and lift as the TV button, with [focused] standing in for the remote being on it.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NuvioTabLook(text: String, selected: Boolean, focused: Boolean, modifier: Modifier = Modifier) {
    val scheme = androidx.tv.material3.MaterialTheme.colorScheme
    val scale by androidx.compose.animation.core.animateFloatAsState(if (focused) FOCUSED_SCALE else 1f, label = "tabScale") // theme-check: ok: animation label, not shown
    Text(
        text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = androidx.tv.material3.MaterialTheme.typography.labelLarge,
        color = if (focused) scheme.inverseOnSurface else NuvioTheme.colors.TextPrimary,
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(
                when {
                    focused -> scheme.onSurface
                    selected -> NuvioTheme.colors.FocusBackground
                    else -> NuvioTheme.colors.BackgroundCard
                },
                androidx.compose.foundation.shape.CircleShape
            )
            .padding(ButtonDefaults.ContentPadding)
    )
}

/**
 * Room a strip of tabs leaves at its ends so a focused tab (10% bigger) isn't cut off by a scrolling row: put it in
 * the row's content padding, not outside the row.
 */
val NUVIO_TAB_LIFT_ROOM = 12.dp

/** An icon-only tab ([NuvioTabSurface] at this size, no padding): round, the TV button's own height. */
val NUVIO_TAB_ROUND = 40.dp

/** The TV button's lift when focused (ButtonDefaults.scale). */
private const val FOCUSED_SCALE = 1.1f

/** A strip of [NuvioTab]s, spaced like Library's. */
@Composable
fun NuvioTabRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * A second-row tab, under a strip of [NuvioTab]s (Calendar's All / Shows / Movies…, Sports' days): the name, with an
 * accent line under the one you're on; the remote's place is the focus background and ring around it. Lighter than
 * [NuvioTab], so the two rows read as a page's sections and that section's filters.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun NuvioSubTab(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val colors = NuvioTheme.colors
    val shape = RoundedCornerShape(NuvioTheme.spacing.sm)
    Box(
        modifier
            .mobileTap(onClick = onClick) // A finger tap in the mobile view
            .semantics {
                role = Role.Tab
                this.selected = selected
            }
            .clip(shape)
            .background(if (focused) colors.FocusBackground else Color.Transparent)
            .border(
                if (focused) skinControlRing(NuvioTheme.spacing.xxs) else BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent),
                shape
            )
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.xs)
    ) {
        Column(Modifier.width(IntrinsicSize.Max), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text,
                maxLines = 1,
                style = androidx.tv.material3.MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected || focused) colors.TextPrimary else colors.TextSecondary
            )
            Spacer(Modifier.height(SUB_TAB_LINE_GAP))
            Box(
                Modifier.fillMaxWidth().height(SUB_TAB_LINE).clip(RoundedCornerShape(SUB_TAB_LINE))
                    .background(if (selected) colors.Secondary else Color.Transparent)
            )
        }
    }
}

/** The accent line under the selected [NuvioSubTab], and its gap from the name. */
private val SUB_TAB_LINE = 3.dp
private val SUB_TAB_LINE_GAP = 3.dp

@OptIn(ExperimentalTvMaterial3Api::class)
object NuvioTabDefaults {
    /**
     * Library's tab colours: selected on the focus background, the rest on the card colour ([rest] in place of it:
     * tabs sitting together in one bubble), text in the primary colour.
     */
    @Composable
    fun colors(selected: Boolean, rest: androidx.compose.ui.graphics.Color = NuvioTheme.colors.BackgroundCard): ButtonColors =
        ButtonDefaults.colors(
            containerColor = if (selected) NuvioTheme.colors.FocusBackground else rest,
            contentColor = NuvioTheme.colors.TextPrimary
        )
}
