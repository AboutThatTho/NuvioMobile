package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.NuvioTheme

/* Discover's pages (`ui/screens/discover`) on a phone: narrower edges, text across the whole width, and pages that scroll. */

/** The page's edges at the sides. */
@Composable
internal fun discoverEdge(): Dp = mobileDp(NuvioTheme.spacing.screen.overscanHorizontal, 20.dp)

/** The page's edges at the top and bottom. */
@Composable
internal fun discoverEdgeTall(): Dp = if (rememberIsPhoneDevice()) NuvioTheme.spacing.md else NuvioTheme.spacing.screen.overscanVertical

/** The part of the width text takes: a TV keeps the picture at the end clear, an upright phone has no room beside it. */
@Composable
internal fun discoverWidth(tv: Float): Float = if (rememberIsMobileView()) 1f else tv

/** A page that fits a TV's height scrolls on a phone, which is shorter sideways. */
@Composable
internal fun Modifier.mobilePageScroll(): Modifier = if (rememberIsPhoneDevice()) verticalScroll(rememberScrollState()) else this

/** [start] and [end] beside each other, or one under the other on an upright phone. [fill]: start takes the room end leaves. */
@Composable
internal fun MobileTwoLines(
    modifier: Modifier,
    gap: Dp,
    align: Alignment.Vertical = Alignment.CenterVertically,
    fill: Boolean = false,
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
) {
    if (rememberIsMobileView()) Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) { start(); end() }
    else Row(modifier, verticalAlignment = align) { if (fill) Box(Modifier.weight(1f)) { start() } else start(); end() }
}
