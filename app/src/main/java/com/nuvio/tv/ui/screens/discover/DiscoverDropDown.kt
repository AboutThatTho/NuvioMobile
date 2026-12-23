package com.nuvio.tv.ui.screens.discover

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.nuvio.tv.livetv.ondemand.BelowButton
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.theme.NuvioTheme

private const val DROP_MS = 220
private val DROP_WIDTH = 300.dp

/** The tallest a list in a [DiscoverDropDown] grows before it scrolls. */
internal val DiscoverDropDownTallest = 320.dp

/** Choices that open out below a button. Put it in a Box with the button; the caller moves focus into it. */
@Composable
internal fun DiscoverDropDown(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    val gap = with(density) { NuvioTheme.spacing.xs.roundToPx() }
    val edge = with(density) { NuvioTheme.spacing.screen.overscanHorizontal.roundToPx() }
    val open = remember { Animatable(0f) }
    LaunchedEffect(Unit) { open.animateTo(1f, tween(DROP_MS)) }
    Popup(
        popupPositionProvider = remember(gap, edge) { BelowButton(gap, edge) },
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Column(
            modifier = Modifier
                .graphicsLayer { alpha = open.value }
                .drawWithContent { clipRect(bottom = size.height * open.value) { this@drawWithContent.drawContent() } }
                .width(DROP_WIDTH)
                .skinPanel(RoundedCornerShape(NuvioTheme.radii.lg))
                .padding(NuvioTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
            content = content
        )
    }
}
