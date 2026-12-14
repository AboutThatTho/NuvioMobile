package com.nuvio.app.core.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * A page's header (title, tabs, filters) above its scrolling content. On a short screen (a
 * handheld's top screen, a phone held sideways) the header slides away as the content scrolls up
 * and comes back at the top, so the content gets the whole screen. On taller screens it stays put.
 */
@Composable
fun NuvioCollapsingHeader(
    modifier: Modifier = Modifier,
    shortBelow: Dp = 560.dp,
    header: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier = modifier) {
        if (maxHeight >= shortBelow) {
            Column(modifier = Modifier.fillMaxSize()) {
                header()
                Column(modifier = Modifier.fillMaxWidth().weight(1f)) { content() }
            }
        } else {
            CollapsingLayout(header, content)
        }
    }
}

@Composable
private fun CollapsingLayout(
    header: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
        var headerHeight by remember { mutableIntStateOf(0) }
        var offset by remember { mutableFloatStateOf(0f) }
        val connection = remember {
            object : NestedScrollConnection {
                // Scrolling the content up: the header goes first.
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y >= 0f) return Offset.Zero
                    val next = (offset + available.y).coerceIn(-headerHeight.toFloat(), 0f)
                    val used = next - offset
                    offset = next
                    return Offset(0f, used)
                }

                // Pulling down with the content already at its top: the header comes back.
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y <= 0f) return Offset.Zero
                    val next = (offset + available.y).coerceIn(-headerHeight.toFloat(), 0f)
                    val used = next - offset
                    offset = next
                    return Offset(0f, used)
                }
            }
        }
        Layout(
            content = {
                Column(modifier = Modifier.fillMaxWidth()) { header() }
                Column(modifier = Modifier.fillMaxSize()) { content() }
            },
            modifier = Modifier.fillMaxSize().clipToBounds().nestedScroll(connection),
        ) { measurables, constraints ->
            val head = measurables[0].measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
            if (headerHeight != head.height) headerHeight = head.height
            val shift = offset.roundToInt().coerceIn(-head.height, 0)
            val top = head.height + shift
            val body = measurables[1].measure(
                constraints.copy(minHeight = 0, maxHeight = (constraints.maxHeight - top).coerceAtLeast(0)),
            )
            layout(constraints.maxWidth, constraints.maxHeight) {
                body.place(0, top)
                head.place(0, shift)
            }
        }
}
