package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonColors
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.ui.theme.NuvioButtonColors
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * The app's button, once (docs/THEME.md, "Buttons"). Size, colours, edge and highlight come from the theme, and the
 * remote, a finger tap and a long press are handled here. A page passes what the button says and does, nothing else.
 * Tabs are NuvioTab, menu rows NuvioMenuRow.
 */

/**
 * A button with a name. [selected]: it is on, or the choice in use (a tab's look). [primary]: the main action of a
 * pop-up, in the accent colour. [lift] false keeps a focused button its own size, where growing would cover or cut something.
 */
@Composable
fun NuvioActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    primary: Boolean = false,
    enabled: Boolean = true,
    lift: Boolean = true,
    /** Less room at the sides, for a long row of them. */
    compact: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** For the name only (a progress line under it). */
    textModifier: Modifier = Modifier
) = NuvioButtonSurface(
    onClick, modifier, selected, primary, enabled, lift, onLongClick,
    contentPadding = when {
        compact -> PaddingValues(horizontal = NuvioTheme.spacing.md)
        icon != null -> ButtonDefaults.ButtonWithIconContentPadding
        else -> ButtonDefaults.ContentPadding
    }
) {
    if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(NuvioTheme.spacing.sm))
    }
    if (leading != null) {
        leading()
        Spacer(Modifier.width(NuvioTheme.spacing.sm))
    }
    Text(text, textModifier, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (trailing != null) {
        Spacer(Modifier.width(NuvioTheme.spacing.sm))
        trailing()
    }
}

/**
 * A round button with only an icon, as tall as a page's tabs. [label] is what a screen reader says; [named] also shows it
 * beside the icon while the button is highlighted. [content] takes the icon's place (a picture).
 */
@Composable
fun NuvioRoundButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    named: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    content: (@Composable () -> Unit)? = null
) {
    var focused by remember { mutableStateOf(false) }
    val wide = named && focused
    NuvioButtonSurface(
        onClick,
        modifier
            .onFocusChanged { focused = it.isFocused }
            .then(if (wide) Modifier.height(NUVIO_TAB_ROUND) else Modifier.size(NUVIO_TAB_ROUND)),
        selected, primary = false, enabled = enabled, lift = true, onLongClick = onLongClick,
        contentPadding = PaddingValues(horizontal = if (wide) NuvioTheme.spacing.lg else NuvioTheme.spacing.none)
    ) {
        if (wide) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(NUVIO_ROUND_ICON))
            Spacer(Modifier.width(NuvioTheme.spacing.sm))
            Text(label, maxLines = 1)
        } else Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (content != null) content() else Icon(icon, contentDescription = label, modifier = Modifier.size(NUVIO_ROUND_ICON))
        }
    }
}

/** The icon in a round button. */
val NUVIO_ROUND_ICON = 20.dp

/** What both buttons are drawn on. For a button whose inside is its own (a cover and two lines); otherwise use the ones above. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NuvioButtonSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    primary: Boolean = false,
    enabled: Boolean = true,
    lift: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    var width by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    Button(
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        modifier = modifier
            .onSizeChanged { width = with(density) { it.width.toDp() } }
            .then(if (enabled) Modifier.mobileTap(onClick = onClick, onLongPress = onLongClick) else Modifier)
            .semantics {
                role = Role.Button
                if (selected) this.selected = true
            },
        colors = nuvioButtonColors(selected, primary),
        border = ButtonDefaults.border(border = if (primary) Border.None else skinTabBorder(selected, CircleShape)),
        scale = ButtonDefaults.scale(focusedScale = if (lift) nuvioLift(width) else 1f),
        contentPadding = contentPadding,
        content = content
    )
}

/** A button's colours in the theme: [primary] in the accent, [selected] as the tab you are on, the highlight as everywhere. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun nuvioButtonColors(selected: Boolean = false, primary: Boolean = false): ButtonColors = ButtonDefaults.colors(
    containerColor = when {
        primary -> NuvioTheme.colors.Secondary
        selected -> skinTabFill()
        else -> NuvioButtonColors.container
    },
    contentColor = when {
        primary -> NuvioTheme.colors.OnSecondary
        selected -> skinTabInk()
        else -> NuvioButtonColors.content
    },
    focusedContainerColor = NuvioButtonColors.focusedContainer,
    focusedContentColor = NuvioButtonColors.focusedContent
)
