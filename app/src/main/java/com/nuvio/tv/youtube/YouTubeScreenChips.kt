package com.nuvio.tv.youtube

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun TabChip(
    label: String,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onDownKey: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Text(
        label,
        color = if (selected) com.nuvio.tv.ui.theme.NuvioTheme.colors.OnSecondary else com.nuvio.tv.ui.theme.NuvioTheme.colors.TextPrimary,
        fontSize = 16.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) com.nuvio.tv.ui.theme.NuvioTheme.colors.Secondary else CardBg)
            .border(if (focused) com.nuvio.tv.ui.theme.NuvioTheme.focusRing.border(com.nuvio.tv.ui.theme.NuvioTheme.spacing.xxs) else androidx.compose.foundation.BorderStroke(2.dp, Color.Transparent), RoundedCornerShape(20.dp))
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusProperties {
                if (upFocusRequester != null) up = upFocusRequester
                if (downFocusRequester != null) down = downFocusRequester
            }
            .onPreviewKeyEvent { event ->
                if (onDownKey != null && event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                    onDownKey()
                    true
                } else {
                    false
                }
            }
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    )
}

/** A round, focusable icon button, for the remote's header actions. */
@Composable
internal fun IconChip(
    icon: ImageVector,
    label: String,
    focusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(CardBg)
            .border(if (focused) com.nuvio.tv.ui.theme.NuvioTheme.focusRing.border(com.nuvio.tv.ui.theme.NuvioTheme.spacing.xxs) else androidx.compose.foundation.BorderStroke(2.dp, Color.Transparent), CircleShape)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusProperties { if (downFocusRequester != null) down = downFocusRequester }
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = com.nuvio.tv.ui.theme.NuvioTheme.colors.TextPrimary, modifier = Modifier.size(22.dp))
    }
}
