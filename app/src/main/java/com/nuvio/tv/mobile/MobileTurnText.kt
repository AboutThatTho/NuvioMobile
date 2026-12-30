package com.nuvio.tv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo

/**
 * Turning a phone moves the pages to the other layout ([rememberPhonePages]). Compose crashes when a text box that has
 * its magnifier is changed during such a move ("Cannot get View"), and it only has one while its window is in front. So
 * until the pages have moved ([MOVE_FRAMES]) text boxes are told it isn't; what was typed stays.
 */
@Composable
internal fun TurnSafeTextBoxes(content: @Composable () -> Unit) {
    val window = LocalWindowInfo.current
    val turning = remember(window) { TurningWindow(window) }
    val layout = turning.layout
    LaunchedEffect(turning, layout) {
        repeat(MOVE_FRAMES) { withFrameNanos { } }
        turning.settled = layout
    }
    CompositionLocalProvider(LocalWindowInfo provides turning, content = content)
}

private class TurningWindow(private val window: WindowInfo) : WindowInfo by window {
    /** What decides which layout shows: the window's shape, or how a phone was held when a video opened. */
    val layout get() = window.containerSize to MobileMode.heldView
    var settled by mutableStateOf(layout)
    override val isWindowFocused get() = window.isWindowFocused && layout == settled
}
