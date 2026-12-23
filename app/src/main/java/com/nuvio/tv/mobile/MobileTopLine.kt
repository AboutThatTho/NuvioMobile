package com.nuvio.tv.mobile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.mui.muiEdgeFade
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * The top of a page on an upright phone, the same on every page (owner, Dec 23): one line, the tabs at the start,
 * which a finger slides, and the page's buttons fixed at the end. No page name: the bottom bar says where you are.
 */
@Composable
internal fun MobileTopLine(
    modifier: Modifier = Modifier,
    gap: Dp = NuvioTheme.spacing.sm,
    /** False for tabs that slide by themselves. */
    slides: Boolean = true,
    buttons: @Composable () -> Unit,
    tabs: @Composable () -> Unit,
) {
    val scroll = rememberScrollState()
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
        if (slides) Row(
            Modifier.weight(1f)
                .muiEdgeFade(start = if (scroll.canScrollBackward) FADE else 0.dp, end = if (scroll.canScrollForward) FADE else 0.dp)
                .horizontalScroll(scroll),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap),
        ) { tabs() }
        else Box(Modifier.weight(1f)) { tabs() }
        buttons()
    }
}

private val FADE = 24.dp
