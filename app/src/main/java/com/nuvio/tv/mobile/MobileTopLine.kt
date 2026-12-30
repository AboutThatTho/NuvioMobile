package com.nuvio.tv.mobile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.components.rowEdgeFade
import com.nuvio.tv.ui.theme.NuvioTheme

/** How high the line of a page is that starts at the status bar: its buttons are in the middle, level with the other pages'. */
internal val PHONE_LINE = 58.dp

/**
 * The top of a page on an upright phone, the same on every page (owner, Dec 23): one line, the tabs at the start,
 * which a finger slides, and the page's buttons fixed at the end. No page name: the bottom bar says where you are.
 */
@Composable
internal fun MobileTopLine(
    modifier: Modifier = Modifier,
    gap: Dp = NuvioTheme.spacing.sm,
    buttons: @Composable () -> Unit,
    tabs: @Composable () -> Unit,
) {
    val scroll = rememberScrollState()
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
        Row(
            Modifier.weight(1f)
                .rowEdgeFade(scroll)
                .horizontalScroll(scroll), // clip-check: ok: phone only, a tapped button keeps its size
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap),
        ) { tabs() }
        buttons()
    }
}
