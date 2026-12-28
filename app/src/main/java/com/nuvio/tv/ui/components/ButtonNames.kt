package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlin.math.roundToInt

/** The highlighted icon button's name in a small pill, as under the players' buttons. The button itself is what TalkBack reads. */
@Composable
internal fun ButtonName(name: String, modifier: Modifier = Modifier) = Text(
    name,
    style = MaterialTheme.typography.labelSmall,
    color = NuvioTheme.colors.TextPrimary,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier
        .clearAndSetSemantics {}
        .then(modifier)
        .clip(CircleShape)
        .background(NuvioTheme.colors.Background.copy(alpha = 0.7f))
        .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xxs)
)

/** Which button of a row is highlighted, for the row's [ButtonNameLine]; its buttons say so with [showsName]. */
internal class ButtonNames {
    internal class Spot(name: String) {
        var name by mutableStateOf(name)
        /** Its middle, across the window. */
        var middle by mutableStateOf(0f)
    }

    var lit by mutableStateOf<Spot?>(null)
}

internal val LocalButtonNames = compositionLocalOf<ButtonNames?> { null }

/** Shows [name] in the row's [ButtonNameLine] while this button is highlighted. */
@Composable
internal fun Modifier.showsName(name: String): Modifier {
    val names = LocalButtonNames.current ?: return this
    val spot = remember { ButtonNames.Spot(name) }
    SideEffect { spot.name = name }
    DisposableEffect(names) { onDispose { if (names.lit === spot) names.lit = null } }
    return onGloballyPositioned { spot.middle = it.localToWindow(Offset(it.size.width / 2f, 0f)).x }
        .onFocusChanged { if (it.isFocused) names.lit = spot else if (names.lit === spot) names.lit = null }
}

/** The line under a row of icon buttons that names the highlighted one, right under it. It keeps its height, so nothing under it moves or is covered. */
@Composable
internal fun ButtonNameLine(names: ButtonNames, modifier: Modifier = Modifier) {
    val lit = names.lit
    ButtonName(
        lit?.name ?: " ",
        modifier.fillMaxWidth().layout { measurable, constraints ->
            val label = measurable.measure(constraints.copy(minWidth = 0))
            layout(constraints.maxWidth, label.height) {
                val left = coordinates?.positionInWindow()?.x ?: 0f
                val room = (constraints.maxWidth - label.width).coerceAtLeast(0)
                label.place(((lit?.middle ?: 0f) - left - label.width / 2f).roundToInt().coerceIn(0, room), 0)
            }
        }.alpha(if (lit == null) 0f else 1f)
    )
}
